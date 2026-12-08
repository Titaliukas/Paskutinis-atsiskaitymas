package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackStartSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;

/** Selects a body action from successive authoritative snapshots for one player. */
final class PlayerAnimation {
    private static final double MOVE_THRESHOLD = 0.01;
    private final AnimationPlayer playback = new AnimationPlayer();
    private final String character;
    private final AnimationClipFactory clips;
    private PlayerSnapshot previous;
    private long previousTick;
    private AnimationAction movement = AnimationAction.IDLE;
    private AnimationAction oneShot;
    private UUID lastAttackId;
    private boolean examinatorFlying;
    private boolean movementFacesRight;
    private boolean attackFacesRight;

    PlayerAnimation(PlayerSnapshot player) {
        this(player, AnimationClipFactory.shared());
    }

    PlayerAnimation(PlayerSnapshot player, AnimationClipFactory clips) {
        character = player.character();
        movementFacesRight = player.slot() % 2 == 0;
        this.clips = clips;
    }

    void selectClip() {
        playback.selectClip(clips.getClip(character, action().name()));
    }

    void accept(PlayerSnapshot player, long tick, boolean flying) {
        boolean moving = Math.abs(player.velocityX()) > MOVE_THRESHOLD;
        if (moving) {
            movementFacesRight = player.velocityX() > 0;
        }
        AttackStartSnapshot attack = player.lastAttack();
        boolean newAttack = attack != null && !attack.id().equals(lastAttackId);
        if (newAttack) {
            lastAttackId = attack.id();
        } else if (attack == null && attacking()) {
            oneShot = null;
        }
        if (player.prone()) {
            movement = AnimationAction.PRONE_HOLD;
            if (previous != null && !previous.prone()) {
                start(AnimationAction.PRONE_ENTER);
            } else if (oneShot != AnimationAction.PRONE_ENTER) {
                oneShot = null;
            }
        } else {
            updateMovement(player, tick, moving);
            if (newAttack) {
                attackFacesRight = attack.direction() > 0;
                start("MELEE".equals(attack.attackType()) ? AnimationAction.MELEE : AnimationAction.RANGED);
            } else if (flying && !examinatorFlying) {
                start(AnimationAction.EXAMINATOR_CAST);
            }
        }
        examinatorFlying = flying;
        previous = player;
        previousTick = tick;
    }

    private void updateMovement(PlayerSnapshot player, long tick, boolean moving) {
        if (!player.grounded()) {
            if (previous == null || previous.grounded() || tick > previousTick) {
                movement = previous != null && player.y() < previous.y()
                        ? AnimationAction.JUMP_UP : AnimationAction.FALL;
            }
            if (!attacking() && oneShot != AnimationAction.EXAMINATOR_CAST) {
                oneShot = null;
            }
        } else {
            movement = moving ? AnimationAction.WALK : AnimationAction.IDLE;
            if (previous != null && previous.prone()) {
                start(AnimationAction.PRONE_EXIT);
            } else if (previous != null && !previous.grounded() && oneShot == null) {
                start(AnimationAction.LAND);
            }
        }
    }

    private void start(AnimationAction action) {
        oneShot = action;
        playback.restart();
    }

    private boolean attacking() {
        return oneShot == AnimationAction.MELEE || oneShot == AnimationAction.RANGED;
    }

    boolean finishOneShot() {
        if (oneShot == null || !playback.oneShotComplete()) {
            return false;
        }
        oneShot = null;
        return true;
    }

    String character() {
        return character;
    }

    AnimationPlayer playback() {
        return playback;
    }

    AnimationAction action() {
        return oneShot == null ? movement : oneShot;
    }

    boolean facesRight() {
        return attacking() ? attackFacesRight : movementFacesRight;
    }
}
