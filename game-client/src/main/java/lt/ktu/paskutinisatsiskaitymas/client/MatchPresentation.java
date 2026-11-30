package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot.Phase;

/** EDT-owned playback of one-shot banners, using server wave and participant identities. */
final class MatchPresentation {
    private static final long SECOND = 1_000_000_000L;
    private final Queue<TimedBanner> pending = new ArrayDeque<>();
    private final Set<UUID> seenEliminations = new HashSet<>();
    private int observedWave = -1;
    private TimedBanner current;
    private long expiresAt;

    void accept(MatchSnapshot match, long now) {
        if (match.phase() == Phase.FINISHED || match.phase() == Phase.TRAINING) {
            current = null;
            pending.clear();
            return;
        }
        if (observedWave >= 0 && match.waveNumber() > observedWave) {
            if (match.waveNumber() == 1) {
                pending.add(new TimedBanner(new Banner(StateArt.FIGHT), SECOND));
            }
            pending.add(new TimedBanner(new Banner(StateArt.WAVE_START, Integer.toString(match.waveNumber())), SECOND));
        }
        observedWave = Math.max(observedWave, match.waveNumber());
        for (var eliminated : match.eliminations()) {
            if (seenEliminations.add(eliminated.playerId())) {
                pending.add(new TimedBanner(new Banner(StateArt.PLAYER_ELIMINATED, eliminated.nickname()), 2 * SECOND));
            }
        }
        advance(now);
    }

    void advance(long now) {
        if (current == null || now - expiresAt >= 0) {
            current = pending.poll();
            if (current != null) {
                expiresAt = now + current.duration();
            }
        }
    }

    Banner banner() { return current == null ? null : current.banner(); }

    void clear() {
        pending.clear();
        seenEliminations.clear();
        current = null;
        observedWave = -1;
    }

    record Banner(StateArt art, String text) {
        Banner(StateArt art) { this(art, null); }
    }

    private record TimedBanner(Banner banner, long duration) { }
}
