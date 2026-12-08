package lt.ktu.paskutinisatsiskaitymas.server;

import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.application.MatchController;
import lt.ktu.paskutinisatsiskaitymas.application.MatchPhase;
import lt.ktu.paskutinisatsiskaitymas.domain.GameCharacterState;
import lt.ktu.paskutinisatsiskaitymas.domain.Player;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.SidePassageSnapshot;
import java.util.Locale;
import java.util.List;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackStartSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlatformSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ExaminatorSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ExaminatorShotSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ItemSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.NPCSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ProjectileSnapshot;

/** Maps loop-owned domain state into detached transport DTOs. */
final class SnapshotMapper {
    private SnapshotMapper() { }

    static WorldSnapshot map(long tick, MatchController match) {
        var session = match.session();
        ArenaSnapshot arena = new ArenaSnapshot(session.arena().type().id(), session.arena().width(), session.arena().height(),
                session.arena().platforms().stream()
                        .map(platform -> new PlatformSnapshot(platform.position().x(), platform.position().y(),
                                platform.width(), platform.height(), platform.kind().name().toLowerCase(Locale.ROOT)))
                        .toList(), session.arena().sidePassage()
                        .map(p -> new SidePassageSnapshot(p.openingTop(), p.supportY())).orElse(null));
        var players = session.characters().stream()
                .map(character -> new PlayerSnapshot(character.playerId(), character.slot(), character.nickname(),
                        character.x(), character.y(), GameConstants.PLAYER_WIDTH,
                        GameConstants.PLAYER_HEIGHT, character.grounded(), character.shielded(),
                        character.velocityX(), character.health(), character.maxHealth(),
                        character.stressLevel(), character.characterType().name(), character.slowed(), character.prone(),
                        attackStart(character.lastAttack())))
                .toList();
        var items = session.activeItems().stream()
                .map(item -> new ItemSnapshot(item.id(), item.type().name(),
                        item.position().x(), item.position().y()))
                .toList();
        var npcs = session.npcs().stream().map(view -> {
            var state = view.state();
            return new NPCSnapshot(state.id(), state.preciseX(), state.preciseY(), state.width(), state.height(),
                    view.activity().name(), state.facingRight(), state.attackAttemptSequence(), state.stunned(),
                    state.alive());
        }).toList();
        var attacks = session.activeAttacks().stream()
                .map(attack -> new AttackSnapshot(attack.id(), attack.sourceId(), attack.type().name(), attack.direction(),
                        attack.x(), attack.y(), attack.width(), attack.height()))
                .toList();
        var projectiles = session.projectiles().stream().map(state -> new ProjectileSnapshot(state.id(),
                state.sourceNPCId(), state.type().name(), state.position().x(), state.position().y(),
                GameConstants.NPC_PROJECTILE_RADIUS, state.velocityX(), state.velocityY(), state.returning())).toList();
        var examinators = session.examinators().stream().map(state -> new ExaminatorSnapshot(state.ownerId(),
                state.position().x(), state.position().y(), state.phase(), state.cooldownRemaining(),
                state.phaseRemaining(), state.simulationTime(), state.shotSequence(), state.emitter().x(), state.emitter().y(),
                state.aim().x(), state.aim().y(), state.shots().stream().map(shot -> new ExaminatorShotSnapshot(
                        shot.sequence(), shot.origin().x(), shot.origin().y(), shot.endpoint().x(), shot.endpoint().y(),
                        shot.remainingSeconds())).toList())).toList();
        List<MatchSnapshot.SpawnPoint> upcomingSpawns = match.phase() == MatchPhase.WAVE_WARNING
                ? session.arena().npcSpawns().stream().map(spawn -> new MatchSnapshot.SpawnPoint(
                        spawn.position().x(), spawn.position().y())).toList()
                : List.of();
        var result = match.result();
        MatchSnapshot.Outcome outcome = result == null ? null
                : new MatchSnapshot.Outcome(result.winner() == null ? null : participant(result.winner()));
        var state = new MatchSnapshot(MatchSnapshot.Phase.valueOf(match.phase().name()), match.remainingPhaseSeconds(),
                match.waveNumber(), upcomingSpawns, match.eliminatedPlayers().stream().map(SnapshotMapper::participant)
                        .toList(), outcome, match.round());
        return new WorldSnapshot(tick, arena, players, items, npcs, attacks, projectiles, examinators, state);
    }

    private static AttackStartSnapshot attackStart(GameCharacterState.AttackStart attack) {
        return attack == null ? null : new AttackStartSnapshot(attack.id(), attack.type().name(), attack.direction());
    }

    private static MatchSnapshot.Participant participant(Player player) {
        return new MatchSnapshot.Participant(player.id(), player.nickname());
    }
}
