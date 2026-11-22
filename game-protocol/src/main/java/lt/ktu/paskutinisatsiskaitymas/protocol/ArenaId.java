package lt.ktu.paskutinisatsiskaitymas.protocol;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Arena identifiers shared by room creation, room listings, and snapshots. */
public enum ArenaId {
    COMBAT("combat"), TRAINING("training");

    private final String id;

    ArenaId(String id) {
        this.id = id;
    }

    @JsonValue
    public String id() {
        return id;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ArenaId fromId(String id) {
        for (ArenaId arena : values()) {
            if (arena.id.equals(id)) {
                return arena;
            }
        }
        throw new IllegalArgumentException("arenaType must be combat or training");
    }
}
