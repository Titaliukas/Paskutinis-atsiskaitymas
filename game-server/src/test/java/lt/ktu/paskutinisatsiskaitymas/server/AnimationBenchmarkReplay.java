package lt.ktu.paskutinisatsiskaitymas.server;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.application.InputCommand;
import lt.ktu.paskutinisatsiskaitymas.application.JoinPlayerCommand;
import lt.ktu.paskutinisatsiskaitymas.application.MatchController;
import lt.ktu.paskutinisatsiskaitymas.domain.CharacterType;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackStartSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.JsonMessageCodec;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;

/** Runs the authoritative Training simulation with a repeatable, five-second four-player input script. */
public final class AnimationBenchmarkReplay {
    private static final String[] NAMES = {"Asta", "Jonas", "Milda", "Tomas"};
    private static final CharacterType[] ROSTER = {
        CharacterType.GOGIS, CharacterType.GOGIS, CharacterType.PATASIJUS, CharacterType.VACIJUS
    };

    private AnimationBenchmarkReplay() { }

    public static void main(String[] args) throws Exception {
        var match = new MatchController(new GameSession(new UUID(0, 0), ArenaSelection.create(ArenaId.TRAINING)));
        for (int slot = 0; slot < ROSTER.length; slot++) {
            match.handle(new JoinPlayerCommand(id(slot), slot, NAMES[slot], ROSTER[slot]));
        }
        var codec = new JsonMessageCodec();
        Map<UUID, UUID> stableAttackIds = new HashMap<>();
        try (var writer = Files.newBufferedWriter(Path.of(args[0]))) {
            for (int tick = 0; tick < 300; tick++) {
                for (int slot = 0; slot < ROSTER.length; slot++) {
                    int localTick = tick - slot * 4;
                    boolean moving = localTick >= 26 && localTick < 52 || localTick >= 232 && localTick < 257;
                    boolean left = slot % 2 == 1;
                    match.handle(new InputCommand(id(slot), tick, moving && left, moving && !left,
                            localTick == 62, localTick == 196, localTick == 171, false,
                            localTick >= 120 && localTick < 151));
                }
                match.advance(GameConstants.TICK_SECONDS);
                if (tick % 2 == 0) {
                    var snapshot = SnapshotMapper.map(tick, match);
                    writer.write(codec.encode(stableIds(snapshot, stableAttackIds)));
                    writer.newLine();
                }
            }
        }
    }

    private static UUID id(int slot) {
        return new UUID(0, slot + 1);
    }

    private static WorldSnapshot stableIds(WorldSnapshot snapshot, Map<UUID, UUID> ids) {
        var players = snapshot.players().stream().map(p -> {
            var attack = p.lastAttack();
            if (attack == null) {
                return p;
            }
            return new PlayerSnapshot(p.playerId(), p.slot(), p.nickname(), p.x(), p.y(), p.width(), p.height(),
                    p.grounded(), p.shielded(), p.velocityX(), p.health(), p.maxHealth(), p.stressLevel(),
                    p.character(), p.slowed(), p.prone(),
                    new AttackStartSnapshot(stableId(ids, attack.id()), attack.attackType(), attack.direction()));
        }).toList();
        var attacks = snapshot.attacks().stream().map(a -> new AttackSnapshot(stableId(ids, a.id()), a.sourceId(),
                a.type(), a.direction(), a.x(), a.y(), a.width(), a.height())).toList();
        return new WorldSnapshot(snapshot.tick(), snapshot.arena(), players, snapshot.items(), snapshot.npcs(),
                attacks, snapshot.projectiles(), snapshot.examinators(), snapshot.match());
    }

    private static UUID stableId(Map<UUID, UUID> ids, UUID original) {
        return ids.computeIfAbsent(original, ignored -> new UUID(1, ids.size() + 1));
    }
}
