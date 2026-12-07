package lt.ktu.paskutinisatsiskaitymas.server;

import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleRequest;
import lt.ktu.paskutinisatsiskaitymas.protocol.CreateLobby;
import lt.ktu.paskutinisatsiskaitymas.protocol.JoinLobby;
import lt.ktu.paskutinisatsiskaitymas.protocol.InputState;
import lt.ktu.paskutinisatsiskaitymas.protocol.ListLobbies;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.SetRematchReady;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayAgain;

/** Coordinates participants without allowing them to communicate with one another directly. */
interface LobbyMediator extends AutoCloseable {
    void create(ConnectionSession participant, CreateLobby request);
    void join(ConnectionSession participant, JoinLobby request);
    void list(ConnectionSession participant, ListLobbies request);
    void select(ConnectionSession participant, SelectCharacter request);
    void leave(ConnectionSession participant);
    void start(ConnectionSession participant);
    void ready(ConnectionSession participant, SetRematchReady request);
    void playAgain(ConnectionSession participant, PlayAgain request);
    void input(ConnectionSession participant, InputState input);
    void console(ConnectionSession participant, ConsoleRequest request);
    void disconnected(ConnectionSession participant);
    @Override void close();
}
