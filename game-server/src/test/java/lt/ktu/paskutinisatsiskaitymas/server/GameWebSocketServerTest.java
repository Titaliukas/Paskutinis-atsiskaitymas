package lt.ktu.paskutinisatsiskaitymas.server;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.protocol.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class GameWebSocketServerTest {
    private final JsonMessageCodec codec = new JsonMessageCodec();
    private final List<Peer> peers = new ArrayList<>();
    private GameWebSocketServer server;
    private HttpClient http;
    private Peer host;
    private boolean running;

    @Test
    void customBuildIsAppliedOverTheActualWebSocketJoinAndInputPath() throws Exception {
        Peer peer = connect("/game");
        admit(peer, new CreateLobby("Custom", ArenaId.TRAINING),
                new SelectCharacter("GOGIS", new StatAllocation(125, 125, 50)));
        Welcome welcome = peer.receive(Welcome.class, value -> true);
        startGame();
        WorldSnapshot joined = peer.receive(WorldSnapshot.class, value -> !value.players().isEmpty());
        assertEquals(125, player(joined, welcome).health());
        assertEquals(125, player(joined, welcome).maxHealth());
        peer.send(new InputState(0, false, true, false, false, false));
        WorldSnapshot moved = peer.receive(WorldSnapshot.class,
                value -> !value.players().isEmpty() && player(value, welcome).velocityX() > 0);
        assertEquals(260 * 1.25, player(moved, welcome).velocityX(), 1e-9);
    }

    @Test
    void examinatorInputSnapshotAndProneDamageAreAuthoritativeAndLobbyScoped() throws Exception {
        Peer owner = connect("/game");
        admit(owner, new CreateLobby("Inspector", ArenaId.TRAINING),
                new SelectCharacter("VACIJUS", StatAllocation.DEFAULT));
        Welcome inspector = owner.receive(Welcome.class, value -> true);
        Peer standing = connect("/game");
        admit(standing, new CreateLobby("Standing"));
        Welcome standingId = standing.receive(Welcome.class, value -> true);
        Peer dodge = connect("/game");
        admit(dodge, new CreateLobby("Dodge"));
        Welcome dodgeId = dodge.receive(Welcome.class, value -> true);
        Peer isolated = connect("/game");
        isolated.send(new CreateLobby("Isolated", ArenaId.TRAINING));
        Welcome isolatedId = isolated.receive(Welcome.class, value -> true);
        confirm(isolated, defaultSelection());
        isolated.send(new StartGame());
        startGame();
        owner.receive(WorldSnapshot.class, value -> value.players().size() == 3);
        dodge.send(new InputState(0, false, false, false, false, false, false, true));
        owner.receive(WorldSnapshot.class, value -> player(value, dodgeId).prone());
        owner.send(new InputState(0, false, false, false, false, false, true, false));
        WorldSnapshot scan = owner.receive(WorldSnapshot.class, value -> value.examinators().stream()
                .anyMatch(ability -> ability.ownerId().equals(inspector.playerId()) && ability.phase().equals("INSPECT")));
        assertEquals(100, player(scan, standingId).health());
        WorldSnapshot fired = owner.receive(WorldSnapshot.class, value -> value.examinators().stream()
                .anyMatch(ability -> ability.ownerId().equals(inspector.playerId()) && ability.phase().equals("FIRE")));
        var volley = fired.examinators().stream().filter(e -> e.ownerId().equals(inspector.playerId())).findFirst().orElseThrow();
        assertEquals(1, volley.shotSequence());
        assertEquals(1, volley.shots().size());
        assertEquals(70, player(fired, standingId).health());
        assertEquals(100, player(fired, dodgeId).health());
        assertTrue(player(fired, dodgeId).prone());
        WorldSnapshot shared = dodge.receive(WorldSnapshot.class, value -> value.examinators().stream()
                .anyMatch(e -> e.ownerId().equals(inspector.playerId()) && e.phase().equals("FIRE")));
        assertEquals(volley.shots().getFirst().endpointX(), shared.examinators().stream()
                .filter(e -> e.ownerId().equals(inspector.playerId())).findFirst().orElseThrow().shots().getFirst().endpointX());
        assertEquals(487, volley.shots().getFirst().originX());
        assertEquals(267, volley.shots().getFirst().originY());
        WorldSnapshot other = isolated.receive(WorldSnapshot.class, value -> value.tick() > fired.tick());
        assertEquals(List.of(isolatedId.playerId()), other.examinators().stream().map(ExaminatorSnapshot::ownerId).toList());
        assertEquals(100, other.players().getFirst().health());
        assertTrue(other.examinators().stream().allMatch(e -> e.shotSequence() == 0));
        WorldSnapshot expired = owner.receive(WorldSnapshot.class, value -> value.tick() > fired.tick() + 18);
        assertTrue(expired.examinators().stream().allMatch(e -> e.shots().isEmpty()));
        assertEquals(70, player(expired, standingId).health(), "Held activation cannot restart or repeat fire");
    }

    @BeforeEach
    void start() throws Exception {
        server = new GameWebSocketServer(new InetSocketAddress("127.0.0.1", 0));
        server.start();
        server.awaitStarted(Duration.ofSeconds(5));
        http = HttpClient.newHttpClient();
    }

    @AfterEach
    void stop() throws Exception {
        for (Peer peer : peers) {
            if (peer.socket != null) {
                peer.socket.abort();
            }
        }
        if (http != null) {
            http.shutdownNow();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    void trainingSelectionReachesTheRealLoopAndWireWithoutNPCs() throws Exception {
        Peer peer = connect("/game");
        admit(peer, new CreateLobby("Training", ArenaId.TRAINING));
        peer.receive(Welcome.class, value -> true);
        startGame();
        WorldSnapshot snapshot = peer.receive(WorldSnapshot.class, value -> value.players().size() == 1);
        assertEquals("training", snapshot.arena().arenaType());
        assertEquals(MatchSnapshot.Phase.TRAINING, snapshot.match().phase());
        peer.send(new PlayAgain(0));
        assertEquals("REMATCH_UNAVAILABLE", peer.receive(ErrorMessage.class, value -> true).code());
        assertEquals(new PlatformSnapshot(0, 448, 960, 92), snapshot.arena().platforms().getFirst());
        assertEquals(3, snapshot.arena().platforms().size());
        WorldSnapshot later = peer.receive(WorldSnapshot.class, value -> value.tick() > snapshot.tick()
                && value.arena().platforms().get(1).x() != snapshot.arena().platforms().get(1).x()
                && value.arena().platforms().get(2).y() != snapshot.arena().platforms().get(2).y());
        assertEquals(snapshot.arena().platforms().getFirst(), later.arena().platforms().getFirst());
        assertTrue(snapshot.npcs().isEmpty());
        assertEquals(384, snapshot.players().getFirst().y());
    }

    @Test
    void twoPlayersReceiveSnapshotsAndMoveIndependently() throws Exception {
        Peer first = connect("/game");
        Peer second = connect("/game");
        admit(first, new CreateLobby("First"));
        Welcome a = first.receive(Welcome.class, value -> value.nickname().equals("First"));
        first.send(new StartGame());
        assertEquals("COMBAT_REQUIRES_TWO_PLAYERS", first.receive(ErrorMessage.class, value -> true).code());
        admit(second, new CreateLobby("Second"));
        Welcome b = second.receive(Welcome.class, value -> value.nickname().equals("Second"));
        assertNotEquals(a.playerId(), b.playerId());
        assertNotEquals(a.slot(), b.slot());

        startGame();
        WorldSnapshot initial = first.receive(WorldSnapshot.class, value -> value.players().size() == 2);
        assertEquals(List.of(
                new PlatformSnapshot(45, 215, 870, 6),
                new PlatformSnapshot(333, 344, 294, 6),
                new PlatformSnapshot(210, 280, 120, 6, "service"),
                new PlatformSnapshot(0, 421, 960, 119)), initial.arena().platforms().subList(0, 4));
        assertEquals(6, initial.arena().platforms().size());
        assertEquals("combat", initial.arena().arenaType());
        assertEquals(MatchSnapshot.Phase.STARTING, initial.match().phase());
        assertTrue(initial.npcs().isEmpty());
        WorldSnapshot countdown = first.receive(WorldSnapshot.class, value -> value.match().phase() == MatchSnapshot.Phase.COUNTDOWN);
        assertEquals(3, countdown.match().remainingSeconds());
        assertTrue(countdown.npcs().isEmpty());
        WorldSnapshot wave = first.receive(WorldSnapshot.class, value -> value.match().phase() == MatchSnapshot.Phase.NPC_WAVE);
        assertEquals(1, wave.match().waveNumber());
        assertEquals(2, wave.npcs().size());
        assertTrue(wave.npcs().stream().allMatch(npc -> List.of("PATROL", "CHASE", "ATTACK", "FLEE")
                .contains(npc.activity())));
        WorldSnapshot secondView = second.receive(WorldSnapshot.class, value -> value.npcs().size() == 2);
        assertEquals(wave.npcs().stream().map(NPCSnapshot::id).toList(),
                secondView.npcs().stream().map(NPCSnapshot::id).toList());
        double firstX = player(initial, a).x();
        double secondX = player(initial, b).x();
        first.send(new InputState(0, false, true, false, false, false));
        WorldSnapshot moved = first.receive(WorldSnapshot.class,
                value -> value.players().size() == 2 && player(value, a).x() > firstX);
        assertEquals(secondX, player(moved, b).x(), 0.000_001);

        first.send(new InputState(1, false, false, false, false, false));
        first.send(new Ping("one"));
        assertEquals(new Pong("one"), first.receive(Pong.class, value -> value.requestId().equals("one")));

        second.send(new LeaveLobby());
        second.receive(LobbyClosed.class, value -> true);
        WorldSnapshot finished = first.receive(WorldSnapshot.class, value -> value.match().phase() == MatchSnapshot.Phase.FINISHED);
        assertEquals(new MatchSnapshot.Participant(a.playerId(), a.nickname()), finished.match().outcome().winner());
        assertTrue(finished.match().eliminations().isEmpty());
        WorldSnapshot later = first.receive(WorldSnapshot.class, value -> value.tick() > finished.tick());
        assertEquals(finished.match().outcome(), later.match().outcome());
    }

    @Test
    @Timeout(35)
    void threeClientsCanReplayWithSpectatorsAndReadinessFollowsConnectedGuests() throws Exception {
        Peer first = connect("/game");
        Peer second = connect("/game");
        Peer third = connect("/game");
        admit(first, new CreateLobby("Host"), new SelectCharacter("VACIJUS", StatAllocation.DEFAULT));
        Welcome hostId = first.receive(Welcome.class, value -> true);
        admit(second, new CreateLobby("Ready guest"),
                new SelectCharacter("GOGIS", new StatAllocation(125, 100, 75)));
        Welcome guestId = second.receive(Welcome.class, value -> true);
        admit(third, new CreateLobby("Later player"),
                new SelectCharacter("JURGELINIS", new StatAllocation(75, 125, 100)));
        Welcome spectatorId = third.receive(Welcome.class, value -> true);
        startGame();
        WorldSnapshot initialWave = first.receive(WorldSnapshot.class,
                value -> value.match().phase() == MatchSnapshot.Phase.NPC_WAVE);
        assertEquals(3, initialWave.players().size());
        WorldSnapshot result = winCombatRound(first, initialWave, hostId, second, guestId, 8);
        WorldSnapshot stats = awaitStats(first, result);
        assertEquals(Set.of(guestId.playerId(), spectatorId.playerId()),
                stats.match().eliminations().stream().map(MatchSnapshot.Participant::playerId)
                        .collect(Collectors.toSet()));
        assertEquals(stats, second.receive(WorldSnapshot.class, value -> value.tick() == stats.tick()));
        assertEquals(stats, third.receive(WorldSnapshot.class, value -> value.tick() == stats.tick()));

        first.send(new PlayAgain(0));
        assertEquals("GUEST_READY_REQUIRED", first.receive(ErrorMessage.class, value -> true).code());
        second.send(new SetRematchReady(0, true));
        awaitReady(first, guestId.playerId());
        second.send(new PlayAgain(0));
        assertEquals("HOST_REQUIRED", second.receive(ErrorMessage.class, value -> true).code());
        WorldSnapshot stillStats = first.receive(WorldSnapshot.class, value -> value.tick() >= stats.tick() + 10);
        assertEquals(stats.match(), stillStats.match(), "Ready alone must keep showing the same result");
        second.send(new SetRematchReady(0, false));
        awaitReady(first);
        first.send(new PlayAgain(0));
        assertEquals("GUEST_READY_REQUIRED", first.receive(ErrorMessage.class, value -> true).code());
        second.send(new SetRematchReady(0, true));
        awaitReady(first, guestId.playerId());

        first.send(new PlayAgain(0));
        first.send(new PlayAgain(0));
        LobbyState reset = awaitReady(first);
        assertEquals(first.code.get(), reset.code());
        assertEquals(3, reset.members().size());
        assertEquals("REMATCH_UNAVAILABLE", first.receive(ErrorMessage.class, value -> true).code());
        WorldSnapshot next = first.receive(WorldSnapshot.class, value -> value.match().round() == 1);
        assertEquals(MatchSnapshot.Phase.STARTING, next.match().phase());
        assertTrue(next.tick() > stillStats.tick());
        assertEquals(List.of(hostId.playerId(), guestId.playerId()), playerIds(next));
        assertEquals(125, player(next, guestId).health());
        assertEquals("GOGIS", player(next, guestId).character());
        assertEquals(0, player(next, guestId).stressLevel());
        assertEquals(0, next.match().waveNumber());
        assertNull(next.match().outcome());
        assertTrue(next.match().eliminations().isEmpty());
        assertTrue(next.npcs().isEmpty());
        assertTrue(next.items().isEmpty());
        assertTrue(next.attacks().isEmpty());
        assertTrue(next.projectiles().isEmpty());
        assertEquals(next, third.receive(WorldSnapshot.class, value -> value.tick() == next.tick()));

        first.send(new InputState(900, true, false, true, true, true, true, true, 0));
        third.send(new InputState(901, true, false, true, true, true, true, true, 1));
        WorldSnapshot nextWave = first.receive(WorldSnapshot.class,
                value -> value.match().phase() == MatchSnapshot.Phase.NPC_WAVE);
        WorldSnapshot afterOldInput = first.receive(WorldSnapshot.class, value -> value.tick() >= nextWave.tick() + 12);
        assertEquals(player(next, hostId).x(), player(afterOldInput, hostId).x());
        assertTrue(afterOldInput.attacks().isEmpty());
        assertEquals(List.of(hostId.playerId(), guestId.playerId()), playerIds(afterOldInput));
        WorldSnapshot nextResult = winCombatRound(first, afterOldInput, hostId, second, guestId, 4);
        WorldSnapshot nextStats = awaitStats(first, nextResult);
        assertEquals(new MatchSnapshot.Participant(hostId.playerId(), hostId.nickname()), nextStats.match().outcome().winner());
        assertEquals(nextStats, third.receive(WorldSnapshot.class, value -> value.tick() == nextStats.tick()));

        second.send(new SetRematchReady(1, true));
        awaitReady(first, guestId.playerId());
        second.send(new LeaveLobby());
        second.receive(LobbyClosed.class, value -> true);
        assertEquals(2, awaitReady(first).members().size());
        first.send(new PlayAgain(1));
        assertEquals("GUEST_READY_REQUIRED", first.receive(ErrorMessage.class, value -> true).code());
        third.send(new SetRematchReady(1, true));
        awaitReady(first, spectatorId.playerId());
        first.send(new PlayAgain(0));
        assertEquals("REMATCH_UNAVAILABLE", first.receive(ErrorMessage.class, value -> true).code());
        first.send(new PlayAgain(1));
        WorldSnapshot later = third.receive(WorldSnapshot.class, value -> value.match().round() == 2);
        assertEquals(List.of(hostId.playerId(), spectatorId.playerId()), playerIds(later));
        assertEquals(75, player(later, spectatorId).health());
        assertEquals("JURGELINIS", player(later, spectatorId).character());

        first.send(new LeaveLobby());
        assertTrue(third.receive(LobbyClosed.class, value -> true).reason().contains("host left"));
    }

    private static List<UUID> playerIds(WorldSnapshot snapshot) {
        return snapshot.players().stream().map(PlayerSnapshot::playerId).toList();
    }

    private static LobbyState awaitReady(Peer peer, UUID... guestIds) throws Exception {
        return peer.receive(LobbyState.class, state -> state.readyGuests().equals(List.of(guestIds)));
    }

    private static WorldSnapshot awaitStats(Peer peer, WorldSnapshot result) throws Exception {
        WorldSnapshot stats = peer.receive(WorldSnapshot.class,
                value -> value.match().phase() == MatchSnapshot.Phase.POST_MATCH_STATS);
        assertEquals(2 * GameConstants.TICK_RATE, stats.tick() - result.tick());
        assertEquals(result.match().outcome(), stats.match().outcome());
        assertEquals(result.match().waveNumber(), stats.match().waveNumber());
        return stats;
    }

    private static WorldSnapshot winCombatRound(Peer host, WorldSnapshot wave, Welcome hostId, Peer guest,
            Welcome guestId, int shots) throws Exception {
        long round = wave.match().round();
        guest.send(new InputState(0, false, true, false, false, false, false, false, round));
        host.send(new InputState(0, true, false, false, false, false, false, false, round));
        host.receive(WorldSnapshot.class, value -> player(value, hostId).velocityX() < 0);
        host.send(new InputState(1, false, false, false, false, false, false, false, round));
        host.receive(WorldSnapshot.class, value -> player(value, guestId).x() < 35);
        guest.send(new InputState(1, false, false, false, false, false, false, false, round));
        host.receive(WorldSnapshot.class, value -> player(value, guestId).velocityX() == 0);
        for (int shot = 0; shot < shots; shot++) {
            long sequence = 2L + 2L * shot;
            host.send(new InputState(sequence, false, false, false, true, false, false, false, round));
            host.send(new InputState(sequence + 1, false, false, false, false, false, false, false, round));
            if (shot + 1 < shots) {
                var fired = host.receive(WorldSnapshot.class, value -> value.attacks().stream()
                        .anyMatch(attack -> attack.sourceId().equals(hostId.playerId())));
                long afterCooldown = fired.tick() + (long) Math.ceil(
                        GameConstants.RANGED_COOLDOWN_SECONDS * GameConstants.TICK_RATE);
                host.receive(WorldSnapshot.class, value -> value.tick() >= afterCooldown);
            }
        }
        return host.receive(WorldSnapshot.class, value -> value.match().phase() == MatchSnapshot.Phase.FINISHED);
    }

    @Test
    void playersCanChooseTheSameCharacterAndSnapshotsKeepTheirChoice() throws Exception {
        Peer first = connect("/game");
        Peer second = connect("/game");
        admit(first, new CreateLobby("First"), new SelectCharacter("VACIJUS", StatAllocation.DEFAULT));
        admit(second, new CreateLobby("Second"), new SelectCharacter("VACIJUS", StatAllocation.DEFAULT));
        first.receive(Welcome.class, value -> value.nickname().equals("First"));
        second.receive(Welcome.class, value -> value.nickname().equals("Second"));

        startGame();
        WorldSnapshot snapshot = first.receive(WorldSnapshot.class,
                value -> value.players().size() == 2
                        && value.players().stream().allMatch(player -> "VACIJUS".equals(player.character())));

        assertEquals(2, snapshot.players().size());
    }

    @Test
    void twoClientsReceiveIdenticalProjectileAndSlowdownFactsForTheSameTicks() throws Exception {
        Peer first = connect("/game");
        Peer second = connect("/game");
        admit(first, new CreateLobby("First"));
        admit(second, new CreateLobby("Second"));
        first.receive(Welcome.class, value -> true);
        second.receive(Welcome.class, value -> true);
        startGame();
        WorldSnapshot flying = first.receive(WorldSnapshot.class,
                value -> value.players().size() == 2 && !value.projectiles().isEmpty());
        WorldSnapshot otherFlying = second.receive(WorldSnapshot.class, value -> value.tick() == flying.tick());
        assertEquals(flying, otherFlying);
        assertTrue(flying.projectiles().stream().allMatch(shot -> shot.projectileType().equals("BOOK")));
        WorldSnapshot slowed = first.receive(WorldSnapshot.class,
                value -> value.players().size() == 2 && value.players().stream().anyMatch(PlayerSnapshot::slowed));
        WorldSnapshot otherSlowed = second.receive(WorldSnapshot.class, value -> value.tick() == slowed.tick());
        assertEquals(slowed, otherSlowed);
        assertTrue(slowed.projectiles().size() <= 8);
    }

    @Test
    void fourPlayersReceiveUniqueSlotsAndMoveIndependently() throws Exception {
        List<Peer> players = new ArrayList<>();
        List<Welcome> welcomes = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            Peer peer = connect("/game");
            admit(peer, new CreateLobby("Player " + index));
            players.add(peer);
            welcomes.add(peer.receive(Welcome.class, value -> true));
        }
        assertEquals(4, welcomes.stream().map(Welcome::playerId).distinct().count());
        assertEquals(List.of(0, 1, 2, 3), welcomes.stream().map(Welcome::slot).sorted().toList());
        startGame();
        Peer observer = players.getFirst();
        for (Peer peer : players) {
            WorldSnapshot view = peer.receive(WorldSnapshot.class, value -> value.match().phase() == MatchSnapshot.Phase.NPC_WAVE);
            assertEquals(4, view.players().stream().map(PlayerSnapshot::playerId).distinct().count());
            assertEquals(2, view.npcs().size());
        }
        for (int index = 0; index < 4; index++) {
            Welcome active = welcomes.get(index);
            WorldSnapshot before = observer.receive(WorldSnapshot.class,
                    value -> value.players().size() == 4 && value.players().stream().allMatch(p -> p.velocityX() == 0));
            players.get(index).send(new InputState(0, false, true, false, false, false));
            WorldSnapshot moved = observer.receive(WorldSnapshot.class,
                    value -> value.tick() > before.tick() && value.players().size() == 4
                            && player(value, active).x() > player(before, active).x());
            for (Welcome other : welcomes) {
                if (!other.playerId().equals(active.playerId())) {
                    assertEquals(player(before, other).x(), player(moved, other).x(), 0.000_001);
                }
            }
            players.get(index).send(new InputState(1, false, false, false, false, false));
            observer.receive(WorldSnapshot.class,
                    value -> value.tick() > moved.tick() && player(value, active).velocityX() == 0);
        }
    }

    @Test
    void waitingLobbyReusesGuestSlotButRunningLobbyRejectsAllNewEntries() throws Exception {
        Peer first = connect("/game");
        admit(first, new CreateLobby("Host"));
        first.receive(Welcome.class, value -> true);
        List<Peer> guests = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            Peer guest = connect("/game");
            admit(guest, new CreateLobby("Guest " + index));
            guest.receive(Welcome.class, value -> true);
            guests.add(guest);
        }
        Peer fifth = connect("/game");
        fifth.send(new JoinLobby(first.code.get(), "Fifth"));
        assertEquals("LOBBY_FULL", fifth.receive(ErrorMessage.class, value -> true).code());
        guests.getFirst().send(new LeaveLobby());
        guests.getFirst().receive(LobbyClosed.class, value -> true);
        guests.getFirst().send(new ListLobbies(null));
        assertEquals(3, guests.getFirst().receive(LobbyList.class, value -> true).rooms().getFirst().playerCount());
        fifth.send(new JoinLobby(first.code.get(), "Replacement"));
        Welcome replacement = fifth.receive(Welcome.class, value -> true);
        assertEquals(1, replacement.slot());
        confirm(fifth, defaultSelection());
        startGame();
        first.receive(WorldSnapshot.class, value -> value.players().size() == 4);
        fifth.socket.sendClose(1000, "leave").get(5, TimeUnit.SECONDS);
        first.receive(WorldSnapshot.class, value -> value.players().size() == 3);
        Peer late = connect("/game");
        late.send(new JoinLobby(first.code.get(), "Replacement"));
        assertEquals("LOBBY_STARTED", late.receive(ErrorMessage.class, value -> true).code());
    }

    @Test
    void validatesDirectionAndMalformedMessagesWithoutLosingConnection() throws Exception {
        Peer peer = connect("/game");
        peer.send(new InputState(0, false, true, false, false, false));
        assertEquals("HANDSHAKE_REQUIRED", peer.receive(ErrorMessage.class,
                value -> value.code().equals("HANDSHAKE_REQUIRED")).code());
        peer.socket.sendText("not-json", true).get(5, TimeUnit.SECONDS);
        assertEquals("INVALID_MESSAGE", peer.receive(ErrorMessage.class,
                value -> value.code().equals("INVALID_MESSAGE")).code());
        admit(peer, new CreateLobby("Player"));
        peer.receive(Welcome.class, value -> true);
        peer.send(new CreateLobby("Replacement"));
        assertEquals("ALREADY_CONNECTED", peer.receive(ErrorMessage.class,
                value -> value.code().equals("ALREADY_CONNECTED")).code());
        peer.send(new WorldSnapshot(0, new ArenaSnapshot("combat", 1, 1, List.of()), List.of(), List.of(), List.of(), List.of(), List.of()));
        assertEquals("UNEXPECTED_MESSAGE", peer.receive(ErrorMessage.class,
                value -> value.code().equals("UNEXPECTED_MESSAGE")).code());
    }

    @Test
    void reassemblesFragmentedJoinAndRejectsWrongPathAndBinary() throws Exception {
        Peer fragmented = connect("/game");
        fragmented.socket.sendText("{\"type\":\"CREATE_LOBBY\",", false).get(5, TimeUnit.SECONDS);
        fragmented.socket.sendText("\"nickname\":\"Fragmented\"}", true)
                .get(5, TimeUnit.SECONDS);
        assertEquals("Fragmented", fragmented.receive(Welcome.class, value -> true).nickname());
        assertEquals(ArenaId.COMBAT, fragmented.receive(LobbyState.class, value -> true).arenaType());

        Peer wrongPath = connect("/other");
        assertEquals(1008, wrongPath.closed.get(5, TimeUnit.SECONDS));
        Peer binary = connect("/game");
        binary.socket.sendBinary(ByteBuffer.wrap(new byte[]{1}), true).get(5, TimeUnit.SECONDS);
        assertEquals(1003, binary.closed.get(5, TimeUnit.SECONDS));
    }

    @Test
    void cleanShutdownClosesClientsAndTerminatesGameLoop() throws Exception {
        Peer peer = joined("Player");
        startGame();
        peer.receive(WorldSnapshot.class, value -> true);
        server.close();
        assertEquals(1001, peer.closed.get(5, TimeUnit.SECONDS));
        assertTrue(server.isGameLoopTerminated());
        server = null;
        assertTrue(Thread.getAllStackTraces().keySet().stream()
                .noneMatch(thread -> thread.isAlive() && thread.getName().equals("authoritative-game-loop")));
    }

    @Test
    void independentLobbiesIsolateWorldsEventsAndHostClosure() throws Exception {
        Peer firstHost = connect("/game");
        firstHost.send(new CreateLobby("Alpha"));
        Welcome alpha = firstHost.receive(Welcome.class, value -> true);
        String firstCode = firstHost.code.get(5, TimeUnit.SECONDS);
        Peer guest = connect("/game");
        guest.send(new JoinLobby(firstCode, "AlphaGuest"));
        Welcome alphaGuest = guest.receive(Welcome.class, value -> true);
        firstHost.receive(LobbyState.class, value -> value.members().size() == 2);
        Peer secondHost = connect("/game");
        secondHost.send(new CreateLobby("Beta", ArenaId.TRAINING));
        Welcome beta = secondHost.receive(Welcome.class, value -> true);
        String secondCode = secondHost.code.get(5, TimeUnit.SECONDS);
        assertNotEquals(firstCode, secondCode);
        confirm(firstHost, defaultSelection());
        confirm(guest, defaultSelection());
        confirm(secondHost, defaultSelection());
        firstHost.send(new StartGame());
        secondHost.send(new StartGame());
        WorldSnapshot first = firstHost.receive(WorldSnapshot.class, value -> value.players().size() == 2);
        WorldSnapshot second = secondHost.receive(WorldSnapshot.class, value -> value.players().size() == 1);
        assertEquals(List.of(alpha.playerId(), alphaGuest.playerId()),
                first.players().stream().map(PlayerSnapshot::playerId).toList());
        assertEquals(beta.playerId(), second.players().getFirst().playerId());
        firstHost.send(new InputState(0, false, true, false, false, false));
        firstHost.receive(WorldSnapshot.class, value -> player(value, alpha).x() > player(first, alpha).x());
        WorldSnapshot unchanged = secondHost.receive(WorldSnapshot.class, value -> value.tick() > second.tick() + 3);
        assertEquals(player(second, beta).x(), player(unchanged, beta).x());
        firstHost.socket.sendClose(1000, "host leaves").get(5, TimeUnit.SECONDS);
        assertTrue(guest.receive(LobbyClosed.class, value -> true).reason().contains("host"));
        secondHost.send(new Ping("still-alive"));
        secondHost.receive(Pong.class, value -> value.requestId().equals("still-alive"));
        secondHost.receive(WorldSnapshot.class, value -> value.tick() > unchanged.tick());
        assertTrue(firstHost.observed.stream().filter(GameEventMessage.class::isInstance)
                .map(GameEventMessage.class::cast).anyMatch(event -> event.text().contains("Alpha")));
        assertTrue(secondHost.observed.stream().filter(GameEventMessage.class::isInstance)
                .map(GameEventMessage.class::cast).anyMatch(event -> event.text().contains("Beta")));
        assertFalse(secondHost.observed.stream().filter(GameEventMessage.class::isInstance)
                .map(GameEventMessage.class::cast).anyMatch(event -> event.text().contains("Alpha")));
        assertTrue(secondHost.observed.stream().filter(WorldSnapshot.class::isInstance).map(WorldSnapshot.class::cast)
                .allMatch(world -> world.players().stream().allMatch(player -> player.playerId().equals(beta.playerId()))));
        assertFalse(secondHost.observed.stream().anyMatch(LobbyClosed.class::isInstance));
        server.close();
        assertTrue(server.isGameLoopTerminated());
        server = null;
    }

    @Test
    void waitingHostDepartureClosesOnlyItsLobbyAndNoWorldRunsBeforeStart() throws Exception {
        Peer first = connect("/game");
        first.send(new CreateLobby("Host"));
        first.receive(Welcome.class, value -> true);
        Peer guest = connect("/game");
        guest.send(new JoinLobby(first.code.get(5, TimeUnit.SECONDS), "Guest"));
        guest.receive(Welcome.class, value -> true);
        guest.send(new StartGame());
        assertEquals("HOST_REQUIRED", guest.receive(ErrorMessage.class, value -> true).code());
        guest.send(new InputState(0, true, false, false, false, false));
        assertEquals("GAME_NOT_STARTED", guest.receive(ErrorMessage.class, value -> true).code());
        guest.send(new Ping("waiting"));
        guest.receive(Pong.class, value -> true);
        assertFalse(guest.observed.stream().anyMatch(WorldSnapshot.class::isInstance));
        first.socket.sendClose(1000, "leave").get(5, TimeUnit.SECONDS);
        guest.receive(LobbyClosed.class, value -> true);
        guest.send(new ListLobbies(null));
        assertTrue(guest.receive(LobbyList.class, value -> true).rooms().isEmpty());
        guest.send(new JoinLobby(first.code.get(), "Again"));
        assertEquals("LOBBY_NOT_FOUND", guest.receive(ErrorMessage.class, value -> true).code());
        guest.send(new CreateLobby("New host"));
        guest.receive(Welcome.class, value -> value.nickname().equals("New host"));
    }

    private void admit(Peer peer, CreateLobby request) throws Exception {
        admit(peer, request, defaultSelection());
    }

    private void admit(Peer peer, CreateLobby request, SelectCharacter selection) throws Exception {
        if (host == null) {
            host = peer;
            peer.send(request);
        } else {
            peer.send(new JoinLobby(host.code.get(5, TimeUnit.SECONDS), request.nickname()));
        }
        peer.code.get(5, TimeUnit.SECONDS);
        confirm(peer, selection);
    }

    private static SelectCharacter defaultSelection() {
        return new SelectCharacter(SelectCharacter.DEFAULT_CHARACTER, StatAllocation.DEFAULT);
    }

    private void confirm(Peer peer, SelectCharacter selection) throws Exception {
        peer.send(selection);
        assertEquals(selection.character(), peer.confirmed.get(5, TimeUnit.SECONDS));
    }

    private void startGame() throws Exception {
        if (!running) {
            running = true;
            host.send(new StartGame());
        }
    }

    private Peer joined(String nickname) throws Exception {
        Peer peer = connect("/game");
        admit(peer, new CreateLobby(nickname, ArenaId.TRAINING));
        peer.receive(Welcome.class, value -> value.nickname().equals(nickname));
        return peer;
    }

    private Peer connect(String path) throws Exception {
        Peer peer = new Peer();
        peers.add(peer);
        peer.socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5))
                .buildAsync(URI.create("ws://127.0.0.1:" + server.getPort() + path), peer).get(5, TimeUnit.SECONDS);
        return peer;
    }

    private static PlayerSnapshot player(WorldSnapshot snapshot, Welcome welcome) {
        return snapshot.players().stream()
                .filter(player -> player.playerId().equals(welcome.playerId()))
                .findFirst().orElseThrow();
    }

    private final class Peer implements WebSocket.Listener {
        private final List<Message> observed = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        private final CompletableFuture<Integer> closed = new CompletableFuture<>();
        private final StringBuilder fragments = new StringBuilder();
        private WebSocket socket;
        private final CompletableFuture<String> code = new CompletableFuture<>();
        private final CompletableFuture<String> confirmed = new CompletableFuture<>();
        private UUID playerId;

        void send(Message message) throws Exception {
            socket.sendText(codec.encode(message), true).get(5, TimeUnit.SECONDS);
        }

        <T extends Message> T receive(Class<T> type, Predicate<T> predicate) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (System.nanoTime() < deadline) {
                String json = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (json == null) {
                    continue;
                }
                Message message = codec.decode(json);
                if (type.isInstance(message)) {
                    T value = type.cast(message);
                    if (predicate.test(value)) {
                        return value;
                    }
                }
            }
            fail("Timed out waiting for " + type.getSimpleName());
            throw new AssertionError();
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            fragments.append(data);
            if (last) {
                String json = fragments.toString();
                try {
                    Message decoded = codec.decode(json);
                    observed.add(decoded);
                    if (decoded instanceof Welcome welcome) {
                        playerId = welcome.playerId();
                    } else if (decoded instanceof LobbyState state) {
                        code.complete(state.code());
                        state.members().stream().filter(member -> member.playerId().equals(playerId))
                                .map(LobbyMember::character).filter(java.util.Objects::nonNull)
                                .findFirst().ifPresent(confirmed::complete);
                    }
                } catch (ProtocolException exception) {
                    code.completeExceptionally(exception);
                }
                inbox.add(json);
                fragments.setLength(0);
            }
            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int code, String reason) {
            closed.complete(code);
            return CompletableFuture.completedFuture(null);
        }
    }
}
