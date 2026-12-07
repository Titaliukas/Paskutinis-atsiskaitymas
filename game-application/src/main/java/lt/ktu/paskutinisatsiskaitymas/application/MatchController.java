package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaType;
import lt.ktu.paskutinisatsiskaitymas.domain.AttackType;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.domain.MovementInput;
import lt.ktu.paskutinisatsiskaitymas.domain.Player;

/**
 * Applies validated application commands and owns input state. All methods are game-loop-thread confined.
 */
public final class MatchController {
    private static final double ELIMINATION_STRESS_PERCENT = 100;
    private GameSession session;
    private final Consumer<GameSession> configureSession;
    private final Map<UUID, InputTracker> inputByPlayer = new HashMap<>();
    private final List<Player> eliminatedPlayers = new ArrayList<>();
    private MatchState currentState;
    private MatchState requestedState;
    private double remainingPhaseTicks;
    private int waveNumber;
    private long round;
    private Result result;

    public MatchController(GameSession session) {
        this(session, ignored -> { });
    }

    public MatchController(GameSession session, Consumer<GameSession> configureSession) {
        this.session = Objects.requireNonNull(session, "session");
        this.configureSession = Objects.requireNonNull(configureSession, "configureSession");
        configureSession.accept(session);
        changeState(session.arena().type() == ArenaType.TRAINING ? new TrainingState() : new StartingState());
    }

    public GameSession session() {
        return session;
    }

    public MatchPhase phase() { return currentState.phase(); }

    public double remainingPhaseSeconds() { return remainingPhaseTicks / GameConstants.TICK_RATE; }

    public int waveNumber() { return waveNumber; }

    public long round() { return round; }

    public List<Player> eliminatedPlayers() { return List.copyOf(eliminatedPlayers); }

    /** Null until the match finishes. A finished match can have a null winner. */
    public Result result() { return result; }

    public record Result(Player winner) { }

    public void handle(GameCommand command) {
        handle(command, true, true);
    }

    void handle(GameCommand command, boolean acceptJumpEdge, boolean acceptCombatEdges) {
        Objects.requireNonNull(command, "command");
        if (command instanceof JoinPlayerCommand join) {
            addPlayer(join);
        } else if (command instanceof LeavePlayerCommand leave) {
            session.removePlayer(leave.playerId());
            inputByPlayer.remove(leave.playerId());
        } else if (command instanceof InputCommand input) {
            InputTracker tracker = inputByPlayer.get(input.playerId());
            if (tracker != null && result == null && input.round() == round) {
                tracker.update(input, acceptJumpEdge && phase().allowsJump(),
                        acceptCombatEdges && phase().allowsCombat());
            }
        } else if (command instanceof TrainingConsoleCommand console) {
            console.reply().accept(evaluateConsole(console));
        } else if (command instanceof RestartMatchCommand restart
                && phase() == MatchPhase.POST_MATCH_STATS && restart.round() == round) {
            startNextRound(restart.players());
        }
    }

    private void addPlayer(JoinPlayerCommand join) {
        session.addPlayer(new Player(join.playerId(), join.nickname()), join.slot(), join.characterType(), join.build());
        inputByPlayer.put(join.playerId(), new InputTracker());
    }

    private void startNextRound(List<JoinPlayerCommand> players) {
        session = session.freshCombatRound();
        configureSession.accept(session);
        inputByPlayer.clear();
        eliminatedPlayers.clear();
        waveNumber = 0;
        result = null;
        round++;
        changeState(new StartingState());
        players.forEach(this::addPlayer);
    }

    private TrainingConsoleCommand.Result evaluateConsole(TrainingConsoleCommand console) {
        if (session.arena().type() != ArenaType.TRAINING) {
            return new TrainingConsoleCommand.Result(false, "The console is available only in Training");
        }
        if (!inputByPlayer.containsKey(console.playerId())) {
            return new TrainingConsoleCommand.Result(false, "Your character is no longer in the arena");
        }
        String message = console.expression().evaluate(session, console.playerId());
        return new TrainingConsoleCommand.Result(true, message);
    }

    public void advance(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0) {
            throw new IllegalArgumentException("Tick duration must be positive and finite");
        }
        requestedState = null;
        currentState.advance(this, seconds);
        if (session.arena().type() == ArenaType.COMBAT && result == null) {
            resolveCombatOutcome();
        }
        if (requestedState != null) {
            changeState(requestedState);
        }
    }

    private void changeState(MatchState next) {
        if (currentState != null) {
            currentState.exit(this);
        }
        currentState = next;
        remainingPhaseTicks = 0;
        currentState.enter(this);
    }

    void requestState(MatchState next) { requestedState = next; }

    void startPhaseTimer(int seconds) { remainingPhaseTicks = seconds * GameConstants.TICK_RATE; }

    boolean phaseTimerElapsed(double seconds) {
        remainingPhaseTicks = Math.max(0, remainingPhaseTicks - seconds * GameConstants.TICK_RATE);
        return remainingPhaseTicks <= 1e-9;
    }

    void beginNpcWave() {
        waveNumber++;
        session.spawnArenaNpcs();
    }

    private void resolveCombatOutcome() {
        for (var character : session.characters()) {
            if (character.stressLevel() >= ELIMINATION_STRESS_PERCENT) {
                UUID id = character.playerId();
                eliminatedPlayers.add(new Player(id, character.nickname()));
                session.eliminatePlayer(id);
                inputByPlayer.remove(id);
            }
        }
        List<Player> activePlayers = session.players();
        if (activePlayers.size() <= 1) {
            requestState(new FinishedState(new Result(activePlayers.isEmpty() ? null : activePlayers.getFirst())));
        }
    }

    void finish(Result outcome) {
        result = outcome;
        session.clearCombatEffects();
    }

    void advanceGameplay(double seconds) {
        Map<UUID, MovementInput> current = new HashMap<>();
        inputByPlayer.forEach((playerId, input) -> current.put(playerId, input.forTick()));
        if (phase().allowsCombat()) {
            session.applyPostures(current);
            applyCombatRequests();
        }
        session.advance(current, seconds);
    }

    private void applyCombatRequests() {
        for (Map.Entry<UUID, InputTracker> entry : inputByPlayer.entrySet()) {
            InputTracker input = entry.getValue();
            if (input.takeExaminatorRequest()) {
                session.startExaminator(entry.getKey());
            }
            if (input.takeRangedRequest()) {
                session.startAttack(entry.getKey(), AttackType.RANGED);
            }
            if (input.takeMeleeRequest()) {
                session.startAttack(entry.getKey(), AttackType.MELEE);
            }
        }
    }

    private static final class InputTracker {
        private long lastSequence = -1;
        private boolean left;
        private boolean right;
        private boolean jumpHeld;
        private boolean jumpRequested;
        private boolean rangedHeld;
        private boolean meleeHeld;
        private boolean rangedRequested;
        private boolean meleeRequested;
        private boolean examinatorHeld;
        private boolean examinatorRequested;
        private boolean prone;

        void update(InputCommand input, boolean acceptJumpEdge, boolean acceptCombatEdges) {
            if (input.sequence() <= lastSequence) {
                return;
            }
            lastSequence = input.sequence();
            left = input.left();
            right = input.right();
            jumpRequested |= acceptJumpEdge && input.jump() && !jumpHeld;
            jumpHeld = input.jump();
            rangedRequested |= acceptCombatEdges && input.ranged() && !rangedHeld;
            rangedHeld = input.ranged();
            meleeRequested |= acceptCombatEdges && input.melee() && !meleeHeld;
            meleeHeld = input.melee();
            examinatorRequested |= acceptCombatEdges && input.examinator() && !examinatorHeld;
            examinatorHeld = input.examinator();
            prone = input.prone();
        }

        MovementInput forTick() {
            MovementInput result = new MovementInput(left, right, jumpRequested, prone);
            jumpRequested = false;
            return result;
        }
        
        boolean takeExaminatorRequest() {
            boolean result = examinatorRequested;
            examinatorRequested = false;
            return result;
        }

        boolean takeRangedRequest() {
            boolean result = rangedRequested;
            rangedRequested = false;
            return result;
        }

        boolean takeMeleeRequest() {
            boolean result = meleeRequested;
            meleeRequested = false;
            return result;
        }
    }
}
