package lt.ktu.paskutinisatsiskaitymas.protocol;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/** Creates a waiting room and reserves the host's slot. An omitted or null arena selects Combat. */
@JsonDeserialize(builder = CreateLobby.Decoder.class)
public record CreateLobby(String nickname, ArenaId arenaType) implements Message {
    public CreateLobby(String nickname) {
        this(nickname, null);
    }

    public CreateLobby {
        nickname = WireText.require(nickname, "nickname", 32);
    }

    // Keep the optional arena local to this request while the codec checks required record fields elsewhere.
    static final class Decoder {
        @JsonProperty("nickname")
        private String nickname;
        @JsonProperty("arenaType")
        private ArenaId arenaType;

        public CreateLobby build() {
            return new CreateLobby(nickname, arenaType);
        }
    }
}
