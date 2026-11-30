package lt.ktu.paskutinisatsiskaitymas.protocol;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/** Requests open rooms after a code, optionally matching an arena and an exact number of free slots. */
@JsonDeserialize(builder = ListLobbies.Decoder.class)
public record ListLobbies(String afterCode,
                          @JsonInclude(JsonInclude.Include.NON_NULL) ArenaId arenaType,
                          @JsonInclude(JsonInclude.Include.NON_NULL) Integer freeSlots) implements Message {
    public ListLobbies(String afterCode) {
        this(afterCode, null, null);
    }

    public ListLobbies {
        if (afterCode != null) {
            afterCode = LobbyCode.normalize(afterCode);
        }
        if (freeSlots != null && (freeSlots < 1 || freeSlots > 3)) {
            throw new IllegalArgumentException("freeSlots must be between 1 and 3");
        }
    }

    static final class Decoder {
        private final String afterCode;
        @JsonProperty("arenaType")
        private ArenaId arenaType;
        @JsonProperty("freeSlots")
        private Integer freeSlots;

        @JsonCreator
        Decoder(@JsonProperty(value = "afterCode", required = true) String afterCode) {
            this.afterCode = afterCode;
        }

        public ListLobbies build() {
            return new ListLobbies(afterCode, arenaType, freeSlots);
        }
    }
}
