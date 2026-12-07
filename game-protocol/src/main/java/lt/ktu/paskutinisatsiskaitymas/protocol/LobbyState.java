package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record LobbyState(String code, UUID hostId, Phase phase, List<LobbyMember> members, ArenaId arenaType,
        List<UUID> readyGuests)
        implements Message {
    public enum Phase { WAITING, RUNNING }

    public LobbyState(String code, UUID hostId, Phase phase, List<LobbyMember> members) {
        this(code, hostId, phase, members, ArenaId.COMBAT);
    }

    public LobbyState(String code, UUID hostId, Phase phase, List<LobbyMember> members, ArenaId arenaType) {
        this(code, hostId, phase, members, arenaType, List.of());
    }

    public LobbyState {
        code = LobbyCode.normalize(code);
        Objects.requireNonNull(hostId, "hostId");
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(arenaType, "arenaType");
        members = List.copyOf(members);
        if (members.isEmpty() || members.size() > 4
                || phase == Phase.RUNNING && members.stream().anyMatch(member -> member.character() == null)
                || members.stream().noneMatch(member -> member.playerId().equals(hostId))
                || members.stream().map(LobbyMember::playerId).distinct().count() != members.size()
                || members.stream().map(LobbyMember::slot).distinct().count() != members.size()) {
            throw new IllegalArgumentException("Invalid lobby roster");
        }
        readyGuests = List.copyOf(readyGuests);
        if (!readyGuests.isEmpty() && (phase != Phase.RUNNING || arenaType != ArenaId.COMBAT
                || readyGuests.contains(hostId) || readyGuests.stream().distinct().count() != readyGuests.size()
                || !members.stream().map(LobbyMember::playerId).toList().containsAll(readyGuests))) {
            throw new IllegalArgumentException("Only distinct Combat guests can be ready for a rematch");
        }
    }
}
