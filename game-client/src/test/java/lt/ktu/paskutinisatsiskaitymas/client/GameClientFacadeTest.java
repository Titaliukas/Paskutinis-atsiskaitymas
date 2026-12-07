package lt.ktu.paskutinisatsiskaitymas.client;

import java.net.URI;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ErrorMessage;
import lt.ktu.paskutinisatsiskaitymas.protocol.GameEventMessage;
import lt.ktu.paskutinisatsiskaitymas.protocol.CreateLobby;
import lt.ktu.paskutinisatsiskaitymas.protocol.ListLobbies;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.InputState;
import lt.ktu.paskutinisatsiskaitymas.protocol.StatAllocation;
import lt.ktu.paskutinisatsiskaitymas.protocol.Welcome;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyMember;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayAgain;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class GameClientFacadeTest {
    @Test
    void selectionCommandsUndoExactStateAndIgnoreNoOps() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try {
            edt(() -> {
                assertEquals(SelectCharacter.DEFAULT_CHARACTER, facade.selectedCharacter());
                assertEquals(StatAllocation.DEFAULT, facade.stats());
                facade.undoSelection();
                facade.selectCharacter(SelectCharacter.DEFAULT_CHARACTER);
                facade.changeStat(SelectableStat.HEALTH, 100);
                assertFalse(facade.canUndoSelection());
                facade.changeStat(SelectableStat.HEALTH, 75);
                facade.changeStat(SelectableStat.SPEED, 125);
                facade.selectCharacter("GOGIS");
                assertEquals(StatAllocation.DEFAULT, facade.stats());
                facade.selectCharacter("GOGIS");
                facade.undoSelection();
                assertEquals(SelectCharacter.DEFAULT_CHARACTER, facade.selectedCharacter());
                assertEquals(new StatAllocation(75, 125, 100), facade.stats());
                facade.changeStat(SelectableStat.SPEED, 125);
                facade.undoSelection();
                assertEquals(new StatAllocation(75, 100, 100), facade.stats());
                facade.undoSelection();
                assertEquals(StatAllocation.DEFAULT, facade.stats());
                assertFalse(facade.canUndoSelection());
            });
        } finally {
            edt(facade::close);
        }
    }

    @Test
    void invalidChangesPreserveStateAndHistoryAndEnforceExistingLimits() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try {
            edt(() -> {
                facade.selectCharacter("VACIJUS");
                assertThrows(IllegalArgumentException.class, () -> facade.selectCharacter("UNKNOWN"));
                assertThrows(IllegalArgumentException.class, () -> facade.selectCharacter(null));
                for (int value : new int[]{45, 155, 51, 105}) {
                    assertThrows(IllegalArgumentException.class, () -> facade.changeStat(SelectableStat.HEALTH, value));
                }
                assertThrows(NullPointerException.class, () -> facade.changeStat(null, 100));
                assertEquals("VACIJUS", facade.selectedCharacter());
                assertEquals(StatAllocation.DEFAULT, facade.stats());
                facade.undoSelection();
                assertFalse(facade.canUndoSelection());
                facade.changeStat(SelectableStat.HEALTH, 50);
                facade.changeStat(SelectableStat.JUMP_HEIGHT, 150);
                assertEquals(new StatAllocation(50, 100, 150), facade.stats());
            });
            assertThrows(IllegalStateException.class, facade::selectedCharacter);
        } finally {
            edt(facade::close);
        }
    }

    @Test
    void facadeInstancesHaveIndependentSelectionHistoryAndConnections() throws Exception {
        GameClientFacade first = new GameClientFacade();
        GameClientFacade second = new GameClientFacade();
        try (FacadeWebSocketPeer peer = new FacadeWebSocketPeer()) {
            Events events = new Events(second);
            edt(() -> {
                first.selectCharacter("GOGIS");
                first.changeStat(SelectableStat.HEALTH, 75);
                second.selectCharacter("VACIJUS");
                second.addObserver(events);

                first.close();
            });
            openBrowser(second, peer);
            admit(second, peer, events, "Second");
            assertEquals("VACIJUS", submit(second, peer).character());
            peer.send(state(events.joined.join(), "VACIJUS", LobbyState.Phase.WAITING));
            events.confirmed.get(5, TimeUnit.SECONDS);
            edt(() -> {
                assertEquals("GOGIS", first.selectedCharacter());
                assertTrue(first.canUndoSelection(), "Closing one facade must not clear its selection history");
                assertFalse(second.canUndoSelection());
                second.changeStat(SelectableStat.HEALTH, 75);
                second.undoSelection();
                assertEquals(StatAllocation.DEFAULT, second.stats());
                assertEquals(new StatAllocation(75, 100, 100), first.stats());
            });
        } finally {
            edt(() -> {
                first.close();
                second.close();
            });
        }
    }

    @Test
    void confirmationClearsHistoryBeforeObserversAndForwardsInputAndEventsExactlyOnce() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try (FacadeWebSocketPeer peer = new FacadeWebSocketPeer()) {
            Events events = new Events(facade);
            CompletableFuture<Void> secondObserver = new CompletableFuture<>();
            edt(() -> {
                facade.selectCharacter("JURGELINIS");
                facade.changeStat(SelectableStat.HEALTH, 75);
                facade.changeStat(SelectableStat.SPEED, 125);
                facade.addObserver(events);
                facade.addObserver(new ClientEvents() {
                    @Override
                    public void onConnectionStatus(ConnectionStatus status) {
                        if (status.state() == ConnectionStatus.State.LOBBY) {
                            assertFalse(facade.canUndoSelection());
                            secondObserver.complete(null);
                        }
                    }
                });
                assertTrue(facade.canUndoSelection(), "Starting transport must retain history");
                facade.sendInput(PlayerInput.NONE);
            });
            openBrowser(facade, peer);
            Welcome welcome = admit(facade, peer, events, "Chosen");
            assertNull(peer.received.poll(), "Input before the game starts must be ignored");
            edt(() -> assertTrue(facade.canUndoSelection(), "Room admission must retain history"));
            SelectCharacter selection = submit(facade, peer);
            assertEquals(new SelectCharacter("JURGELINIS", new StatAllocation(75, 125, 100)), selection);
            WorldSnapshot world = snapshot();
            GameEventMessage notification = new GameEventMessage("TEST", "Facade notification");
            peer.send(state(welcome, "JURGELINIS", LobbyState.Phase.WAITING));
            secondObserver.get(5, TimeUnit.SECONDS);
            peer.send(state(welcome, "JURGELINIS", LobbyState.Phase.RUNNING));
            peer.send(world);
            peer.send(notification);
            assertEquals(welcome, events.joined.get(5, TimeUnit.SECONDS));
            assertEquals(world, events.snapshot.get(5, TimeUnit.SECONDS));
            assertEquals(notification, events.notification.get(5, TimeUnit.SECONDS));
            edt(() -> {
                assertEquals(List.of("joined", "CONNECTED", "snapshot", "event"), events.gameplay);
                assertTrue(events.allOnEdt);
                facade.sendInput(new PlayerInput(true, false, true, false, true, true, true));
            });
            assertEquals(new InputState(0, true, false, true, false, true, true, true), peer.received.poll(5, TimeUnit.SECONDS));
            edt(() -> {
                facade.disconnect();
                assertEquals("JURGELINIS", facade.selectedCharacter());
                assertEquals(selection.stats(), facade.stats());
                assertFalse(facade.canUndoSelection());
                facade.changeStat(SelectableStat.HEALTH, 70);
                facade.undoSelection();
                assertEquals(selection.stats(), facade.stats());
                assertFalse(facade.canUndoSelection());
            });
            peer.clientClosed.get(5, TimeUnit.SECONDS);
            edt(() -> {
                int count = events.statuses.size();
                facade.close();
                facade.close();
                assertEquals(count, events.statuses.size(), "Close after disconnect must not duplicate status");
            });
        } finally {
            edt(facade::close);
        }
    }

    @Test
    void rematchKeepsAdmissionAndOnlyPublishesCurrentRoundSnapshotsAndInputs() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try (FacadeWebSocketPeer peer = new FacadeWebSocketPeer()) {
            Events events = new Events(facade);
            List<WorldSnapshot> snapshots = new ArrayList<>();
            edt(() -> {
                facade.addObserver(events);
                facade.addObserver(new ClientEvents() {
                    @Override
                    public void onSnapshot(WorldSnapshot world) {
                        assertTrue(SwingUtilities.isEventDispatchThread());
                        snapshots.add(world);
                    }
                });
            });
            openBrowser(facade, peer);
            Welcome welcome = admit(facade, peer, events, "Host");
            SelectCharacter selected = submit(facade, peer);
            var outcome = new MatchSnapshot.Outcome(new MatchSnapshot.Participant(welcome.playerId(), welcome.nickname()));
            var stats = new MatchSnapshot(MatchSnapshot.Phase.POST_MATCH_STATS, 0, 3, List.of(), List.of(), outcome);
            var next = new MatchSnapshot(MatchSnapshot.Phase.STARTING, 2, 0, List.of(), List.of(), null, 1);
            WorldSnapshot statsWorld = combatSnapshot(120, stats);
            WorldSnapshot nextWorld = combatSnapshot(122, next);
            peer.send(state(welcome, selected.character(), LobbyState.Phase.RUNNING));
            peer.send(statsWorld);
            assertEquals(statsWorld, events.snapshot.get(5, TimeUnit.SECONDS));
            edt(() -> facade.playAgain(0));
            assertEquals(new PlayAgain(0), peer.received.poll(5, TimeUnit.SECONDS));

            peer.send(nextWorld);
            peer.send(combatSnapshot(124, stats));
            peer.send(new GameEventMessage("TEST", "After the stale result"));
            events.notification.get(5, TimeUnit.SECONDS);
            edt(() -> {
                assertEquals(List.of(statsWorld, nextWorld), snapshots);
                assertEquals(1, events.gameplay.stream().filter("joined"::equals).count());
                facade.sendInput(new PlayerInput(true, false, false, false, false, false, false), 0);
                facade.sendInput(PlayerInput.NONE, 1);
            });
            assertEquals(new InputState(0, false, false, false, false, false, false, false, 1),
                    peer.received.poll(5, TimeUnit.SECONDS));
        } finally {
            edt(facade::close);
        }
    }

    private static WorldSnapshot combatSnapshot(long tick, MatchSnapshot match) {
        return new WorldSnapshot(tick, new ArenaSnapshot("combat", 960, 540, List.of()),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), match);
    }

    @Test
    void invalidRejectedAndCancelledConnectionsKeepHistory() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try (FacadeWebSocketPeer rejected = new FacadeWebSocketPeer();
                FacadeWebSocketPeer cancelled = new FacadeWebSocketPeer()) {
            Events events = new Events(facade);
            edt(() -> {
                facade.selectCharacter("VACIJUS");
                facade.addObserver(events);
                assertThrows(IllegalArgumentException.class, () -> facade.connect(URI.create("http://localhost/game")));
                assertTrue(facade.canUndoSelection());
                facade.connect(rejected.address());
            });
            assertEquals(new ListLobbies(null), rejected.received.poll(5, TimeUnit.SECONDS));
            rejected.send(new ErrorMessage("INVALID_MESSAGE", "Browser unavailable"));
            events.error.get(5, TimeUnit.SECONDS);
            edt(() -> {
                assertTrue(facade.canUndoSelection());
                facade.connect(cancelled.address());
            });
            assertEquals(new ListLobbies(null), cancelled.received.poll(5, TimeUnit.SECONDS));
            edt(() -> {
                facade.disconnect();
                assertTrue(facade.canUndoSelection());
                facade.undoSelection();
                assertEquals(SelectCharacter.DEFAULT_CHARACTER, facade.selectedCharacter());
                assertFalse(facade.canUndoSelection());
            });
            cancelled.clientClosed.get(5, TimeUnit.SECONDS);
            assertFalse(events.joined.isDone());
        } finally {
            edt(facade::close);
        }
    }

    @Test
    void queuedOldWelcomeSnapshotStatusAndNotificationCannotAffectNewAttempt() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try (FacadeWebSocketPeer old = new FacadeWebSocketPeer();
                FacadeWebSocketPeer current = new FacadeWebSocketPeer()) {
            Events events = new Events(facade);
            edt(() -> {
                facade.selectCharacter("GOGIS");
                facade.addObserver(events);
            });
            openBrowser(facade, old);
            edt(() -> facade.createLobby("Old"));
            assertEquals(new CreateLobby("Old"), old.received.poll(5, TimeUnit.SECONDS));
            edt(() -> {
                try {
                    Welcome oldWelcome = welcome("Old");
                    old.send(oldWelcome);
                    old.send(state(oldWelcome, "GOGIS", LobbyState.Phase.WAITING));
                    old.send(state(oldWelcome, "GOGIS", LobbyState.Phase.RUNNING));
                    old.send(snapshot());
                    old.send(new GameEventMessage("OLD", "Must be discarded"));
                    old.ping();
                    // Test-only EDT gate: PONG proves callbacks return without waiting for the EDT.
                    old.pong.get(5, TimeUnit.SECONDS);
                } catch (Exception exception) {
                    throw new AssertionError(exception);
                }
                facade.disconnect();
                facade.selectCharacter("VACIJUS");
            });
            openBrowser(facade, current);
            edt(() -> {
                assertTrue(facade.canUndoSelection(), "Queued old WELCOME must not clear new history");
                assertTrue(events.gameplay.isEmpty(), "All old queued gameplay/status events must be dropped");
            });
            Welcome welcome = admit(facade, current, events, "Current");
            assertEquals("VACIJUS", submit(facade, current).character());
            current.send(state(welcome, "VACIJUS", LobbyState.Phase.WAITING));
            events.confirmed.get(5, TimeUnit.SECONDS);
            edt(() -> assertFalse(facade.canUndoSelection()));
        } finally {
            edt(facade::close);
        }
    }

    @Test
    void transportFailurePreservesUndoHistory() throws Exception {
        URI unavailable;
        try (ServerSocket reservation = new ServerSocket(0)) {
            unavailable = URI.create("ws://localhost:" + reservation.getLocalPort() + "/game");
        }
        GameClientFacade facade = new GameClientFacade();
        Events events = new Events(facade);
        try {
            edt(() -> {
                facade.selectCharacter("GOGIS");
                facade.addObserver(events);
                facade.connect(unavailable);
            });
            events.error.get(5, TimeUnit.SECONDS);
            edt(() -> {
                assertTrue(facade.canUndoSelection());
                facade.undoSelection();
                assertEquals(SelectCharacter.DEFAULT_CHARACTER, facade.selectedCharacter());
            });
        } finally {
            edt(facade::close);
        }
    }

    @Test
    void closeReleasesActiveTransportIsIdempotentAndPreventsReconnect() throws Exception {
        GameClientFacade facade = new GameClientFacade();
        try (FacadeWebSocketPeer peer = new FacadeWebSocketPeer()) {
            Events events = new Events(facade);
            edt(() -> {
                facade.addObserver(events);
            });
            openBrowser(facade, peer);
            admit(facade, peer, events, "Closing");
            edt(() -> {
                facade.close();
                facade.close();
                assertThrows(IllegalStateException.class, () -> facade.connect(peer.address()));
            });
            peer.clientClosed.get(5, TimeUnit.SECONDS);
        } finally {
            edt(facade::close);
        }
    }

    private static void edt(Runnable action) throws Exception {
        SwingUtilities.invokeAndWait(action);
    }

    private static void openBrowser(GameClientFacade facade, FacadeWebSocketPeer peer) throws Exception {
        CompletableFuture<LobbyList> browser = new CompletableFuture<>();
        edt(() -> {
            facade.addObserver(new ClientEvents() {
                @Override
                public void onLobbyList(LobbyList page) { browser.complete(page); }
            });
            facade.connect(peer.address());
        });
        assertEquals(new ListLobbies(null), peer.received.poll(5, TimeUnit.SECONDS));
        peer.send(new LobbyList(List.of(), false));
        browser.get(5, TimeUnit.SECONDS);
    }

    private static Welcome admit(GameClientFacade facade, FacadeWebSocketPeer peer, Events events, String nickname)
            throws Exception {
        edt(() -> facade.createLobby(nickname));
        assertEquals(new CreateLobby(nickname), peer.received.poll(5, TimeUnit.SECONDS));
        Welcome welcome = welcome(nickname);
        peer.send(welcome);
        peer.send(state(welcome, null, LobbyState.Phase.WAITING));
        assertEquals(welcome, events.joined.get(5, TimeUnit.SECONDS));
        events.selecting.get(5, TimeUnit.SECONDS);
        return welcome;
    }

    private static SelectCharacter submit(GameClientFacade facade, FacadeWebSocketPeer peer) throws Exception {
        edt(facade::confirmCharacter);
        return assertInstanceOf(SelectCharacter.class, peer.received.poll(5, TimeUnit.SECONDS));
    }

    private static LobbyState state(Welcome welcome, String character, LobbyState.Phase phase) {
        return new LobbyState("ABC123", welcome.playerId(), phase,
                List.of(new LobbyMember(welcome.playerId(), welcome.slot(), welcome.nickname(), character)));
    }

    private static Welcome welcome(String nickname) {
        return new Welcome(UUID.randomUUID(), UUID.randomUUID(), 0, nickname);
    }

    private static WorldSnapshot snapshot() {
        return new WorldSnapshot(7, new ArenaSnapshot("training", 960, 540, List.of()),
                List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static final class Events implements ClientEvents {
        private final GameClientFacade facade;
        private final CompletableFuture<Welcome> joined = new CompletableFuture<>();
        private final CompletableFuture<WorldSnapshot> snapshot = new CompletableFuture<>();
        private final CompletableFuture<GameEventMessage> notification = new CompletableFuture<>();
        private final CompletableFuture<Void> selecting = new CompletableFuture<>();
        private final CompletableFuture<Void> confirmed = new CompletableFuture<>();
        private final CompletableFuture<ConnectionStatus> error = new CompletableFuture<>();
        private final List<String> gameplay = new ArrayList<>();
        private final List<ConnectionStatus> statuses = new ArrayList<>();
        private boolean allOnEdt = true;

        private Events(GameClientFacade facade) {
            this.facade = facade;
        }

        @Override
        public void onConnectionStatus(ConnectionStatus status) {
            allOnEdt &= SwingUtilities.isEventDispatchThread();
            statuses.add(status);
            if (status.state() == ConnectionStatus.State.CONNECTED) {
                assertFalse(facade.canUndoSelection());
                gameplay.add("CONNECTED");
            } else if (status.state() == ConnectionStatus.State.SELECTING) {
                selecting.complete(null);
            } else if (status.state() == ConnectionStatus.State.LOBBY) {
                assertFalse(facade.canUndoSelection());
                confirmed.complete(null);
            } else if (status.state() == ConnectionStatus.State.ERROR) {
                error.complete(status);
            }
        }

        @Override
        public void onJoined(Welcome welcome) {
            allOnEdt &= SwingUtilities.isEventDispatchThread();
            gameplay.add("joined");
            joined.complete(welcome);
        }

        @Override
        public void onSnapshot(WorldSnapshot world) {
            allOnEdt &= SwingUtilities.isEventDispatchThread();
            gameplay.add("snapshot");
            snapshot.complete(world);
        }

        @Override
        public void onGameEvent(GameEventMessage event) {
            allOnEdt &= SwingUtilities.isEventDispatchThread();
            gameplay.add("event");
            notification.complete(event);
        }
    }
}
