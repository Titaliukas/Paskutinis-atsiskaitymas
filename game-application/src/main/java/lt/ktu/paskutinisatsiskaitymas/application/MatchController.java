package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaType;
import lt.ktu.paskutinisatsiskaitymas.domain.AttackType;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.domain.MovementInput;
import lt.ktu.paskutinisatsiskaitymas.domain.Player;

/**
 * Applies validated application commands and owns input state. All methods are game-loop-thread confined.
 */
public final class MatchController {
    private final GameSession session;
    private final Map<UUID, InputTracker> inputByPlayer = new HashMap<>();

    public MatchController(GameSession session) {
        this.session = Objects.requireNonNull(session, "session");
    }

    public GameSession session() {
        return session;
    }

    public void handle(GameCommand command) {
        Objects.requireNonNull(command, "command");
        if (command instanceof JoinPlayerCommand join) {
            session.addPlayer(new Player(join.playerId(), join.nickname()), join.slot(), join.characterType(),
                    join.build());
            inputByPlayer.put(join.playerId(), new InputTracker());
        } else if (command instanceof LeavePlayerCommand leave) {
            session.removePlayer(leave.playerId());
            inputByPlayer.remove(leave.playerId());
        } else if (command instanceof InputCommand input) {
            InputTracker tracker = inputByPlayer.get(input.playerId());
            if (tracker != null) {
                tracker.update(input);
            }
        } else if (command instanceof TrainingConsoleCommand console) {
            console.reply().accept(evaluateConsole(console));
        }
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
        Map<UUID, MovementInput> current = new HashMap<>();
        inputByPlayer.forEach((playerId, input) -> current.put(playerId, input.forTick()));
        session.applyPostures(current);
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
        session.advance(current, seconds);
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

        void update(InputCommand input) {
            if (input.sequence() <= lastSequence) {
                return;
            }
            lastSequence = input.sequence();
            left = input.left();
            right = input.right();
            jumpRequested |= input.jump() && !jumpHeld;
            jumpHeld = input.jump();
            rangedRequested |= input.ranged() && !rangedHeld;
            rangedHeld = input.ranged();
            meleeRequested |= input.melee() && !meleeHeld;
            meleeHeld = input.melee();
            examinatorRequested |= input.examinator() && !examinatorHeld;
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
