package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LobbyProtocolTest {
    private final JsonMessageCodec codec = new JsonMessageCodec();

    @Test
    void rematchMessagesAndConfirmedReadinessRoundTrip() throws Exception {
        var ready = new SetRematchReady(2, true);
        var play = new PlayAgain(2);
        assertEquals("{\"type\":\"SET_REMATCH_READY\",\"round\":2,\"ready\":true}", codec.encode(ready));
        assertEquals("{\"type\":\"PLAY_AGAIN\",\"round\":2}", codec.encode(play));
        for (Message message : List.of(ready, new SetRematchReady(2, false), play)) {
            assertEquals(message, codec.decode(codec.encode(message)));
        }
        var host = new LobbyMember(UUID.randomUUID(), 0, "Host", "GOGIS");
        var guest = new LobbyMember(UUID.randomUUID(), 1, "Guest", "VACIJUS");
        var roster = List.of(host, guest);
        var state = new LobbyState("ABC123", host.playerId(), LobbyState.Phase.RUNNING, roster, ArenaId.COMBAT,
                List.of(guest.playerId()));
        String json = codec.encode(state);
        assertEquals(state, codec.decode(json));
        for (String invalid : List.of(
                "{\"type\":\"PLAY_AGAIN\",\"round\":-1}",
                "{\"type\":\"PLAY_AGAIN\"}",
                "{\"type\":\"SET_REMATCH_READY\",\"round\":2}",
                "{\"type\":\"SET_REMATCH_READY\",\"round\":2,\"ready\":\"true\"}",
                json.replace("\"arenaType\":\"combat\"", "\"arenaType\":\"training\""),
                json.replace("\"RUNNING\"", "\"WAITING\""),
                json.replace("\"readyGuests\":[\"" + guest.playerId(), "\"readyGuests\":[\"" + host.playerId()))) {
            assertThrows(ProtocolException.class, () -> codec.decode(invalid), invalid);
        }
    }

    @Test
    void roundTripsEveryLobbyMessageWithExplicitNames() throws Exception {
        UUID host = UUID.randomUUID();
        List<Message> messages = List.of(new CreateLobby("Host"),
                new CreateLobby("Host", ArenaId.COMBAT), new CreateLobby("Host", ArenaId.TRAINING),
                new SelectCharacter("GOGIS", new StatAllocation(75, 125, 100)),
                new LeaveLobby(), new ListLobbies(null), new ListLobbies("abc123"),
                new ListLobbies(null, ArenaId.COMBAT, null), new ListLobbies(null, null, 1),
                new ListLobbies(" abc123 ", ArenaId.TRAINING, 2), new ListLobbies(null, null, 3),
                new LobbyList(List.of(), false),
                new LobbyList(List.of(new LobbySummary("ABC123", "Host", 1, ArenaId.TRAINING)), false),
                new JoinLobby("abc123", "Guest"), new StartGame(),
                new LobbyState("ABC123", host, LobbyState.Phase.WAITING,
                        List.of(new LobbyMember(host, 0, "Host", null))),
                new LobbyState("ABC123", host, LobbyState.Phase.RUNNING,
                        List.of(new LobbyMember(host, 0, "Host", "GOGIS")), ArenaId.TRAINING),
                new LobbyClosed("The host left."));
        for (Message message : messages) {
            String json = codec.encode(message);
            assertFalse(json.contains("lt.ktu"));
            assertEquals(message, codec.decode(json));
        }
        assertEquals("ABC123", new JoinLobby("  abc123  ", "Guest").code());
        assertEquals(new JoinLobby("ABC123", "Guest"), codec.decode(
                "{\"type\":\"JOIN_LOBBY\",\"code\":\"abc123\",\"nickname\":\"Guest\"}"));
    }

    @Test
    void decodesOldRoomSearchesAndAllowsEachFilterToBeOmitted() throws Exception {
        assertEquals("{\"type\":\"LIST_LOBBIES\",\"afterCode\":null}", codec.encode(new ListLobbies(null)));
        assertEquals(new ListLobbies(null), codec.decode("{\"type\":\"LIST_LOBBIES\",\"afterCode\":null}"));
        assertEquals(new ListLobbies("ABC123"), codec.decode("{\"type\":\"LIST_LOBBIES\",\"afterCode\":\" abc123 \"}"));
        assertEquals(new ListLobbies(null, ArenaId.COMBAT, null), codec.decode(
                "{\"type\":\"LIST_LOBBIES\",\"afterCode\":null,\"arenaType\":\"combat\"}"));
        assertEquals(new ListLobbies(null, null, 3), codec.decode(
                "{\"type\":\"LIST_LOBBIES\",\"afterCode\":null,\"freeSlots\":3}"));
        assertEquals(new ListLobbies(null), codec.decode(
                "{\"type\":\"LIST_LOBBIES\",\"afterCode\":null,\"arenaType\":null,\"freeSlots\":null}"));
    }

    @Test
    void rejectsInvalidRoomSearchFiltersAndMalformedFields() {
        String firstPage = "{\"type\":\"LIST_LOBBIES\",\"afterCode\":null,";
        for (String value : List.of("0", "4", "-1", "2.0", "\"2\"", "true", "{}", "[]")) {
            String json = firstPage + "\"freeSlots\":" + value + "}";
            assertThrows(ProtocolException.class, () -> codec.decode(json), json);
        }
        for (String value : List.of("\"TRAINING\"", "\"unknown\"", "1", "true", "{}", "[]")) {
            String json = firstPage + "\"arenaType\":" + value + "}";
            assertThrows(ProtocolException.class, () -> codec.decode(json), json);
        }
        assertThrows(ProtocolException.class, () -> codec.decode("{\"type\":\"LIST_LOBBIES\",\"freeSlots\":1}"));
        assertThrows(ProtocolException.class, () -> codec.decode(firstPage + "\"other\":1}"));
        assertThrows(ProtocolException.class, () -> codec.decode(firstPage + "\"freeSlots\":1,\"freeSlots\":2}"));
        assertThrows(ProtocolException.class, () -> codec.decode(firstPage + "\"freeSlots\":1} null"));
        assertThrows(IllegalArgumentException.class, () -> new ListLobbies(null, null, 4));
    }

    @Test
    void validatesArenaIdsAndKeepsTheWireNamesLowercase() throws Exception {
        var training = new CreateLobby("Host", ArenaId.TRAINING);
        assertEquals("{\"type\":\"CREATE_LOBBY\",\"nickname\":\"Host\",\"arenaType\":\"training\"}",
                codec.encode(training));
        assertEquals(new CreateLobby("Host"),
                codec.decode("{\"type\":\"CREATE_LOBBY\",\"nickname\":\"Host\"}"));
        assertThrows(ProtocolException.class, () ->
                codec.decode("{\"type\":\"CREATE_LOBBY\",\"arenaType\":\"training\"}"));
        for (String invalid : List.of("\"TRAINING\"", "\"unknown\"", "\"\"", "1", "true", "{}", "[]")) {
            assertThrows(ProtocolException.class, () ->
                    codec.decode("{\"type\":\"CREATE_LOBBY\",\"nickname\":\"Host\",\"arenaType\":" + invalid + "}"));
        }
        String listing = codec.encode(new LobbyList(List.of(new LobbySummary("ABC123", "Host", 1)), false));
        assertThrows(ProtocolException.class, () -> codec.decode(listing.replace("\"combat\"", "null")));
        var hostId = UUID.randomUUID();
        String waiting = codec.encode(new LobbyState("ABC123", hostId, LobbyState.Phase.WAITING,
                List.of(new LobbyMember(hostId, 0, "Host", null))));
        assertThrows(ProtocolException.class, () -> codec.decode(waiting.replace("\"combat\"", "\"unknown\"")));
    }

    @Test
    void rejectsOldHandshakeAndMalformedLobbyRequests() {
        for (String json : List.of(
                "{\"type\":\"CREATE_LOBBY\",\"nickname\":\"Host\",\"character\":\"GOGIS\"}",
                "{\"type\":\"SELECT_CHARACTER\",\"character\":\"GOGIS\"}",
                "{\"type\":\"SELECT_CHARACTER\",\"character\":\"UNKNOWN\",\"stats\":null}",
                "{\"type\":\"LIST_LOBBIES\",\"afterCode\":\"bad\"}",
                "{\"type\":\"LOBBY_LIST\",\"rooms\":[],\"hasMore\":true}",
                "{\"type\":\"LEAVE_LOBBY\",\"code\":\"ABC123\"}",
                "{\"type\":\"HELLO\",\"nickname\":\"Old\"}",
                "{\"type\":\"JOIN_LOBBY\",\"nickname\":\"Guest\"}",
                "{\"type\":\"JOIN_LOBBY\",\"code\":123456,\"nickname\":\"Guest\"}",
                "{\"type\":\"JOIN_LOBBY\",\"code\":\"ABC123\",\"nickname\":false}",
                "{\"type\":\"JOIN_LOBBY\",\"code\":\"ABC123\",\"nickname\":\"Guest\",\"extra\":1}",
                "{\"type\":\"START_GAME\",\"hostId\":\"spoofed\"}",
                "{\"type\":\"LOBBY_CLOSED\",\"reason\":\"\"}")) {
            assertThrows(ProtocolException.class, () -> codec.decode(json), json);
        }
        for (String code : List.of("", "ABC", "ABC1234", "AB!123")) {
            assertThrows(IllegalArgumentException.class, () -> new JoinLobby(code, "Guest"));
        }
    }

    @Test
    void rejectsInvalidRostersAndDefensivelyCopiesMembers() {
        UUID host = UUID.randomUUID();
        LobbyMember member = new LobbyMember(host, 0, "Host", "GOGIS");
        assertThrows(IllegalArgumentException.class,
                () -> new LobbyState("ABC123", host, LobbyState.Phase.WAITING, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new LobbyState("ABC123", UUID.randomUUID(), LobbyState.Phase.WAITING, List.of(member)));
        assertThrows(IllegalArgumentException.class,
                () -> new LobbyState("ABC123", host, LobbyState.Phase.WAITING, List.of(member, member)));
        assertThrows(IllegalArgumentException.class, () -> new LobbyMember(host, 4, "Host", "GOGIS"));
        var source = new java.util.ArrayList<>(List.of(member));
        LobbyState state = new LobbyState("ABC123", host, LobbyState.Phase.WAITING, source);
        source.clear();
        assertEquals(1, state.members().size());
    }
}
