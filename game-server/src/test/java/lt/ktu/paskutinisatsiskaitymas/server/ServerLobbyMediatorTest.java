package lt.ktu.paskutinisatsiskaitymas.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import lt.ktu.paskutinisatsiskaitymas.protocol.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(15)
class ServerLobbyMediatorTest {
    private static final class Participant {
        final List<Message> messages = new CopyOnWriteArrayList<>();
        final BlockingQueue<Message> inbox = new LinkedBlockingQueue<>();
        final ConnectionSession session = new ConnectionSession(message -> {
            messages.add(message);
            inbox.add(message);
        });

        <T> T last(Class<T> type) {
            return messages.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
        }

        <T extends Message> T await(Class<T> type, Predicate<T> match) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            Message message;
            while ((message = inbox.poll(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) != null) {
                if (type.isInstance(message) && match.test(type.cast(message))) {
                    return type.cast(message);
                }
                if (System.nanoTime() >= deadline) {
                    break;
                }
            }
            return fail("Timed out waiting for " + type.getSimpleName());
        }
    }

    @Test
    void trainingConsoleChangesOnlyTheRequesterAndResetRestoresTheirConfirmedBuild() throws Exception {
        try (var mediator = new ServerLobbyMediator()) {
            var router = new MessageRouter(mediator);
            Participant host = new Participant();
            Participant guest = new Participant();
            router.route(host.session, new CreateLobby("Host", ArenaId.TRAINING));
            router.route(guest.session, new JoinLobby(host.session.lobbyCode, "Guest"));
            router.route(host.session, new SelectCharacter("GOGIS", StatAllocation.DEFAULT));
            router.route(guest.session, new SelectCharacter("GOGIS", new StatAllocation(125, 125, 50)));
            assertFalse(console(router, guest, "reset").success());
            router.route(host.session, new StartGame());
            WorldSnapshot initial = host.await(WorldSnapshot.class, value -> value.players().size() == 2);
            double spawnX = player(initial, guest).x();

            assertEquals(new ConsoleResult(true, "health set to 237%"), console(router, guest, "/STAT health 237"));
            WorldSnapshot buffed = host.await(WorldSnapshot.class, value -> player(value, guest).maxHealth() == 237);
            assertEquals(237, player(buffed, guest).health());
            assertEquals(100, player(buffed, host).maxHealth());
            assertTrue(host.messages.stream().noneMatch(ConsoleResult.class::isInstance));
            assertFalse(console(router, guest, "stat health 1001").success());
            assertFalse(console(router, guest, "stat health 2.5").success());
            assertFalse(console(router, guest, "stat strength 250").success());
            assertTrue(console(router, guest, "help").message().contains("stat <health|speed|jump> <number|random>"));

            ConsoleResult random = console(router, guest, "stat jump random");
            assertTrue(random.success());
            assertTrue(random.message().matches("jump set to ([1-9][0-9]{0,2}|1000)%"));
            assertTrue(console(router, guest, "stat speed 175").success());
            router.route(guest.session, new InputState(0, true, false, false, false, false));
            WorldSnapshot moving = guest.await(WorldSnapshot.class, value -> player(value, guest).x() < spawnX);
            assertEquals(-455, player(moving, guest).velocityX(), 1e-9);
            assertEquals(237, player(moving, guest).maxHealth());

            router.route(guest.session, new InputState(1, false, false, false, false, false));
            assertTrue(console(router, guest, "reset").success());
            WorldSnapshot reset = host.await(WorldSnapshot.class, value -> value.tick() > moving.tick()
                    && player(value, guest).maxHealth() == 125);
            assertEquals(spawnX, player(reset, guest).x());
            assertEquals(125, player(reset, guest).health());
            router.route(guest.session, new InputState(2, true, false, false, false, false));
            WorldSnapshot restored = guest.await(WorldSnapshot.class,
                    value -> value.tick() > reset.tick() && player(value, guest).velocityX() < 0);
            assertEquals(-325, player(restored, guest).velocityX(), 1e-9);
        }
    }

    @Test
    void combatAndTrainingLobbiesRunTogetherAndKeepTheirSelectedRules() throws Exception {
        try (var mediator = new ServerLobbyMediator()) {
            var router = new MessageRouter(mediator);
            Participant combat = new Participant();
            Participant combatGuest = new Participant();
            Participant training = new Participant();
            Participant guest = new Participant();
            Participant browser = new Participant();
            var defaultRequest = new JsonMessageCodec().decode(
                    "{\"type\":\"CREATE_LOBBY\",\"nickname\":\"Combat host\"}");
            router.route(combat.session, defaultRequest);
            router.route(training.session, new CreateLobby("Training host", ArenaId.TRAINING));
            router.route(browser.session, new ListLobbies(null));
            List<LobbySummary> rooms = browser.last(LobbyList.class).rooms();
            assertEquals(2, rooms.size());
            assertEquals(ArenaId.COMBAT, rooms.stream().filter(room -> room.code().equals(combat.session.lobbyCode))
                    .findFirst().orElseThrow().arenaType());
            assertEquals(ArenaId.TRAINING, rooms.stream().filter(room -> room.code().equals(training.session.lobbyCode))
                    .findFirst().orElseThrow().arenaType());

            router.route(guest.session, new JoinLobby(training.session.lobbyCode, "Guest"));
            assertEquals(ArenaId.TRAINING, guest.last(LobbyState.class).arenaType());
            router.route(combatGuest.session, new JoinLobby(combat.session.lobbyCode, "Combat guest"));
            for (Participant member : List.of(combat, combatGuest, training, guest)) {
                router.route(member.session, new SelectCharacter("GOGIS", StatAllocation.DEFAULT));
            }
            router.route(combat.session, new StartGame());
            router.route(training.session, new StartGame());
            assertEquals(ArenaId.COMBAT, combat.last(LobbyState.class).arenaType());
            assertEquals(ArenaId.TRAINING, guest.last(LobbyState.class).arenaType());
            assertEquals(new ConsoleResult(false, "The console is available only in Training"),
                    console(router, combat, "stat health 900"));
            assertTrue(console(router, guest, "stat health 237").success());

            WorldSnapshot combatView = combat.await(WorldSnapshot.class,
                    value -> value.match().phase() == MatchSnapshot.Phase.NPC_WAVE);
            assertEquals("combat", combatView.arena().arenaType());
            assertEquals(2, combatView.players().size());
            assertEquals(2, combatView.npcs().size());
            assertEquals(100, player(combatView, combat).maxHealth());
            WorldSnapshot trainingView = training.await(WorldSnapshot.class,
                    value -> value.players().size() == 2 && player(value, guest).maxHealth() == 237);
            assertEquals("training", trainingView.arena().arenaType());
            assertTrue(trainingView.npcs().isEmpty());
            assertEquals(100, player(trainingView, training).maxHealth());
        }
    }

    private static ConsoleResult console(MessageRouter router, Participant participant, String line)
            throws InterruptedException {
        router.route(participant.session, new ConsoleRequest(line));
        return participant.await(ConsoleResult.class, value -> true);
    }

    private static PlayerSnapshot player(WorldSnapshot snapshot, Participant participant) {
        return snapshot.players().stream().filter(player -> player.playerId().equals(participant.session.playerId))
                .findFirst().orElseThrow();
    }

    @Test
    void mediatorControlsMembershipPermissionsCapacityAndClosure() {
        try (var mediator = new ServerLobbyMediator()) {
            Participant host = new Participant();
            mediator.create(host.session, new CreateLobby("Host"));
            String code = host.last(LobbyState.class).code();
            mediator.create(host.session, new CreateLobby("Again"));
            assertEquals("ALREADY_CONNECTED", host.last(ErrorMessage.class).code());
            Participant guest = new Participant();
            mediator.join(guest.session, new JoinLobby(code, "Guest"));
            mediator.start(guest.session);
            assertEquals("HOST_REQUIRED", guest.last(ErrorMessage.class).code());
            mediator.input(guest.session, new InputState(0, true, false, false, false, false));
            assertEquals("GAME_NOT_STARTED", guest.last(ErrorMessage.class).code());
            assertEquals(2, host.last(LobbyState.class).members().size());
            for (int index = 0; index < 2; index++) {
                mediator.join(new Participant().session, new JoinLobby(code, "Other " + index));
            }
            Participant extra = new Participant();
            mediator.join(extra.session, new JoinLobby(code, "Extra"));
            assertEquals("LOBBY_FULL", extra.last(ErrorMessage.class).code());
            assertNull(extra.session.playerId);
            var oldId = guest.session.playerId;
            mediator.disconnected(guest.session);
            mediator.join(extra.session, new JoinLobby(code, "Extra"));
            assertEquals(1, extra.last(Welcome.class).slot());
            assertNotEquals(oldId, extra.session.playerId);
            mediator.disconnected(host.session);
            assertNotNull(extra.last(LobbyClosed.class));
            assertNull(extra.session.lobbyCode);
            Participant late = new Participant();
            mediator.join(late.session, new JoinLobby(code, "Late"));
            assertEquals("LOBBY_NOT_FOUND", late.last(ErrorMessage.class).code());
            mediator.create(extra.session, new CreateLobby("New host"));
            assertEquals(extra.session.playerId, extra.last(LobbyState.class).hostId());
        }
    }

    @Test
    void browserPaginatesOpenRoomsAndOmitsFullAndRunningRooms() {
        try (var mediator = new ServerLobbyMediator()) {
            List<String> expected = new ArrayList<>();
            for (int index = 0; index < LobbyList.PAGE_SIZE + 3; index++) {
                var host = new Participant();
                mediator.create(host.session, new CreateLobby("Open " + index));
                expected.add(host.session.lobbyCode);
            }
            expected.sort(String::compareTo);
            var running = new Participant();
            mediator.create(running.session, new CreateLobby("Running host", ArenaId.TRAINING));
            mediator.select(running.session, new SelectCharacter("GOGIS", StatAllocation.DEFAULT));
            mediator.start(running.session);
            var full = new Participant();
            mediator.create(full.session, new CreateLobby("Full host"));
            for (int index = 0; index < 3; index++) {
                mediator.join(new Participant().session, new JoinLobby(full.session.lobbyCode, "Guest"));
            }
            var browser = new Participant();
            mediator.list(browser.session, new ListLobbies(null));
            LobbyList first = browser.last(LobbyList.class);
            assertTrue(first.hasMore());
            assertEquals(expected.subList(0, LobbyList.PAGE_SIZE),
                    first.rooms().stream().map(LobbySummary::code).toList());
            assertTrue(first.rooms().stream().allMatch(room -> room.playerCount() == 1));
            mediator.list(browser.session, new ListLobbies(first.rooms().getLast().code()));
            LobbyList second = browser.last(LobbyList.class);
            assertFalse(second.hasMore());
            assertEquals(expected.subList(LobbyList.PAGE_SIZE, expected.size()),
                    second.rooms().stream().map(LobbySummary::code).toList());
            mediator.join(browser.session, new JoinLobby(full.session.lobbyCode, "Too late"));
            assertEquals("LOBBY_FULL", browser.last(ErrorMessage.class).code());
            mediator.join(browser.session, new JoinLobby(running.session.lobbyCode, "Too late"));
            assertEquals("LOBBY_STARTED", browser.last(ErrorMessage.class).code());
        }
    }

    @Test
    void browserMatchesArenaAndExactFreeSlotsSeparatelyAndTogether() {
        try (var mediator = new ServerLobbyMediator()) {
            var combat = createRoom(mediator, ArenaId.COMBAT, 2);
            var training = createRoom(mediator, ArenaId.TRAINING, 2);
            var soloTraining = createRoom(mediator, ArenaId.TRAINING, 1);
            createRoom(mediator, ArenaId.TRAINING, 4);
            var running = createRoom(mediator, ArenaId.TRAINING, 1);
            var guest = new Participant();
            // Start a room with two players so it would match both filters if still waiting.
            mediator.join(guest.session, new JoinLobby(running.session.lobbyCode, "Guest"));
            for (Participant member : List.of(running, guest)) {
                mediator.select(member.session, new SelectCharacter("GOGIS", StatAllocation.DEFAULT));
            }
            mediator.start(running.session);

            var browser = new Participant();
            assertEquals(sortedCodes(combat, training, soloTraining),
                    codes(list(mediator, browser, new ListLobbies(null))));
            assertEquals(sortedCodes(training, soloTraining),
                    codes(list(mediator, browser, new ListLobbies(null, ArenaId.TRAINING, null))));
            assertEquals(sortedCodes(combat, training),
                    codes(list(mediator, browser, new ListLobbies(null, null, 2))));
            assertEquals(sortedCodes(training),
                    codes(list(mediator, browser, new ListLobbies(null, ArenaId.TRAINING, 2))));
            assertEquals(new LobbyList(List.of(), false),
                    list(mediator, browser, new ListLobbies(null, ArenaId.TRAINING, 1)));
        }
    }

    @Test
    void filteredPagesSkipInterleavedRoomsAndLookAheadOnlyForMatches() {
        try (var mediator = new ServerLobbyMediator()) {
            List<Participant> sorted = new ArrayList<>();
            for (int index = 0; index < 2 * (LobbyList.PAGE_SIZE + 1); index++) {
                sorted.add(createRoom(mediator, ArenaId.TRAINING, 1));
            }
            sorted.sort(Comparator.comparing(host -> host.session.lobbyCode));
            List<String> matching = new ArrayList<>();
            for (int index = 0; index < sorted.size(); index += 2) {
                String code = sorted.get(index).session.lobbyCode;
                mediator.join(new Participant().session, new JoinLobby(code, "Guest"));
                matching.add(code);
            }
            var browser = new Participant();
            var request = new ListLobbies(null, ArenaId.TRAINING, 2);
            LobbyList first = list(mediator, browser, request);
            assertTrue(first.hasMore());
            // Each iteration calls hasNext() before next(), which calls hasNext() again.
            assertEquals(matching.subList(0, LobbyList.PAGE_SIZE), codes(first));

            String cursor = first.rooms().getLast().code();
            LobbyList second = list(mediator, browser, new ListLobbies(cursor, ArenaId.TRAINING, 2));
            assertEquals(List.of(matching.getLast()), codes(second));
            assertFalse(second.hasMore());

            mediator.leave(sorted.get(sorted.size() - 2).session);
            LobbyList exactPage = list(mediator, browser, request);
            assertEquals(first.rooms(), exactPage.rooms());
            assertFalse(exactPage.hasMore());
        }
    }

    private static Participant createRoom(ServerLobbyMediator mediator, ArenaId arena, int players) {
        var host = new Participant();
        mediator.create(host.session, new CreateLobby("Host", arena));
        for (int index = 1; index < players; index++) {
            mediator.join(new Participant().session, new JoinLobby(host.session.lobbyCode, "Guest " + index));
        }
        return host;
    }

    private static LobbyList list(ServerLobbyMediator mediator, Participant browser, ListLobbies request) {
        int before = browser.messages.size();
        mediator.list(browser.session, request);
        assertEquals(before + 1, browser.messages.size());
        return assertInstanceOf(LobbyList.class, browser.messages.getLast());
    }

    private static List<String> codes(LobbyList page) {
        return page.rooms().stream().map(LobbySummary::code).toList();
    }

    private static List<String> sortedCodes(Participant... hosts) {
        return Arrays.stream(hosts).map(host -> host.session.lobbyCode).sorted().toList();
    }

    @Test
    void simultaneousJoinsNeverOverfillAndStartJoinRaceIsAtomic() throws Exception {
        try (var mediator = new ServerLobbyMediator();
                var workers = Executors.newFixedThreadPool(8)) {
            Participant host = new Participant();
            mediator.create(host.session, new CreateLobby("Host"));
            String code = host.session.lobbyCode;
            List<Participant> guests = java.util.stream.IntStream.range(0, 8)
                    .mapToObj(index -> new Participant()).toList();
            CountDownLatch gate = new CountDownLatch(1);
            var tasks = guests.stream().map(guest -> workers.submit(() -> {
                gate.await();
                mediator.join(guest.session, new JoinLobby(code, "Guest"));
                return null;
            })).toList();
            gate.countDown();
            for (var task : tasks) {
                task.get(5, TimeUnit.SECONDS);
            }
            assertEquals(3, guests.stream().filter(guest -> guest.session.playerId != null).count());
            assertEquals(4, host.last(LobbyState.class).members().size());
            assertEquals(4, host.last(LobbyState.class).members().stream().map(LobbyMember::slot).distinct().count());
            mediator.disconnected(host.session);

            for (int iteration = 0; iteration < 10; iteration++) {
                Participant racingHost = new Participant();
                Participant racingGuest = new Participant();
                mediator.create(racingHost.session, new CreateLobby("Host", ArenaId.TRAINING));
                mediator.select(racingHost.session, new SelectCharacter("GOGIS", StatAllocation.DEFAULT));
                String racingCode = racingHost.session.lobbyCode;
                CountDownLatch race = new CountDownLatch(1);
                var start = workers.submit(() -> { race.await(); mediator.start(racingHost.session); return null; });
                var join = workers.submit(() -> {
                    race.await(); mediator.join(racingGuest.session, new JoinLobby(racingCode, "Guest")); return null;
                });
                race.countDown();
                start.get(5, TimeUnit.SECONDS);
                join.get(5, TimeUnit.SECONDS);
                LobbyState state = racingHost.last(LobbyState.class);
                if (racingGuest.session.playerId == null) {
                    assertEquals(LobbyState.Phase.RUNNING, state.phase());
                    assertEquals(1, state.members().size());
                    assertEquals("LOBBY_STARTED", racingGuest.last(ErrorMessage.class).code());
                } else {
                    assertEquals(LobbyState.Phase.WAITING, state.phase());
                    assertEquals(2, state.members().size());
                    assertEquals("CHARACTERS_PENDING", racingHost.last(ErrorMessage.class).code());
                }
                mediator.disconnected(racingHost.session);
            }
        }
    }
}
