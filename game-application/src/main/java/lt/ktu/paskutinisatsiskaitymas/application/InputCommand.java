package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.Objects;
import java.util.UUID;

/** Complete client input state; sequence numbers discard delayed or replayed updates. */
public record InputCommand(
        UUID playerId,
        long sequence,
        boolean left,
        boolean right,
        boolean jump,
        boolean ranged,
        boolean melee,
        boolean examinator,
        boolean prone,
        long round) implements GameCommand {
    public InputCommand(UUID playerId, long sequence, boolean left, boolean right, boolean jump,
            boolean ranged, boolean melee, boolean examinator, boolean prone) {
        this(playerId, sequence, left, right, jump, ranged, melee, examinator, prone, 0);
    }

    public InputCommand(UUID playerId, long sequence, boolean left, boolean right, boolean jump,
            boolean ranged, boolean melee) {
        this(playerId, sequence, left, right, jump, ranged, melee, false, false);
    }

    public InputCommand {
        Objects.requireNonNull(playerId, "playerId");
        if (sequence < 0 || round < 0) {
            throw new IllegalArgumentException("Input sequence and round cannot be negative");
        }
    }

    /** Movement-only input, without attacks. */
    public InputCommand(UUID playerId, long sequence, boolean left, boolean right, boolean jump) {
        this(playerId, sequence, left, right, jump, false, false);
    }
}