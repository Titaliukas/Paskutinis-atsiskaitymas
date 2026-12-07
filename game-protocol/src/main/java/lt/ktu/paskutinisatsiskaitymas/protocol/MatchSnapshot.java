package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Presentation fields for the current match, independent of the simulation. */
public record MatchSnapshot(Phase phase, double remainingSeconds, int waveNumber, List<SpawnPoint> upcomingSpawns,
        List<Participant> eliminations, Outcome outcome, long round) {
    public enum Phase { STARTING, COUNTDOWN, NPC_WAVE, COOLDOWN, WAVE_WARNING, FINISHED, POST_MATCH_STATS, TRAINING }

    public MatchSnapshot(Phase phase, double remainingSeconds, int waveNumber, List<SpawnPoint> upcomingSpawns,
            List<Participant> eliminations, Outcome outcome) {
        this(phase, remainingSeconds, waveNumber, upcomingSpawns, eliminations, outcome, 0);
    }

    public MatchSnapshot {
        Objects.requireNonNull(phase, "phase");
        WireNumbers.finite(remainingSeconds, "remainingSeconds");
        upcomingSpawns = List.copyOf(upcomingSpawns);
        eliminations = List.copyOf(eliminations);
        boolean timed = switch (phase) {
            case STARTING, COUNTDOWN, COOLDOWN, WAVE_WARNING, FINISHED -> true;
            default -> false;
        };
        boolean hasResult = phase == Phase.FINISHED || phase == Phase.POST_MATCH_STATS;
        if ((timed ? remainingSeconds <= 0 : remainingSeconds != 0) || waveNumber < 0 || round < 0
                || hasResult != (outcome != null)
                || phase != Phase.WAVE_WARNING && !upcomingSpawns.isEmpty()
                || eliminations.size() > 4 || eliminations.stream().map(Participant::playerId).distinct().count()
                        != eliminations.size()) {
            throw new IllegalArgumentException("Invalid match snapshot");
        }
        if (outcome != null && outcome.winner() != null && eliminations.stream().anyMatch(
                player -> player.playerId().equals(outcome.winner().playerId()))) {
            throw new IllegalArgumentException("An eliminated player cannot be the winner");
        }
    }

    public record SpawnPoint(double x, double y) {
        public SpawnPoint {
            WireNumbers.finite(x, "x");
            WireNumbers.finite(y, "y");
        }
    }

    public record Participant(UUID playerId, String nickname) {
        public Participant {
            Objects.requireNonNull(playerId, "playerId");
            nickname = WireText.require(nickname, "nickname", 32);
        }
    }

    /** A present outcome with a null winner denotes a finished match without a winner. */
    public record Outcome(Participant winner) { }
}
