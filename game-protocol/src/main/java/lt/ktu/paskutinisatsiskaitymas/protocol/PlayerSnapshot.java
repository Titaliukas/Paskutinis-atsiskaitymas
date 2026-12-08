package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.Objects;
import java.util.UUID;

/** Immutable render state for one player rectangle. */
public record PlayerSnapshot(
        UUID playerId,
        int slot,
        String nickname,
        double x,
        double y,
        double width,
        double height,
        boolean grounded,
        boolean shielded,
        double velocityX,
        int health,
        int maxHealth,
        double stressLevel,
        String character,
        boolean slowed,
        boolean prone,
        AttackStartSnapshot lastAttack) {
    public PlayerSnapshot(UUID playerId, int slot, String nickname, double x, double y, double width, double height,
            boolean grounded, boolean shielded, double velocityX, int health, int maxHealth, double stressLevel,
            String character, boolean slowed) {
        this(playerId, slot, nickname, x, y, width, height, grounded, shielded, velocityX, health, maxHealth,
                stressLevel, character, slowed, false, null);
    }

    public PlayerSnapshot(UUID playerId, int slot, String nickname, double x, double y, double width, double height,
            boolean grounded, boolean shielded, double velocityX, int health, int maxHealth, double stressLevel,
            String character, boolean slowed, boolean prone) {
        this(playerId, slot, nickname, x, y, width, height, grounded, shielded, velocityX, health, maxHealth,
                stressLevel, character, slowed, prone, null);
    }

    public PlayerSnapshot {
        Objects.requireNonNull(playerId, "playerId");
        if (slot < 0 || slot > 3) {
            throw new IllegalArgumentException("Player slot must be between 0 and 3");
        }
        if (prone && !grounded) {
            throw new IllegalArgumentException("Prone players must be grounded");
        }
        if (prone && !grounded) {
            throw new IllegalArgumentException("A prone player must be grounded");
        }
        nickname = WireText.require(nickname, "nickname", 32);
        WireNumbers.finite(x, "x");
        WireNumbers.finite(y, "y");
        WireNumbers.positive(width, "width");
        WireNumbers.positive(height, "height");
        WireNumbers.finite(velocityX, "velocityX");
        if (maxHealth < 1 || health < 0 || health > maxHealth) {
            throw new IllegalArgumentException("Health must be between 0 and maxHealth");
        }
        if (WireNumbers.finite(stressLevel, "stressLevel") < 0) {
            throw new IllegalArgumentException("Stress cannot be negative");
        }
        character = WireText.require(character, "character", 32);
    }
}
