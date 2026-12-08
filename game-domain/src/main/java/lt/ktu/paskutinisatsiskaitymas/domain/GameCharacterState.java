package lt.ktu.paskutinisatsiskaitymas.domain;

import java.util.Objects;
import java.util.UUID;

/** Immutable view of a character, suitable for mapping to an outward application result. */
public record GameCharacterState(
        UUID playerId,
        int slot,
        String nickname,
        double x,
        double y,
        double velocityX,
        double velocityY,
        boolean grounded,
        boolean shielded,
        int health,
        int maxHealth,
        double stressLevel,
        CharacterType characterType,
        boolean slowed,
        boolean prone,
        AttackStart lastAttack) {
    public GameCharacterState {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(nickname, "nickname");
        Objects.requireNonNull(characterType, "characterType");
    }

    /** A confirmed attack can outlive its hitbox in the outward character state. */
    public record AttackStart(UUID id, AttackType type, int direction) { }
}
