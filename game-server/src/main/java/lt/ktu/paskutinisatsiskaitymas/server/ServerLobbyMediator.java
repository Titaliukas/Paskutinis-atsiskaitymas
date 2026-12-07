package lt.ktu.paskutinisatsiskaitymas.server;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lt.ktu.paskutinisatsiskaitymas.application.InputCommand;
import lt.ktu.paskutinisatsiskaitymas.application.JoinPlayerCommand;
import lt.ktu.paskutinisatsiskaitymas.application.LeavePlayerCommand;
import lt.ktu.paskutinisatsiskaitymas.application.RestartMatchCommand;
import lt.ktu.paskutinisatsiskaitymas.application.TrainingConsoleCommand;
import lt.ktu.paskutinisatsiskaitymas.application.TrainingConsoleInterpreter;
import lt.ktu.paskutinisatsiskaitymas.domain.Arena;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaType;
import lt.ktu.paskutinisatsiskaitymas.domain.CharacterBuild;
import lt.ktu.paskutinisatsiskaitymas.domain.CharacterType;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleRequest;
import lt.ktu.paskutinisatsiskaitymas.protocol.ConsoleResult;
import lt.ktu.paskutinisatsiskaitymas.protocol.CreateLobby;
import lt.ktu.paskutinisatsiskaitymas.protocol.ErrorMessage;
import lt.ktu.paskutinisatsiskaitymas.protocol.InputState;
import lt.ktu.paskutinisatsiskaitymas.protocol.JoinLobby;
import lt.ktu.paskutinisatsiskaitymas.protocol.ListLobbies;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbySummary;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyClosed;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyMember;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.Message;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayAgain;
import lt.ktu.paskutinisatsiskaitymas.protocol.SetRematchReady;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.Welcome;

/**
 * Concrete mediator: serializes membership and lifecycle decisions; each world has its own owner loop.
 * Outbound sends enqueue transport writes only. No worker is awaited while holding this monitor.
 */
final class ServerLobbyMediator implements LobbyMediator {
    private static final String CODE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private final SecureRandom random = new SecureRandom();
    private final NavigableMap<String, Lobby> lobbies = new TreeMap<>();
    private final ExecutorService cleanup = Executors.newSingleThreadExecutor(runnable ->
            new Thread(runnable, "lobby-cleanup"));
    private boolean closed;

    @Override
    public synchronized void create(ConnectionSession participant, CreateLobby request) {
        if (!canEnter(participant)) {
            return;
        }
        String code;
        do {
            StringBuilder candidate = new StringBuilder();
            for (int index = 0; index < 6; index++) {
                candidate.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
            }
            code = candidate.toString();
        } while (lobbies.containsKey(code));
        Arena arena = ArenaSelection.create(request.arenaType());
        Lobby lobby = new Lobby(code, participant.id, arena);
        lobbies.put(code, lobby);
        admit(lobby, participant, request.nickname());
    }

    @Override
    public synchronized void join(ConnectionSession participant, JoinLobby request) {
        if (!canEnter(participant)) {
            return;
        }
        Lobby lobby = lobbies.get(request.code());
        if (lobby == null) {
            error(participant, "LOBBY_NOT_FOUND", "No waiting lobby has that code");
        } else if (lobby.running) {
            error(participant, "LOBBY_STARTED", "This game has started and no longer accepts players");
        } else {
            admit(lobby, participant, request.nickname());
        }
    }

    private boolean canEnter(ConnectionSession participant) {
        if (closed || participant.disconnected) {
            return false;
        }
        if (participant.lobbyCode != null) {
            error(participant, "ALREADY_CONNECTED", "Leave your current lobby first");
            return false;
        }
        return true;
    }

    @Override
    public synchronized void list(ConnectionSession participant, ListLobbies request) {
        if (closed || participant.disconnected) {
            return;
        }
        var candidates = request.afterCode() == null ? lobbies : lobbies.tailMap(request.afterCode(), false);
        var joinable = new JoinableLobbyIterator(candidates.values().iterator(), request);
        List<LobbySummary> rooms = new ArrayList<>(LobbyList.PAGE_SIZE);
        while (rooms.size() < LobbyList.PAGE_SIZE && joinable.hasNext()) {
            Lobby lobby = joinable.next();
            rooms.add(new LobbySummary(lobby.code, lobby.members.get(lobby.hostConnectionId)
                    .participant().nickname, lobby.members.size(), lobby.arenaId()));
        }
        participant.send(new LobbyList(rooms, joinable.hasNext()));
    }

    private void admit(Lobby lobby, ConnectionSession participant, String nickname) {
        PlayerSlots.Assignment assignment = lobby.slots.reserve(participant.id).orElse(null);
        if (assignment == null) {
            error(participant, "LOBBY_FULL", "The four lobby slots are occupied");
            return;
        }
        participant.playerId = assignment.playerId();
        participant.slot = assignment.slot();
        participant.nickname = nickname;
        participant.lobbyCode = lobby.code;
        lobby.members.put(participant.id, new Member(participant, null));
        participant.send(new Welcome(participant.id, participant.playerId, participant.slot, participant.nickname));
        publishState(lobby);
    }

    @Override
    public synchronized void select(ConnectionSession participant, SelectCharacter request) {
        Lobby lobby = membership(participant);
        if (lobby == null) {
            return;
        }
        if (lobby.running) {
            error(participant, "LOBBY_STARTED", "The game has already started");
            return;
        }
        if (lobby.members.get(participant.id).join() != null) {
            error(participant, "CHARACTER_CONFIRMED", "Your character is already confirmed");
            return;
        }
        CharacterBuild build;
        try {
            build = new CharacterBuild(request.stats().healthPercent(), request.stats().speedPercent(),
                    request.stats().jumpHeightPercent());
        } catch (IllegalArgumentException exception) {
            error(participant, "INVALID_STATS", exception.getMessage());
            return;
        }
        var join = new JoinPlayerCommand(participant.playerId, participant.slot, participant.nickname,
                CharacterType.valueOf(request.character()), build);
        lobby.members.put(participant.id, new Member(participant, join));
        publishState(lobby);
    }

    @Override
    public synchronized void start(ConnectionSession participant) {
        Lobby lobby = membership(participant);
        if (lobby == null) {
            return;
        }
        if (!lobby.hostConnectionId.equals(participant.id)) {
            error(participant, "HOST_REQUIRED", "Only the host can start the game");
        } else if (lobby.running) {
            error(participant, "LOBBY_STARTED", "The game has already started");
        } else if (lobby.members.values().stream().anyMatch(member -> member.join() == null)) {
            error(participant, "CHARACTERS_PENDING", "Everyone must confirm their character before starting");
        } else if (lobby.arena.type() == ArenaType.COMBAT && lobby.members.size() < 2) {
            error(participant, "COMBAT_REQUIRES_TWO_PLAYERS", "Combat needs at least two confirmed players");
        } else {
            lobby.runtime = new GameRuntime(snapshot -> publishGame(lobby, snapshot),
                    event -> publishGame(lobby, event), lobby.arena);
            for (Member member : lobby.members.values()) {
                if (!lobby.runtime.commands().offer(member.join())) {
                    throw new IllegalStateException("Fresh game queue cannot hold lobby members");
                }
            }
            lobby.running = true;
            // Order RUNNING before any world snapshots or events on every connection.
            publishState(lobby);
            lobby.runtime.start();
        }
    }

    @Override
    public synchronized void ready(ConnectionSession participant, SetRematchReady request) {
        Lobby lobby = membership(participant);
        if (lobby == null || !canRematch(lobby, participant, request.round())) {
            return;
        }
        if (lobby.hostConnectionId.equals(participant.id)) {
            error(participant, "GUEST_REQUIRED", "Only guests set rematch readiness");
            return;
        }
        if (request.ready()) {
            lobby.readyGuests.add(participant.playerId);
        } else {
            lobby.readyGuests.remove(participant.playerId);
        }
        publishState(lobby);
    }

    @Override
    public synchronized void playAgain(ConnectionSession participant, PlayAgain request) {
        Lobby lobby = membership(participant);
        if (lobby == null) {
            return;
        }
        if (!lobby.hostConnectionId.equals(participant.id)) {
            error(participant, "HOST_REQUIRED", "Only the host can start another round");
        } else if (canRematch(lobby, participant, request.round())) {
            if (lobby.readyGuests.isEmpty()) {
                error(participant, "GUEST_READY_REQUIRED", "At least one connected guest must be ready");
                return;
            }
            List<JoinPlayerCommand> players = lobby.members.values().stream().map(Member::join)
                    .filter(join -> join.playerId().equals(participant.playerId) || lobby.readyGuests.contains(join.playerId()))
                    .toList();
            var restart = new RestartMatchCommand(request.round(), players);
            if (!lobby.runtime.commands().offerAfterEvicting(restart, command -> command instanceof InputCommand)) {
                error(participant, "SERVER_BUSY", "The command queue is full. Try again");
                return;
            }
            // Reserve the transition under the same lock used for readiness, departures and snapshot publication.
            lobby.round++;
            lobby.postMatch = false;
            lobby.readyGuests.clear();
            publishState(lobby);
        }
    }

    private static boolean canRematch(Lobby lobby, ConnectionSession participant, long round) {
        if (!lobby.postMatch || lobby.round != round) {
            error(participant, "REMATCH_UNAVAILABLE", "Wait for the current Combat stats screen");
            return false;
        }
        return true;
    }

    @Override
    public synchronized void input(ConnectionSession participant, InputState input) {
        Lobby lobby = membership(participant);
        if (lobby == null) {
            return;
        }
        if (!lobby.running) {
            error(participant, "GAME_NOT_STARTED", "Wait for the host to start the game");
        } else if (!lobby.postMatch && input.round() == lobby.round
                && !lobby.runtime.commands().offer(new InputCommand(participant.playerId, input.sequence(),
                        input.left(), input.right(), input.jump(), input.ranged(), input.melee(), input.examinator(),
                        input.prone(), input.round()))) {
            error(participant, "SERVER_BUSY", "The command queue is full");
        }
    }

    @Override
    public synchronized void console(ConnectionSession participant, ConsoleRequest request) {
        if (closed || participant.disconnected) {
            return;
        }
        Lobby lobby = participant.lobbyCode == null ? null : lobbies.get(participant.lobbyCode);
        if (lobby == null || !lobby.running) {
            participant.send(new ConsoleResult(false, "Join and start a Training game first"));
            return;
        }
        if (lobby.arena.type() != ArenaType.TRAINING) {
            participant.send(new ConsoleResult(false, "The console is available only in Training"));
            return;
        }
        TrainingConsoleInterpreter.Expression expression;
        try {
            expression = TrainingConsoleInterpreter.parse(request.line());
        } catch (IllegalArgumentException exception) {
            participant.send(new ConsoleResult(false, exception.getMessage()));
            return;
        }
        var command = new TrainingConsoleCommand(participant.playerId, expression, result ->
                publishConsoleResult(lobby, participant, new ConsoleResult(result.success(), result.message())));
        if (!lobby.runtime.offerConsole(command)) {
            participant.send(new ConsoleResult(false, "The command queue is full. Try again"));
        }
    }

    private synchronized void publishConsoleResult(Lobby lobby, ConnectionSession participant, ConsoleResult result) {
        if (!closed && lobbies.get(lobby.code) == lobby && lobby.members.containsKey(participant.id)) {
            participant.send(result);
        }
    }

    private Lobby membership(ConnectionSession participant) {
        if (closed || participant.disconnected) {
            return null;
        }
        Lobby lobby = participant.lobbyCode == null ? null : lobbies.get(participant.lobbyCode);
        if (lobby == null) {
            error(participant, "HANDSHAKE_REQUIRED", "Create or join a lobby first");
        }
        return lobby;
    }

    private void publishState(Lobby lobby) {
        UUID hostId = lobby.members.get(lobby.hostConnectionId).participant().playerId;
        LobbyState state = new LobbyState(lobby.code, hostId,
                lobby.running ? LobbyState.Phase.RUNNING : LobbyState.Phase.WAITING,
                lobby.members.values().stream().map(member -> new LobbyMember(member.participant().playerId,
                        member.participant().slot, member.participant().nickname,
                        member.join() == null ? null : member.join().characterType().name())).toList(),
                lobby.arenaId(), List.copyOf(lobby.readyGuests));
        lobby.members.values().forEach(member -> member.participant().send(state));
    }

    private synchronized void publishGame(Lobby lobby, Message message) {
        if (closed || lobbies.get(lobby.code) != lobby || !lobby.running) {
            return;
        }
        if (message instanceof WorldSnapshot snapshot) {
            if (snapshot.match().round() != lobby.round) {
                return;
            }
            lobby.postMatch = snapshot.match().phase() == MatchSnapshot.Phase.POST_MATCH_STATS;
        }
        lobby.members.values().forEach(member -> member.participant().send(message));
    }

    @Override
    public synchronized void disconnected(ConnectionSession participant) {
        participant.disconnected = true;
        removeMembership(participant);
    }

    @Override
    public synchronized void leave(ConnectionSession participant) {
        if (!closed && !participant.disconnected) {
            removeMembership(participant);
        }
    }

    private void removeMembership(ConnectionSession participant) {
        Lobby lobby = participant.lobbyCode == null ? null : lobbies.get(participant.lobbyCode);
        if (lobby == null) {
            participant.clearMembership();
            return;
        }
        if (lobby.hostConnectionId.equals(participant.id)) {
            closeLobby(lobby, "The host left. The lobby has closed.");
        } else {
            if (lobby.running) {
                // At most three guest departures can occur after start: lifecycle work fits the bounded queue.
                boolean queued = lobby.runtime.commands().offerAfterEvicting(new LeavePlayerCommand(participant.playerId),
                        command -> command instanceof InputCommand);
                if (!queued) {
                    closeLobby(lobby, "The game could not process a departure. Please create a new lobby.");
                    return;
                }
            }
            lobby.members.remove(participant.id);
            lobby.readyGuests.remove(participant.playerId);
            lobby.slots.release(participant.id);
            participant.clearMembership();
            participant.send(new LobbyClosed("You left the room."));
            publishState(lobby);
        }
    }

    private void closeLobby(Lobby lobby, String reason) {
        lobbies.remove(lobby.code);
        for (Member member : lobby.members.values()) {
            member.participant().send(new LobbyClosed(reason));
            lobby.slots.release(member.participant().id);
            member.participant().clearMembership();
        }
        lobby.members.clear();
        if (lobby.runtime != null) {
            cleanup.execute(lobby.runtime::close);
        }
    }

    private static void error(ConnectionSession participant, String code, String detail) {
        participant.send(new ErrorMessage(code, detail));
    }

    @Override
    public void close() {
        synchronized (this) {
            if (!closed) {
                closed = true;
                for (Lobby lobby : new ArrayList<>(lobbies.values())) {
                    closeLobby(lobby, "Server shutting down");
                }
                cleanup.shutdown();
            }
        }
        boolean interrupted = false;
        while (!cleanup.isTerminated()) {
            try {
                cleanup.awaitTermination(1, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    boolean isTerminated() {
        return cleanup.isTerminated();
    }

    private record Member(ConnectionSession participant, JoinPlayerCommand join) { }

    private static final class JoinableLobbyIterator implements Iterator<Lobby> {
        private final Iterator<Lobby> source;
        private final ListLobbies request;
        private Lobby nextMatch;

        private JoinableLobbyIterator(Iterator<Lobby> source, ListLobbies request) {
            this.source = source;
            this.request = request;
        }

        @Override
        public boolean hasNext() {
            while (nextMatch == null && source.hasNext()) {
                Lobby lobby = source.next();
                int freeSlots = lobby.freeSlots();
                if (!lobby.running && freeSlots > 0
                        && (request.arenaType() == null || request.arenaType() == lobby.arenaId())
                        && (request.freeSlots() == null || request.freeSlots() == freeSlots)) {
                    nextMatch = lobby;
                }
            }
            return nextMatch != null;
        }

        @Override
        public Lobby next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            Lobby match = nextMatch;
            nextMatch = null;
            return match;
        }
    }

    private static final class Lobby {
        private final String code;
        private final UUID hostConnectionId;
        private final Arena arena;
        private final PlayerSlots slots = new PlayerSlots();
        private final Map<UUID, Member> members = new LinkedHashMap<>();
        private final Set<UUID> readyGuests = new LinkedHashSet<>();
        private boolean running;
        private boolean postMatch;
        private long round;
        private GameRuntime runtime;

        private Lobby(String code, UUID hostConnectionId, Arena arena) {
            this.code = code;
            this.hostConnectionId = hostConnectionId;
            this.arena = arena;
        }

        private ArenaId arenaId() {
            return ArenaId.fromId(arena.type().id());
        }

        private int freeSlots() {
            return GameConstants.MAX_PLAYERS - members.size();
        }
    }
}
