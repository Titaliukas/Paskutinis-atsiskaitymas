package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.Objects;
import java.util.UUID;

/** Latest confirmed attack, retained even if its hitbox disappears before broadcast. */
public record AttackStartSnapshot(UUID id, String attackType, int direction) {
    public AttackStartSnapshot {
        Objects.requireNonNull(id, "id");
        if (!"MELEE".equals(attackType) && !"RANGED".equals(attackType)) {
            throw new IllegalArgumentException("Invalid attack type");
        }
        if (direction != -1 && direction != 1) {
            throw new IllegalArgumentException("Attack direction must be -1 or 1");
        }
    }
}
