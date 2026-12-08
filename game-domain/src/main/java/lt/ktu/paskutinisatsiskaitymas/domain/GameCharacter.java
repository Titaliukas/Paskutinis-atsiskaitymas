package lt.ktu.paskutinisatsiskaitymas.domain;

import java.util.Objects;
import java.util.List;
import java.util.UUID;

/** Server-owned mutable character. It accepts input intent and resolves movement inside domain bounds. */
public final class GameCharacter implements PlatformPassenger, AutoTarget {
    private static final double COLLISION_EPSILON = 0.000_001;
    private static final double KNOCKBACK_DECAY_PER_SECOND = 6.0;
    private static final DamageHandler DAMAGE_CHAIN = DamageChain.standard();
    private final UUID id;
    private final Player player;
    private final int slot;
    private final CharacterType characterType;
    private final CharacterBuild build;
    private final Position spawn;
    private double x;
    private double y;
    private double velocityX;
    private double velocityY;
    private boolean grounded;
    /** Decorator chain of active timed effects; BaseStats when none are active. */
    private CharacterStats stats = BaseStats.INSTANCE;
    private double stressLevel;
    private double slowRemaining;
    private int health;
    private int maxHealth;
    private double speedMultiplier;
    private double jumpHeightMultiplier;
    private boolean prone;
    private long respawnSequence;
    private long proneSequence;
    private int facing;
    private double knockbackX;
    private double rangedCooldownRemaining;
    private double meleeCooldownRemaining;
    private GameCharacterState.AttackStart lastAttack;

    GameCharacter(UUID id, Player player, int slot, Position spawn, boolean grounded, CharacterType characterType) {
        this(id, player, slot, spawn, grounded, characterType, CharacterBuild.DEFAULT);
    }

    GameCharacter(UUID id, Player player, int slot, Position spawn, boolean grounded, CharacterType characterType,
            CharacterBuild build) {
        this.id = Objects.requireNonNull(id, "id");
        this.player = Objects.requireNonNull(player, "player");
        this.slot = slot;
        this.characterType = Objects.requireNonNull(characterType, "characterType");
        this.build = Objects.requireNonNull(build, "build");
        restoreBuild();
        this.health = maxHealth;
        this.spawn = Objects.requireNonNull(spawn, "spawn");
        this.facing = slot % 2 == 0 ? 1 : -1;
        this.x = spawn.x();
        this.y = spawn.y();
        this.grounded = grounded;
    }
    
    void advance(MovementInput input, Arena arena, double seconds) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(arena, "arena");
        if (!Double.isFinite(seconds) || seconds <= 0) {
            throw new IllegalArgumentException("Tick duration must be finite and positive");
        }

        stats = stats.tick(seconds);
        decayCooldowns(seconds);
        slowRemaining = Math.max(0, slowRemaining - seconds);
        if (slowRemaining < 0.000_000_001) {
            slowRemaining = 0;
        }

        int direction = prone ? 0 : (input.right() ? 1 : 0) - (input.left() ? 1 : 0);
        if (direction != 0) {
            facing = direction;
        }

        velocityX = direction * GameConstants.MOVE_SPEED * speedMultiplier * stats.speedMultiplier()
                * (slowRemaining > 0 ? GameConstants.PROJECTILE_SLOW_MULTIPLIER : 1.0);
        if (input.jumpRequested() && grounded && !prone) {
            velocityY = -GameConstants.JUMP_SPEED * Math.sqrt(jumpHeightMultiplier * stats.jumpMultiplier());
            grounded = false;
        }

        double previousBottom = y + GameConstants.PLAYER_HEIGHT;
        // Constant-acceleration displacement retains the intended 120-unit default jump at 60 Hz.
        double nextY = y + velocityY * seconds + 0.5 * GameConstants.GRAVITY * seconds * seconds;
        velocityY += GameConstants.GRAVITY * seconds;
        double nextX = x + (velocityX + knockbackX) * seconds;
        if (arena.sidePassage().isPresent()) {
            SidePassage passage = arena.sidePassage().orElseThrow();
            // Check the complete swept body before clamp. Only intentional outward movement can cross.
            boolean walkingOnSupport = grounded && !input.jumpRequested()
                    && Math.abs(previousBottom - passage.supportY()) < COLLISION_EPSILON;
            double crossingBottom = walkingOnSupport ? previousBottom
                    : Math.max(previousBottom, nextY + GameConstants.PLAYER_HEIGHT);
            boolean fitsOpening = passage.containsBody(Math.min(y, nextY), crossingBottom);
            if (fitsOpening && direction < 0 && velocityX + knockbackX < 0 && nextX < 0) {
                nextX = arena.width() - GameConstants.PLAYER_WIDTH;
            } else if (fitsOpening && direction > 0 && velocityX + knockbackX > 0
                    && nextX > arena.width() - GameConstants.PLAYER_WIDTH) {
                nextX = 0;
            }
        }
        x = clamp(nextX, 0, arena.width() - GameConstants.PLAYER_WIDTH);
        knockbackX *= Math.max(0.0, 1.0 - KNOCKBACK_DECAY_PER_SECOND * seconds);
        if (Math.abs(knockbackX) < 1.0) {
            knockbackX = 0;
        }
        grounded = false;

        if (velocityY >= 0) {
            double landingTop = Double.POSITIVE_INFINITY;
            for (Platform platform : arena.platforms()) {
                double nextBottom = nextY + GameConstants.PLAYER_HEIGHT;
                boolean crossesTop = platform.crossesTop(this, previousBottom, nextBottom);
                boolean overlapsHorizontally = x + GameConstants.PLAYER_WIDTH > platform.left()
                        && x < platform.right();
                if (crossesTop && overlapsHorizontally) {
                    landingTop = Math.min(landingTop, platform.top());
                }
            }
            if (Double.isFinite(landingTop)) {
                nextY = landingTop - GameConstants.PLAYER_HEIGHT;
                velocityY = 0;
                grounded = true;
            }
        }

        if (nextY < 0) {
            nextY = 0;
            velocityY = Math.max(0, velocityY);
        }
        double bottomBoundary = arena.height() - GameConstants.PLAYER_HEIGHT;
        if (nextY > bottomBoundary) {
            nextY = bottomBoundary;
            velocityY = 0;
            grounded = true;
        }
        y = nextY;
        if (!grounded) {
            prone = false;
        }
    }

    @Override
    public double platformX() { return x; }

    @Override
    public double platformFeetY() { return y + GameConstants.PLAYER_HEIGHT; }

    @Override
    public double platformWidth() { return GameConstants.PLAYER_WIDTH; }

    @Override
    public boolean canRidePlatform() { return grounded; }

    @Override
    public void moveWithPlatform(double dx, double dy) {
        x = Math.max(0, x + dx);
        y = Math.max(0, y + dy);
    }

    // Each effect wraps the chain in a new layer. An existing layer of the same type is removed first, so picking up
    // the same effect again refreshes its timer, while different effects (for example boost and slow) stack.

    void applySpeedBoost(double multiplier, double seconds) {
        stats = new SpeedBoostDecorator(stats.without(SpeedBoostDecorator.class), multiplier, seconds);
    }

    void applySlow(double multiplier, double seconds) {
        stats = new SlowDecorator(stats.without(SlowDecorator.class), multiplier, seconds);
    }

    void applyJumpBoost(double multiplier, double seconds) {
        stats = new JumpBoostDecorator(stats.without(JumpBoostDecorator.class), multiplier, seconds);
    }

    void applyShield(double seconds) {
        stats = new ShieldDecorator(stats.without(ShieldDecorator.class), seconds);
    }

    CharacterStats stats() {
        return stats;
    }

    /** Single damage entry point: the request travels through the damage chain. */
    public boolean takeDamage(double damage) {
        return DamageChain.apply(DAMAGE_CHAIN, this, damage);
    }

    /** False, jei streso reikšmė nepasikeitė. */
    boolean addStress(double amount) {
        double nextStress = NPCGeometry.finite(stressLevel + amount, "stressLevel");
        if (nextStress == stressLevel) {
            return false;
        }
        stressLevel = nextStress;
        return true;
    }

    void loseHealth(int amount) {
        health -= amount;
    }

    void respawnIfDead() {
        if (health <= 0) {
            respawn();
        }
    }

    boolean shielded() {
        return stats.shielded();
    }

     /** Replaces any previous knockback; velocityY is set directly so a negative value launches upward. */
    void applyImpulse(double impulseX, double impulseY) {
        knockbackX = impulseX;
        velocityY = impulseY;
        grounded = false;
        prone = false;
    }

    /** Starts the cooldown and returns true only if the attack type is ready. */
    boolean tryUseCooldown(AttackType type) {
        if (prone) {
            return false;
        }
        if (type == AttackType.RANGED) {
            if (rangedCooldownRemaining > 0) {
                return false;
            }
            rangedCooldownRemaining = GameConstants.RANGED_COOLDOWN_SECONDS;
        } else {
            if (meleeCooldownRemaining > 0) {
                return false;
            }
            meleeCooldownRemaining = GameConstants.MELEE_COOLDOWN_SECONDS;
        }
        return true;
    }

    void recordAttackStart(Attack attack, AttackType type) {
        lastAttack = new GameCharacterState.AttackStart(attack.id(), type, attack.direction());
    }

    void setTrainingStat(TrainingStat stat, int percent) {
        switch (stat) {
            case HEALTH -> {
                maxHealth = CharacterBuild.healthAtPercent(percent);
                health = maxHealth;
            }
            case SPEED -> speedMultiplier = percent / 100.0;
            case JUMP -> jumpHeightMultiplier = percent / 100.0;
        }
    }

    void resetTraining() {
        restoreBuild();
        stressLevel = 0;
        respawn();
    }

    private void restoreBuild() {
        maxHealth = build.maxHealth();
        speedMultiplier = build.speedMultiplier();
        jumpHeightMultiplier = build.jumpHeightMultiplier();
    }

    private void respawn() {
        respawnSequence++;
        prone = false;
        lastAttack = null;
        health = maxHealth;
        x = spawn.x();
        y = spawn.y();
        velocityX = 0;
        velocityY = 0;
        knockbackX = 0;
        grounded = true;
        stats = BaseStats.INSTANCE;
        slowRemaining = 0;
    }

    void applyProjectileSlow() {
        if (!shielded()) {
            slowRemaining = GameConstants.PROJECTILE_SLOW_SECONDS;
        }
    }

    boolean overlaps(Position point, double radius) {
        Objects.requireNonNull(point, "point");
        double closestX = clamp(point.x(), x, x + GameConstants.PLAYER_WIDTH);
        double closestY = clamp(point.y(), y, y + GameConstants.PLAYER_HEIGHT);
        double dx = point.x() - closestX;
        double dy = point.y() - closestY;
        return (dx * dx + dy * dy) <= radius * radius;
    }

    boolean overlapsRect(double left, double top, double width, double height) {
        return x < left + width && x + GameConstants.PLAYER_WIDTH > left
            && y < top + height && y + GameConstants.PLAYER_HEIGHT > top;
    }

    private void decayCooldowns(double seconds) {
        rangedCooldownRemaining = Math.max(0, rangedCooldownRemaining - seconds);
        meleeCooldownRemaining = Math.max(0, meleeCooldownRemaining - seconds);
    }

    GameCharacterState state() {
        return new GameCharacterState(player.id(), slot, player.nickname(), x, y,
                velocityX, velocityY, grounded, stats.shielded(), health, maxHealth, stressLevel,
                characterType, slowRemaining > 0, prone, lastAttack);
    }

    public boolean isProne() { return prone; }

    public void setProne(boolean requested) {
        boolean next = requested && grounded;
        if (next && !prone) {
            proneSequence++;
        }
        prone = next;
    }

    long respawnSequence() { return respawnSequence; }

    @Override
    public long targetLifetime() { return respawnSequence; }
    long proneSequence() { return proneSequence; }

    @Override
    public boolean canBeTargetedBy(GameCharacter source) { return this != source && !prone; }

    @Override
    public Position aimPoint() {
        return new Position(x + GameConstants.PLAYER_WIDTH / 2, y + GameConstants.PLAYER_HEIGHT / 2);
    }

    @Override
    public void receiveHit(List<AttackEffect> effects, int direction) {
        if (!shielded()) {
            effects.forEach(effect -> effect.applyTo(this, direction));
        }
    }

    UUID id() {
        return id;
    }

    UUID playerId() {
        return player.id();
    }

    int facing() {
        return facing;
    }

    double x() {
        return x;
    }

    double y() {
        return y;
    }
    
    CharacterType characterType() {
        return characterType;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
