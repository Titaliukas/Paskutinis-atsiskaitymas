package lt.ktu.paskutinisatsiskaitymas.client;

import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.StatAllocation;
import java.util.Objects;

/** Memento originator for the local character choice before confirming a build. */
final class CharacterSelection {
    private String selectedCharacter = SelectCharacter.DEFAULT_CHARACTER;
    private StatAllocation stats = StatAllocation.DEFAULT;

    /** Wide Memento interface: private, so no class except this originator can read the saved state. */
    private static final class Snapshot implements SelectionMemento {
        private final CharacterSelection owner;
        private final String character;
        private final StatAllocation stats;

        private Snapshot(CharacterSelection owner, String character, StatAllocation stats) {
            this.owner = owner;
            this.character = character;
            this.stats = stats;
        }
    }

    String selectedCharacter() {
        return selectedCharacter;
    }

    void select(String character) {
        validateCharacter(character);
        selectedCharacter = character;
        stats = StatAllocation.DEFAULT;
    }

    StatAllocation stats() {
        return stats;
    }

    SelectionMemento save() {
        return new Snapshot(this, selectedCharacter, stats);
    }

    void restore(SelectionMemento memento) {
        Objects.requireNonNull(memento, "memento");
        if (!(memento instanceof Snapshot snapshot) || snapshot.owner != this) {
            throw new IllegalArgumentException("Memento was not created by this selection");
        }
        selectedCharacter = snapshot.character;
        stats = snapshot.stats;
    }

    void changeStat(SelectableStat stat, int value) {
        StatAllocation changed = Objects.requireNonNull(stat, "stat").withValue(stats, value);
        validateStats(changed);
        stats = changed;
    }

    static void validateStats(StatAllocation stats) {
        Objects.requireNonNull(stats, "stats");
        for (SelectableStat stat : SelectableStat.values()) {
            int value = stat.value(stats);
            if (value < 50 || value > 150 || value % 5 != 0) {
                throw new IllegalArgumentException("Each stat must be 50â€“150 in steps of 5");
            }
        }
        if (remainingPoints(stats) < 0) {
            throw new IllegalArgumentException("Stats exceed the 300-point budget");
        }
    }

    static int remainingPoints(StatAllocation stats) {
        return 300 - stats.healthPercent() - stats.speedPercent() - stats.jumpHeightPercent();
    }

    private static void validateCharacter(String character) {
        if (character == null || !SelectCharacter.CHARACTERS.contains(character)) {
            throw new IllegalArgumentException("Unknown character");
        }
    }
}
