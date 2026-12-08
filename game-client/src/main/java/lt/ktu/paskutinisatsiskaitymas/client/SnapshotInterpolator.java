package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.NPCSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlatformSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ProjectileSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;

/**
 * Presentation-only smoothing between authoritative snapshots. When a newer snapshot arrives, positions ease from
 * what was on screen to the new snapshot over the measured arrival gap, so movement no longer steps at the snapshot
 * rate. Everything except positions comes from the newest snapshot; the server stays authoritative.
 */
final class SnapshotInterpolator {
    /** Snapshots closer together than this arrived in a burst; show the newest one at once. */
    static final long MIN_GAP_NANOS = 5_000_000L;
    /** After a longer stall, easing would only add delay; show the newest one at once. */
    static final long MAX_GAP_NANOS = 250_000_000L;
    private static final long MAX_DURATION_NANOS = 100_000_000L;
    /** Larger jumps are respawns or side-passage wraps and are not eased. */
    private static final double MAX_EASED_DISTANCE = 150.0;

    private WorldSnapshot from;
    private WorldSnapshot latest;
    private long latestArrivalNanos;
    private long durationNanos;

    void accept(WorldSnapshot snapshot, long nowNanos) {
        long gap = nowNanos - latestArrivalNanos;
        if (latest != null && snapshot.tick() > latest.tick() && gap >= MIN_GAP_NANOS && gap <= MAX_GAP_NANOS) {
            from = sample(nowNanos);
            durationNanos = Math.min(gap, MAX_DURATION_NANOS);
        } else {
            from = null;
            durationNanos = 0;
        }
        latest = snapshot;
        latestArrivalNanos = nowNanos;
    }

    boolean animating(long nowNanos) {
        return from != null && nowNanos - latestArrivalNanos < durationNanos;
    }

    void clear() {
        from = null;
        latest = null;
        durationNanos = 0;
    }

    /** The world to draw at {@code nowNanos}; null before the first snapshot. */
    WorldSnapshot sample(long nowNanos) {
        if (!animating(nowNanos)) {
            return latest;
        }
        double alpha = Math.max(0.0, (double) (nowNanos - latestArrivalNanos) / durationNanos);
        ArenaSnapshot arena = latest.arena();
        return new WorldSnapshot(latest.tick(),
                new ArenaSnapshot(arena.arenaType(), arena.width(), arena.height(),
                        platforms(from.arena().platforms(), arena.platforms(), alpha), arena.sidePassage()),
                eased(from.players(), latest.players(), PlayerSnapshot::playerId, (old, now) -> {
                    double[] p = position(old.x(), old.y(), now.x(), now.y(), alpha);
                    return new PlayerSnapshot(now.playerId(), now.slot(), now.nickname(), p[0], p[1], now.width(),
                            now.height(), now.grounded(), now.shielded(), now.velocityX(), now.health(),
                            now.maxHealth(), now.stressLevel(), now.character(), now.slowed(), now.prone(),
                            now.lastAttack());
                }),
                latest.items(),
                eased(from.npcs(), latest.npcs(), NPCSnapshot::id, (old, now) -> {
                    double[] p = position(old.x(), old.y(), now.x(), now.y(), alpha);
                    return new NPCSnapshot(now.id(), p[0], p[1], now.width(), now.height(), now.activity(),
                            now.facingRight(), now.attackAttemptSequence(), now.stunned(), now.alive());
                }),
                eased(from.attacks(), latest.attacks(), AttackSnapshot::id, (old, now) -> {
                    double[] p = position(old.x(), old.y(), now.x(), now.y(), alpha);
                    return new AttackSnapshot(now.id(), now.sourceId(), now.type(), now.direction(), p[0], p[1],
                            now.width(), now.height());
                }),
                eased(from.projectiles(), latest.projectiles(), ProjectileSnapshot::id, (old, now) -> {
                    double[] p = position(old.x(), old.y(), now.x(), now.y(), alpha);
                    return new ProjectileSnapshot(now.id(), now.sourceNPCId(), now.projectileType(), p[0], p[1],
                            now.radius(), now.velocityX(), now.velocityY(), now.returning());
                }),
                latest.examinators(), latest.match());
    }

    private interface Blend<T> {
        T apply(T old, T now);
    }

    private static <T, K> List<T> eased(List<T> old, List<T> now, Function<T, K> key, Blend<T> blend) {
        Map<K, T> previous = new HashMap<>();
        old.forEach(entity -> previous.put(key.apply(entity), entity));
        List<T> result = new ArrayList<>(now.size());
        for (T entity : now) {
            T before = previous.get(key.apply(entity));
            result.add(before == null ? entity : blend.apply(before, entity));
        }
        return result;
    }

    /** Platforms have no identity on the wire; ease them only when the list keeps its shape. */
    private static List<PlatformSnapshot> platforms(List<PlatformSnapshot> old, List<PlatformSnapshot> now,
            double alpha) {
        if (old.size() != now.size()) {
            return now;
        }
        List<PlatformSnapshot> result = new ArrayList<>(now.size());
        for (int i = 0; i < now.size(); i++) {
            PlatformSnapshot before = old.get(i);
            PlatformSnapshot after = now.get(i);
            if (before.width() != after.width() || before.height() != after.height()
                    || !Objects.equals(before.kind(), after.kind())) {
                return now;
            }
            double[] p = position(before.x(), before.y(), after.x(), after.y(), alpha);
            result.add(new PlatformSnapshot(p[0], p[1], after.width(), after.height(), after.kind()));
        }
        return result;
    }

    private static double[] position(double oldX, double oldY, double x, double y, double alpha) {
        if (Math.abs(x - oldX) > MAX_EASED_DISTANCE || Math.abs(y - oldY) > MAX_EASED_DISTANCE) {
            return new double[] {x, y};
        }
        return new double[] {oldX + (x - oldX) * alpha, oldY + (y - oldY) * alpha};
    }
}
