package lt.ktu.paskutinisatsiskaitymas.client;

import java.net.URI;
import java.util.Objects;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleResult;
import lt.ktu.paskutinisatsiskaitymas.protocol.GameEventMessage;
import lt.ktu.paskutinisatsiskaitymas.protocol.ListLobbies;
import lt.ktu.paskutinisatsiskaitymas.protocol.StatAllocation;
import lt.ktu.paskutinisatsiskaitymas.protocol.Welcome;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyClosed;
import lt.ktu.paskutinisatsiskaitymas.protocol.ErrorMessage;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;

/**
 * Owns one client's selection, undo history and asynchronous connection.
 * Call operations on the EDT (also in a windowless client); observers run there too.
 * Network callbacks only enqueue work and never wait for the EDT.
 */
public final class GameClientFacade implements AutoCloseable {
    private final CharacterSelection selection = new CharacterSelection();
    private final SelectionHistory history = new SelectionHistory();
    private final ClientConnection connection = new ClientConnection(new ClientEvents() {
        @Override
        public void onConnectionStatus(ConnectionStatus status) {
            if (status.state() == ConnectionStatus.State.LOBBY) {
                dispatch(history::clear);
            }
        }
    });
    // Mutated on the EDT under the connection monitor, captured under that same monitor by callbacks.
    private long generation;

    public void selectCharacter(String character) {
        requireEdt();
        if (!selection.selectedCharacter().equals(character)) {
            SelectionMemento before = selection.save();
            selection.select(character);
            history.push(before);
        }
    }

    public void changeStat(SelectableStat stat, int value) {
        requireEdt();
        if (Objects.requireNonNull(stat, "stat").value(selection.stats()) != value) {
            SelectionMemento before = selection.save();
            selection.changeStat(stat, value);
            history.push(before);
        }
    }

    public void undoSelection() {
        requireEdt();
        if (history.canUndo()) {
            selection.restore(history.pop());
        }
    }

    public String selectedCharacter() {
        requireEdt();
        return selection.selectedCharacter();
    }

    public StatAllocation stats() {
        requireEdt();
        return selection.stats();
    }

    public boolean canUndoSelection() {
        requireEdt();
        return history.canUndo();
    }

    public void connect(URI address) {
        connect(address, new ListLobbies(null));
    }

    public void connect(URI address, ListLobbies filters) {
        requireEdt();
        synchronized (connection) {
            generation++;
            connection.connect(address, filters);
        }
    }

    public void listLobbies(String afterCode) {
        requireEdt();
        connection.listLobbies(afterCode);
    }

    public void requestLobbyPage(ListLobbies page) {
        requireEdt();
        connection.requestLobbyPage(page);
    }

    public void createLobby(String nickname) {
        createLobby(nickname, null);
    }

    public void createLobby(String nickname, ArenaId arenaType) {
        requireEdt();
        connection.createLobby(nickname, arenaType);
    }

    public void joinLobby(String nickname, String code) {
        requireEdt();
        connection.joinLobby(nickname, code);
    }

    public void confirmCharacter() {
        requireEdt();
        connection.selectCharacter(selection.selectedCharacter(), selection.stats());
    }

    public void leaveLobby() {
        requireEdt();
        connection.leaveLobby();
    }

    public void startGame() {
        requireEdt();
        connection.startGame();
    }

    void setRematchReady(long round, boolean ready) {
        requireEdt();
        connection.setRematchReady(round, ready);
    }

    void playAgain(long round) {
        requireEdt();
        connection.playAgain(round);
    }

    public void disconnect() {
        requireEdt();
        synchronized (connection) {
            generation++;
            connection.disconnect();
        }
    }

    @Override
    public void close() {
        requireEdt();
        synchronized (connection) {
            generation++;
            connection.close();
        }
    }

    public void sendInput(PlayerInput input) {
        requireEdt();
        connection.sendInput(input);
    }

    void sendInput(PlayerInput input, long round) {
        requireEdt();
        connection.sendInput(input, round);
    }

    boolean sendConsoleCommand(String line) {
        requireEdt();
        return connection.sendConsoleCommand(line);
    }

    public void addObserver(ClientEvents observer) {
        requireEdt();
        Objects.requireNonNull(observer, "observer");
        connection.addObserver(new ClientEvents() {
            private ConnectionStatus previousStatus;

            @Override
            public void onConnectionStatus(ConnectionStatus status) {
                dispatch(() -> {
                    if (!status.equals(previousStatus)) {
                        previousStatus = status;
                        observer.onConnectionStatus(status);
                    }
                });
            }

            @Override
            public void onLobbyList(LobbyList page) {
                dispatch(() -> observer.onLobbyList(page));
            }

            @Override
            public void onRequestPending(boolean pending) {
                dispatch(() -> observer.onRequestPending(pending));
            }

            @Override
            public void onLobbyState(LobbyState state) {
                dispatch(() -> observer.onLobbyState(state));
            }

            @Override
            public void onLobbyClosed(LobbyClosed closure) {
                dispatch(() -> observer.onLobbyClosed(closure));
            }

            @Override
            public void onRequestError(ErrorMessage error) {
                dispatch(() -> observer.onRequestError(error));
            }

            @Override
            public void onJoined(Welcome welcome) {
                dispatch(() -> observer.onJoined(welcome));
            }

            @Override
            public void onSnapshot(WorldSnapshot snapshot) {
                dispatch(() -> observer.onSnapshot(snapshot));
            }

            @Override
            public void onConsoleResult(ConsoleResult result) {
                dispatch(() -> observer.onConsoleResult(result));
            }

            @Override
            public void onGameEvent(GameEventMessage event) {
                dispatch(() -> observer.onGameEvent(event));
            }
        });
    }

    private void dispatch(Runnable event) {
        long attempt = generation;
        Runnable guarded = () -> {
            if (attempt == generation) {
                event.run();
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            guarded.run();
        } else {
            SwingUtilities.invokeLater(guarded);
        }
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Use GameClientFacade on the EDT; wait for network results elsewhere");
        }
    }
}
