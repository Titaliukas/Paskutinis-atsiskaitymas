package lt.ktu.paskutinisatsiskaitymas.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/** Closed wire-message vocabulary. Explicit names prevent deserialization of arbitrary Java types. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = CreateLobby.class, name = "CREATE_LOBBY"),
    @JsonSubTypes.Type(value = JoinLobby.class, name = "JOIN_LOBBY"),
    @JsonSubTypes.Type(value = ListLobbies.class, name = "LIST_LOBBIES"),
    @JsonSubTypes.Type(value = LobbyList.class, name = "LOBBY_LIST"),
    @JsonSubTypes.Type(value = SelectCharacter.class, name = "SELECT_CHARACTER"),
    @JsonSubTypes.Type(value = LeaveLobby.class, name = "LEAVE_LOBBY"),
    @JsonSubTypes.Type(value = StartGame.class, name = "START_GAME"),
    @JsonSubTypes.Type(value = SetRematchReady.class, name = "SET_REMATCH_READY"),
    @JsonSubTypes.Type(value = PlayAgain.class, name = "PLAY_AGAIN"),
    @JsonSubTypes.Type(value = LobbyState.class, name = "LOBBY_STATE"),
    @JsonSubTypes.Type(value = LobbyClosed.class, name = "LOBBY_CLOSED"),
    @JsonSubTypes.Type(value = Welcome.class, name = "WELCOME"),
    @JsonSubTypes.Type(value = Ping.class, name = "PING"),
    @JsonSubTypes.Type(value = Pong.class, name = "PONG"),
    @JsonSubTypes.Type(value = InputState.class, name = "INPUT"),
    @JsonSubTypes.Type(value = ConsoleRequest.class, name = "CONSOLE_REQUEST"),
    @JsonSubTypes.Type(value = ConsoleResult.class, name = "CONSOLE_RESULT"),
    @JsonSubTypes.Type(value = WorldSnapshot.class, name = "WORLD_SNAPSHOT"),
    @JsonSubTypes.Type(value = ErrorMessage.class, name = "ERROR"),
    @JsonSubTypes.Type(value = GameEventMessage.class, name = "GAME_EVENT")
})
public sealed interface Message permits CreateLobby, JoinLobby, ListLobbies, LobbyList, SelectCharacter, LeaveLobby,
        StartGame, LobbyState, LobbyClosed, Welcome, Ping, Pong, InputState, ConsoleRequest, ConsoleResult,
        WorldSnapshot, ErrorMessage, GameEventMessage, SetRematchReady, PlayAgain {
}
