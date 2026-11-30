package lt.ktu.paskutinisatsiskaitymas.client;

import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;

/** Display option for the room browser and room header. */
record ArenaChoice(ArenaId id) {
    static String label(ArenaId id) {
        return switch (id) {
            case COMBAT -> "Combat";
            case TRAINING -> "Training";
        };
    }

    @Override
    public String toString() {
        return id == null ? "Any arena" : label(id);
    }
}
