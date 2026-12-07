package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class JsonMessageCodecTest {
    private final JsonMessageCodec codec = new JsonMessageCodec();
    private static final UUID CONNECTION_ID = UUID.fromString("4d696088-fdd8-4264-9cbe-ffce4ab038cb");
    private static final UUID PLAYER_ID = UUID.fromString("66a72e7e-176f-45d7-ae57-3fc543580d66");

    static Stream<Message> messages() {
        return Stream.of(new CreateLobby("Žaidėjas \"A\""),
                new Welcome(CONNECTION_ID, PLAYER_ID, 0, "Player"),
                new Ping("request-1"), new Pong("request-1"),
                new InputState(7, true, false, true, true, true),
                new WorldSnapshot(42,
                        new ArenaSnapshot("combat", 960, 540, List.of(new PlatformSnapshot(0, 480, 960, 60))),
                        List.of(new PlayerSnapshot(PLAYER_ID, 0, "Player", 180, 416, 42, 64, true, false, 0, 80, 100, 20, "WARRIOR", false)),
                        List.of(new ItemSnapshot(PLAYER_ID, "SPEED_BOOST", 300, 400)),
                        List.of(new NPCSnapshot(1, 350.25, 416, 42, 64, "FLEE", true, 7, false)),
                        List.of(new AttackSnapshot(CONNECTION_ID, PLAYER_ID, "RANGED", 1, 300, 440, 16, 16)),
                        List.of(new ProjectileSnapshot(PLAYER_ID, 1, "BOOK", 500, 440, 8, -360, 0, false))),
                new ErrorMessage("INVALID_MESSAGE", "Invalid message"));
    }

    @ParameterizedTest
    @MethodSource("messages")
    void roundTripsEveryMessage(Message message) throws Exception {
        assertEquals(message, codec.decode(codec.encode(message)));
    }

    @Test
    void usesStableWireNamesWithoutJavaClassNames() throws Exception {
        assertEquals("{\"type\":\"CREATE_LOBBY\",\"nickname\":\"Player\",\"arenaType\":null}",
                codec.encode(new CreateLobby("Player")));
        assertEquals(new Ping("a"), codec.decode("{\"type\":\"PING\",\"requestId\":\"a\"}"));
        assertTrue(codec.encode(new InputState(0, false, true, false, false, false)).contains("\"type\":\"INPUT\""));
        assertFalse(codec.encode(messages().toList().get(5)).contains("lt.ktu"));
    }

    @Test
    void roundTripsSelectionAndLeavesGameplayBoundsToDomain() throws Exception {
        var custom = new SelectCharacter("GOGIS", new StatAllocation(75, 125, 100));
        assertEquals(custom, codec.decode(codec.encode(custom)));
        var outOfBudget = new SelectCharacter("GOGIS", new StatAllocation(150, 150, 150));
        assertEquals(outOfBudget, codec.decode(codec.encode(outOfBudget)));
    }

    @Test
    void roundTripsMatchPhaseSpawnsSimultaneousEliminationsAndBothKindsOfResult() throws Exception {
        var first = new MatchSnapshot.Participant(PLAYER_ID, "Žaidėjas ąčęė");
        var second = new MatchSnapshot.Participant(CONNECTION_ID, "Ūla");
        var winner = new MatchSnapshot.Participant(UUID.randomUUID(), "Viltė");
        var eliminated = List.of(first, second);
        var warning = new MatchSnapshot(MatchSnapshot.Phase.WAVE_WARNING, 1.75, 2,
                List.of(new MatchSnapshot.SpawnPoint(360, 151), new MatchSnapshot.SpawnPoint(580, 357)),
                eliminated, null);
        var draw = new MatchSnapshot(MatchSnapshot.Phase.FINISHED, 2, 2, List.of(), eliminated,
                new MatchSnapshot.Outcome(null));
        var victory = new MatchSnapshot(MatchSnapshot.Phase.FINISHED, 2, 2, List.of(), eliminated,
                new MatchSnapshot.Outcome(winner));
        var drawStats = new MatchSnapshot(MatchSnapshot.Phase.POST_MATCH_STATS, 0, 2, List.of(), eliminated,
                draw.outcome(), 1);
        var victoryStats = new MatchSnapshot(MatchSnapshot.Phase.POST_MATCH_STATS, 0, 2, List.of(), eliminated,
                victory.outcome(), 1);
        for (var match : List.of(warning, draw, victory, drawStats, victoryStats)) {
            var snapshot = combatSnapshot(match);
            assertEquals(snapshot, codec.decode(codec.encode(snapshot)));
        }
        assertTrue(codec.encode(combatSnapshot(warning)).contains("\"outcome\":null"));
        assertTrue(codec.encode(combatSnapshot(draw)).contains("\"outcome\":{\"winner\":null}"));
    }

    @Test
    void strictMatchSnapshotFieldsRejectMissingOrInconsistentPresentation() throws Exception {
        var eliminated = new MatchSnapshot.Participant(PLAYER_ID, "Žaidėjas");
        var match = new MatchSnapshot(MatchSnapshot.Phase.WAVE_WARNING, 1.75, 2,
                List.of(new MatchSnapshot.SpawnPoint(360, 151)), List.of(eliminated), null);
        String json = codec.encode(combatSnapshot(match));
        for (String invalid : List.of(json.replace("\"outcome\":null", "\"unknown\":null"),
                json.replace(",\"outcome\":null", ""),
                json.replace("\"WAVE_WARNING\"", "\"COOLING\""),
                json.replace("\"WAVE_WARNING\"", "4"),
                json.replace("\"WAVE_WARNING\"", "\"FINISHED\""),
                json.replace("\"WAVE_WARNING\"", "\"POST_MATCH_STATS\""),
                json.replace("\"round\":0", "\"round\":-1"),
                json.replace(",\"round\":0", ""),
                json.replace("\"remainingSeconds\":1.75", "\"remainingSeconds\":-1"),
                json.replace("\"waveNumber\":2", "\"waveNumber\":2.5"),
                json.replace("\"x\":360.0", "\"x\":960.0"),
                json.replace("\"eliminations\":[", "\"eliminations\":null,\"eliminations\":["))) {
            assertThrows(ProtocolException.class, () -> codec.decode(invalid), invalid);
        }
        assertThrows(IllegalArgumentException.class, () -> new MatchSnapshot(MatchSnapshot.Phase.COOLDOWN,
                1, 2, List.of(), List.of(eliminated, eliminated), null));
    }

    private static WorldSnapshot combatSnapshot(MatchSnapshot match) {
        return new WorldSnapshot(601, new ArenaSnapshot("combat", 960, 540, List.of()),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), match);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "{}", "{\"healthPercent\":100,\"speedPercent\":100}",
        "{\"healthPercent\":100.5,\"speedPercent\":100,\"jumpHeightPercent\":100}",
        "{\"healthPercent\":100.0,\"speedPercent\":100,\"jumpHeightPercent\":100}",
        "{\"healthPercent\":\"100\",\"speedPercent\":100,\"jumpHeightPercent\":100}",
        "{\"healthPercent\":null,\"speedPercent\":100,\"jumpHeightPercent\":100}",
        "{\"healthPercent\":true,\"speedPercent\":100,\"jumpHeightPercent\":100}",
        "{\"healthPercent\":2147483648,\"speedPercent\":100,\"jumpHeightPercent\":100}",
        "{\"healthPercent\":100,\"speedPercent\":100,\"jumpHeightPercent\":100,\"extra\":1}",
        "{\"healthPercent\":100,\"speedPercent\":100,\"other\":100}",
        "{\"healthPercent\":100,\"healthPercent\":75,\"speedPercent\":100,\"jumpHeightPercent\":100}"})
    void rejectsIncompleteOrNonIntegerStatFields(String stats) {
        assertThrows(ProtocolException.class, () -> codec.decode(
                "{\"type\":\"SELECT_CHARACTER\",\"character\":\"GOGIS\",\"stats\":" + stats + "}"));
    }

    @Test
    void attackSnapshotRequiresAttackingPlayer() {
        assertThrows(NullPointerException.class,
                () -> new AttackSnapshot(CONNECTION_ID, null, "MELEE", -1, 300, 440, 16, 16));
    }

    @Test
    void attackSnapshotRejectsDirectionOtherThanLeftOrRight() {
        for (int direction : new int[] {0, 2, -2}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new AttackSnapshot(CONNECTION_ID, PLAYER_ID, "MELEE", direction, 300, 440, 16, 16));
        }
    }

    @Test
    void decodesAttackKeysFromInputMessage() throws Exception {
        Message message = codec.decode("{\"type\":\"INPUT\",\"sequence\":3,\"left\":false,"
                + "\"right\":true,\"jump\":false,\"ranged\":true,\"melee\":false,\"examinator\":false,\"prone\":false,\"round\":0}");
        assertEquals(new InputState(3, false, true, false, true, false), message);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "null", "[]", "{}", "not json",
        "{\"type\":\"MOVE\"}",
        "{\"type\":\"java.lang.Runtime\"}",
        "{\"type\":\"CREATE_LOBBY\"}",
        "{\"type\":\"CREATE_LOBBY\",\"nickname\":\" \"}",
        "{\"type\":\"CREATE_LOBBY\",\"nickname\":null}",
        "{\"type\":\"CREATE_LOBBY\",\"nickname\":\"A\",\"extra\":true}",
        "{\"type\":\"CREATE_LOBBY\",\"nickname\":\"A\",\"nickname\":\"B\"}",
        "{\"type\":\"CREATE_LOBBY\",\"nickname\":\"A\"} {}",
        "{\"type\":\"INPUT\",\"sequence\":-1,\"left\":false,\"right\":false,\"jump\":false}",
        "{\"type\":\"INPUT\",\"sequence\":0,\"left\":false,\"right\":false,\"jump\":false,\"x\":100}",
        "{\"type\":\"WELCOME\",\"connectionId\":\"bad-id\",\"playerId\":\"66a72e7e-176f-45d7-ae57-3fc543580d66\",\"slot\":0,\"nickname\":\"A\"}"})
    void rejectsMalformedOrUnsupportedMessages(String json) {
        assertThrows(ProtocolException.class, () -> codec.decode(json));
    }

    @Test
    void roundTripsFourPlayersAndNewSlotsWithoutChangingWireFields() throws Exception {
        var players = IntStream.range(0, 4)
                .mapToObj(slot -> new PlayerSnapshot(UUID.randomUUID(), slot, "Player " + slot,
                        60 + slot * 200, 416, 42, 64, true, false, 0, 100, 100, 120 + slot * 0.5, "WARRIOR", false)).toList();
        WorldSnapshot snapshot = new WorldSnapshot(1, new ArenaSnapshot("combat", 960, 540, List.of()),
                players, List.of(), List.of(), List.of(), List.of());
        assertEquals(snapshot, codec.decode(codec.encode(snapshot)));
        for (int slot : new int[]{2, 3}) {
            Welcome welcome = new Welcome(CONNECTION_ID, PLAYER_ID, slot, "Player");
            assertEquals(welcome, codec.decode(codec.encode(welcome)));
        }
        for (int slot : new int[]{-1, 4}) {
            assertThrows(IllegalArgumentException.class, () -> new Welcome(CONNECTION_ID, PLAYER_ID, slot, "Player"));
            assertThrows(IllegalArgumentException.class, () -> new PlayerSnapshot(PLAYER_ID, slot, "Player",
                    0, 0, 42, 64, true, false, 0, 100, 100, 0, "WARRIOR", false));
            String invalid = codec.encode(new Welcome(CONNECTION_ID, PLAYER_ID, 0, "Player"))
                    .replace("\"slot\":0", "\"slot\":" + slot);
            assertThrows(ProtocolException.class, () -> codec.decode(invalid));
        }
        var tooMany = new ArrayList<>(players);
        tooMany.add(players.getFirst());
        assertThrows(IllegalArgumentException.class, () -> new WorldSnapshot(1,
                new ArenaSnapshot("combat", 960, 540, List.of()), tooMany, List.of(), List.of(), List.of(), List.of()));
    }

    @Test
    void rejectsInvalidPlayerHealth() {
        assertThrows(IllegalArgumentException.class, () -> new PlayerSnapshot(
                PLAYER_ID, 0, "Player", 0, 0, 42, 64, true, false, 0, 101, 100, 0, "WARRIOR", false));
        assertThrows(IllegalArgumentException.class, () -> new PlayerSnapshot(
                PLAYER_ID, 0, "Player", 0, 0, 42, 64, true, false, 0, -1, 100, 0, "WARRIOR", false));
        assertThrows(IllegalArgumentException.class, () -> new PlayerSnapshot(
                PLAYER_ID, 0, "Player", 0, 0, 42, 64, true, false, 0, 0, 0, 0, "WARRIOR", false));
    }

    @Test
    void rejectsOversizedMessagesAndFields() {
        assertThrows(ProtocolException.class, () -> codec.decode(" ".repeat(JsonMessageCodec.MAX_MESSAGE_CHARACTERS + 1)));
        assertThrows(IllegalArgumentException.class, () -> new CreateLobby("x".repeat(33)));
        assertThrows(IllegalArgumentException.class, () -> new Welcome(CONNECTION_ID, PLAYER_ID, 4, "Player"));
        assertThrows(IllegalArgumentException.class, () -> new PlayerSnapshot(
                PLAYER_ID, 0, "Player", 0, 0, -1, 64, false, false, 0, 100, 100, 0, "WARRIOR", false));
        assertThrows(ProtocolException.class, () -> codec.encode(null));
    }
}
