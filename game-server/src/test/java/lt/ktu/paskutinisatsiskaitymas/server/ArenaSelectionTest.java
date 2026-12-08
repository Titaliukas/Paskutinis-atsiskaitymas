package lt.ktu.paskutinisatsiskaitymas.server;

import java.util.Map;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.application.JoinPlayerCommand;
import lt.ktu.paskutinisatsiskaitymas.application.MatchController;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaType;
import lt.ktu.paskutinisatsiskaitymas.domain.AttackType;
import lt.ktu.paskutinisatsiskaitymas.domain.CharacterType;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.domain.MovementInput;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.JsonMessageCodec;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArenaSelectionTest {
    @Test
    void confirmsAShotEvenWhenItLeavesTheArenaBeforeTheNextSnapshot() {
        var session = new GameSession(UUID.randomUUID(), ArenaSelection.create(ArenaId.TRAINING));
        var match = new MatchController(session);
        var owner = UUID.randomUUID();
        match.handle(new JoinPlayerCommand(owner, 0, "Training player", CharacterType.GOGIS));
        session.advance(Map.of(owner, new MovementInput(true, false, false)), 1.0);
        assertEquals(0.0, session.characters().getFirst().x());

        assertNull(SnapshotMapper.map(0, match).players().getFirst().lastAttack());
        session.startAttack(owner, AttackType.RANGED);
        session.advance(Map.of(), GameConstants.TICK_SECONDS);
        var snapshot = SnapshotMapper.map(2, match);
        assertTrue(snapshot.attacks().isEmpty());
        assertNotNull(snapshot.players().getFirst().lastAttack());
        assertEquals("RANGED", snapshot.players().getFirst().lastAttack().attackType());
        assertEquals(-1, snapshot.players().getFirst().lastAttack().direction());
        session.startAttack(owner, AttackType.RANGED);
        assertEquals(snapshot.players().getFirst().lastAttack(), SnapshotMapper.map(4, match).players().getFirst().lastAttack());
    }

    @Test
    void movingGeometrySurvivesJSONAndEarlierSnapshotsRemainDetached() throws Exception {
        var codec = new JsonMessageCodec();
        for (ArenaId type : ArenaId.values()) {
            MatchController match = runningMatch(type);
            var before = SnapshotMapper.map(0, match);
            for (int tick = 0; tick < GameConstants.TICK_RATE / 2; tick++) {
                match.advance(GameConstants.TICK_SECONDS);
            }
            var after = SnapshotMapper.map(1, match);
            int horizontalIndex = type == ArenaId.COMBAT ? 4 : 1;
            var horizontalBefore = before.arena().platforms().get(horizontalIndex);
            var horizontalAfter = after.arena().platforms().get(horizontalIndex);
            var verticalBefore = before.arena().platforms().get(horizontalIndex + 1);
            var verticalAfter = after.arena().platforms().get(horizontalIndex + 1);
            assertEquals(30, horizontalAfter.x() - horizontalBefore.x(), 1e-6);
            assertEquals(horizontalBefore.y(), horizontalAfter.y());
            assertEquals(-20, verticalAfter.y() - verticalBefore.y(), 1e-6);
            assertEquals(verticalBefore.x(), verticalAfter.x());
            assertEquals("service", horizontalAfter.kind());
            assertEquals(before, codec.decode(codec.encode(before)));
            assertEquals(after, codec.decode(codec.encode(after)));
            assertEquals(before.arena().platforms().subList(0, horizontalIndex),
                    after.arena().platforms().subList(0, horizontalIndex));
        }
    }

    @Test
    void defaultsToCombatAndBuildsBothExplicitChoices() {
        assertEquals(ArenaType.COMBAT, ArenaSelection.create(null).type());
        assertEquals(ArenaType.COMBAT, ArenaSelection.create(ArenaId.COMBAT).type());
        assertEquals(ArenaType.TRAINING, ArenaSelection.create(ArenaId.TRAINING).type());
    }

    @Test
    void mapsBothRealArenaIdentitiesGeometrySpawnsAndNPCsThroughJSON() throws Exception {
        var codec = new JsonMessageCodec();
        for (ArenaId type : ArenaId.values()) {
            MatchController match = runningMatch(type);
            GameSession session = match.session();
            var snapshot = SnapshotMapper.map(0, match);
            assertEquals(type.id(), snapshot.arena().arenaType());
            assertEquals(session.arena().platforms().size(), snapshot.arena().platforms().size());
            assertEquals(session.arena().npcSpawns().size(), snapshot.npcs().size());
            assertEquals(4, snapshot.players().size());
            if (type == ArenaId.COMBAT) {
                var passage = snapshot.arena().sidePassage();
                assertNotNull(passage);
                assertEquals(session.arena().sidePassage().orElseThrow().openingTop(), passage.openingTop());
                assertEquals(session.arena().groundY(), passage.supportY());
                assertEquals("service", snapshot.arena().platforms().get(2).kind());
            } else {
                assertNull(snapshot.arena().sidePassage());
            }
            assertEquals(snapshot, codec.decode(codec.encode(snapshot)));
        }
    }

    @Test
    void warningSnapshotContainsExactlyTheAuthoritativeSpawnCoordinates() throws Exception {
        MatchController match = runningMatch(ArenaId.COMBAT);
        var session = match.session();
        session.npcControllerIds().forEach(session::removeNPC);
        match.advance(GameConstants.TICK_SECONDS);
        for (int tick = 0; tick < 5 * GameConstants.TICK_RATE; tick++) {
            match.advance(GameConstants.TICK_SECONDS);
        }
        var snapshot = SnapshotMapper.map(601, match);
        assertEquals(MatchSnapshot.Phase.WAVE_WARNING, snapshot.match().phase());
        assertEquals(2, snapshot.match().remainingSeconds());
        assertEquals(1, snapshot.match().waveNumber());
        assertTrue(snapshot.npcs().isEmpty());
        assertEquals(session.arena().npcSpawns().stream().map(spawn -> new MatchSnapshot.SpawnPoint(
                spawn.position().x(), spawn.position().y())).toList(), snapshot.match().upcomingSpawns());
        var codec = new JsonMessageCodec();
        assertEquals(snapshot, codec.decode(codec.encode(snapshot)));
    }

    private static MatchController runningMatch(ArenaId type) {
        var match = new MatchController(GameSession.awaitingNpcWave(UUID.randomUUID(), ArenaSelection.create(type)));
        for (int slot = 0; slot < 4; slot++) {
            match.handle(new JoinPlayerCommand(UUID.randomUUID(), slot, "Player " + slot, CharacterType.values()[slot]));
        }
        if (type == ArenaId.COMBAT) {
            for (int tick = 0; tick < 5 * GameConstants.TICK_RATE; tick++) {
                match.advance(GameConstants.TICK_SECONDS);
            }
        }
        return match;
    }
}
