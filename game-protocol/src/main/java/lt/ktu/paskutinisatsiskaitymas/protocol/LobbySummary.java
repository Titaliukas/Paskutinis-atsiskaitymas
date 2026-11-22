package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.Objects;

public record LobbySummary(String code, String hostNickname, int playerCount, ArenaId arenaType) {
    public LobbySummary(String code, String hostNickname, int playerCount) {
        this(code, hostNickname, playerCount, ArenaId.COMBAT);
    }

    public LobbySummary {
        code = LobbyCode.normalize(code);
        hostNickname = WireText.require(hostNickname, "hostNickname", 32);
        Objects.requireNonNull(arenaType, "arenaType");
        if (playerCount < 1 || playerCount >= 4) {
            throw new IllegalArgumentException("An open room must have one to three players");
        }
    }
}
