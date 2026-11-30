package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.Objects;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;

/** Drains a bounded amount of work and advances the match exactly once per scheduled tick. */
public final class AuthoritativeGameLoop implements GameLoop {
    public static final int MAX_COMMANDS_PER_TICK = 128;
    private final CommandQueue<GameCommand> commands;
    private final MatchController match;
    private long tickNumber;
    private int queuedWithJumpDisabled;
    private int queuedWithCombatDisabled;

    public AuthoritativeGameLoop(CommandQueue<GameCommand> commands, MatchController match) {
        this.commands = Objects.requireNonNull(commands, "commands");
        this.match = Objects.requireNonNull(match, "match");
    }

    @Override
    public void tick() {
        for (int processed = 0; processed < MAX_COMMANDS_PER_TICK; processed++) {
            var command = commands.poll();
            if (command.isEmpty()) {
                break;
            }
            match.handle(command.orElseThrow(), queuedWithJumpDisabled == 0, queuedWithCombatDisabled == 0);
            queuedWithJumpDisabled = Math.max(0, queuedWithJumpDisabled - 1);
            queuedWithCombatDisabled = Math.max(0, queuedWithCombatDisabled - 1);
        }
        MatchPhase previous = match.phase();
        match.advance(GameConstants.TICK_SECONDS);
        MatchPhase current = match.phase();
        // Pending commands from the blocked phase still update held buttons, but cannot create new presses.
        if (!previous.allowsJump() && current.allowsJump()) {
            queuedWithJumpDisabled = commands.size();
        }
        if (!previous.allowsCombat() && current.allowsCombat()) {
            queuedWithCombatDisabled = commands.size();
        }
        tickNumber++;
    }

    public long tickNumber() {
        return tickNumber;
    }
}
