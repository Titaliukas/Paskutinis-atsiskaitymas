package lt.ktu.paskutinisatsiskaitymas.application;
import lt.ktu.paskutinisatsiskaitymas.domain.Arena;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaDirector;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaType;
import lt.ktu.paskutinisatsiskaitymas.domain.AttackType;
import lt.ktu.paskutinisatsiskaitymas.domain.CharacterType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.domain.GameEvent;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.domain.NPCSpawn;
import lt.ktu.paskutinisatsiskaitymas.domain.PlayerLeftEvent;
import lt.ktu.paskutinisatsiskaitymas.domain.Position;
import lt.ktu.paskutinisatsiskaitymas.domain.StationaryPlatform;
import lt.ktu.paskutinisatsiskaitymas.domain.TrainingArenaBuilder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MatchControllerTest {
    @Test
    void validatesCommandsAndBoundsQueue() {
        UUID playerId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new JoinPlayerCommand(playerId, 4, "Player", CharacterType.values()[0]));
        assertThrows(IllegalArgumentException.class, () -> new JoinPlayerCommand(playerId, 0, " ", CharacterType.values()[0]));
        assertThrows(IllegalArgumentException.class,
                () -> new InputCommand(playerId, -1, false, false, false));

        BoundedCommandQueue<GameCommand> queue = new BoundedCommandQueue<>(1);
        assertTrue(queue.offer(new LeavePlayerCommand(playerId)));
        assertFalse(queue.offer(new LeavePlayerCommand(UUID.randomUUID())));
        assertEquals(1, queue.size());
        assertTrue(queue.poll().isPresent());
        assertTrue(queue.poll().isEmpty());

        InputCommand input = new InputCommand(playerId, 0, false, true, false);
        LeavePlayerCommand leave = new LeavePlayerCommand(playerId);
        assertTrue(queue.offer(input));
        assertTrue(queue.offerAfterEvicting(leave, command -> command instanceof InputCommand));
        assertEquals(leave, queue.poll().orElseThrow());
    }

    @Test
    void acceptsAllFourSlotsAndRetainsTheirOwnInputs() {
        GameSession session = trainingSession();
        MatchController controller = new MatchController(session);
        for (int slot = 0; slot < 4; slot++) {
            UUID id = UUID.randomUUID();
            controller.handle(new JoinPlayerCommand(id, slot, "Player " + slot, CharacterType.values()[0]));
            controller.handle(new InputCommand(id, 0, slot % 2 == 1, slot % 2 == 0, false));
        }
        controller.advance(GameConstants.TICK_SECONDS);
        assertEquals(4, session.characters().size());
        session.characters().forEach(character -> assertEquals(
                character.slot() % 2 == 0 ? GameConstants.MOVE_SPEED : -GameConstants.MOVE_SPEED,
                character.velocityX()));
        for (int slot : new int[]{-1, 4}) {
            assertThrows(IllegalArgumentException.class, () -> new JoinPlayerCommand(UUID.randomUUID(), slot, "Player", CharacterType.values()[0]));
        }
    }

    @Test
    void ignoresStaleInputAndConsumesJumpPressOnce() {
        UUID playerId = UUID.randomUUID();
        GameSession session = trainingSession();
        MatchController controller = new MatchController(session);
        controller.handle(new JoinPlayerCommand(playerId, 0, "Player", CharacterType.values()[0]));
        double startX = session.characters().getFirst().x();

        controller.handle(new InputCommand(playerId, 2, false, true, false));
        controller.handle(new InputCommand(playerId, 1, true, false, false));
        controller.advance(GameConstants.TICK_SECONDS);
        assertTrue(session.characters().getFirst().x() > startX, "Older input must not replace newer state");

        controller.handle(new InputCommand(playerId, 3, false, false, true));
        controller.advance(GameConstants.TICK_SECONDS);
        double firstVelocity = session.characters().getFirst().velocityY();
        controller.advance(GameConstants.TICK_SECONDS);
        assertEquals(firstVelocity + GameConstants.GRAVITY * GameConstants.TICK_SECONDS,
                session.characters().getFirst().velocityY(), 0.000_001);
    }

    @Test
    void loopDrainsCommandsBeforeAdvancing() {
        UUID playerId = UUID.randomUUID();
        GameSession session = trainingSession();
        MatchController controller = new MatchController(session);
        BoundedCommandQueue<GameCommand> queue = new BoundedCommandQueue<>(8);
        AuthoritativeGameLoop loop = new AuthoritativeGameLoop(queue, controller);
        queue.offer(new JoinPlayerCommand(playerId, 0, "Player", CharacterType.values()[0]));
        queue.offer(new InputCommand(playerId, 0, false, true, false));

        loop.tick();

        assertEquals(1, loop.tickNumber());
        assertEquals(1, session.characters().size());
        assertTrue(session.characters().getFirst().x() > GameConstants.FIRST_SPAWN_X);
    }

    @Test
    void timedCombatPhasesSpawnExactlyOnceAndClearCombatEffectsBetweenWaves() {
        var match = new MatchController(GameSession.createDefault());
        var session = match.session();
        UUID host = join(match, 0);
        join(match, 1);
        assertEquals(MatchPhase.STARTING, match.phase());
        assertEquals(2, match.remainingPhaseSeconds());
        assertEquals(0, match.waveNumber());
        assertTrue(session.npcs().isEmpty());

        match.handle(new InputCommand(host, 1, false, true, true, true, true, true, false));
        double startX = session.characters().getFirst().x();
        advance(match, 2 * GameConstants.TICK_RATE - 1);
        assertEquals(MatchPhase.STARTING, match.phase());
        assertEquals(GameConstants.TICK_SECONDS, match.remainingPhaseSeconds());
        advance(match, 1);
        assertEquals(MatchPhase.COUNTDOWN, match.phase());
        for (int seconds : List.of(3, 2, 1)) {
            assertEquals(seconds, match.remainingPhaseSeconds());
            assertTrue(session.npcs().isEmpty());
            assertEquals(startX, session.characters().getFirst().x());
            advance(match, GameConstants.TICK_RATE);
        }
        assertEquals(MatchPhase.NPC_WAVE, match.phase());
        assertEquals(1, match.waveNumber());
        assertEquals(session.arena().npcSpawns().stream().map(NPCSpawn::id).toList(), session.npcControllerIds());
        assertEquals(session.arena().npcSpawns().getFirst().position().x(), session.npcs().getFirst().state().preciseX());
        match.handle(new InputCommand(host, 0, true, false, false));
        match.handle(new InputCommand(host, 2, false, true, true, true, true, true, false));
        advance(match, 1);
        assertTrue(session.characters().getFirst().x() > startX);
        assertTrue(session.characters().getFirst().grounded());
        assertTrue(session.activeAttacks().isEmpty());
        assertEquals("IDLE", session.examinators().getFirst().phase());
        assertEquals(1, match.waveNumber());

        match.handle(new InputCommand(host, 3, false, false, false));
        match.handle(new InputCommand(host, 4, false, false, false, true, true, true, false));
        advance(match, 1);
        assertFalse(session.activeAttacks().isEmpty());
        assertEquals("FLY", session.examinators().getFirst().phase());
        session.npcControllerIds().forEach(session::removeNPC);
        advance(match, 1);
        assertEquals(MatchPhase.COOLDOWN, match.phase());
        assertTrue(session.activeAttacks().isEmpty());
        assertTrue(session.projectiles().isEmpty());
        assertTrue(session.examinators().stream().allMatch(e -> e.phase().equals("IDLE") && e.shots().isEmpty()));
        assertEquals(5, match.remainingPhaseSeconds());
        double intermissionX = session.characters().getFirst().x();
        match.handle(new InputCommand(host, 5, true, false, false));
        advance(match, 1);
        assertTrue(session.characters().getFirst().x() < intermissionX);
        match.handle(new InputCommand(host, 6, false, false, false, true, true, true, false));
        advance(match, 5 * GameConstants.TICK_RATE - 2);
        assertEquals(MatchPhase.COOLDOWN, match.phase());
        advance(match, 1);
        assertEquals(MatchPhase.WAVE_WARNING, match.phase());
        assertEquals(2, match.remainingPhaseSeconds());
        assertEquals(1, match.waveNumber());
        advance(match, 2 * GameConstants.TICK_RATE - 1);
        assertTrue(session.npcs().isEmpty());
        assertEquals(MatchPhase.WAVE_WARNING, match.phase());
        advance(match, 2);
        assertEquals(MatchPhase.NPC_WAVE, match.phase());
        assertEquals(2, match.waveNumber());
        assertEquals(2, session.npcs().size());
        assertTrue(session.activeAttacks().isEmpty(), "An attack pressed in cooldown cannot fire in the new wave");
    }

    @Test
    void blockedPressesInTheCommandBacklogCannotFireAfterCountdown() {
        var match = new MatchController(GameSession.createDefault());
        var queue = new BoundedCommandQueue<GameCommand>(256);
        var loop = new AuthoritativeGameLoop(queue, match);
        UUID host = join(match, 0);
        join(match, 1);
        advance(match, 5 * GameConstants.TICK_RATE - 1);
        for (int i = 0; i < AuthoritativeGameLoop.MAX_COMMANDS_PER_TICK; i++) {
            assertTrue(queue.offer(new InputCommand(host, i, false, false, false)));
        }
        assertTrue(queue.offer(new InputCommand(host, 150, false, false, true, true, true, true, false)));
        loop.tick();
        assertEquals(MatchPhase.NPC_WAVE, match.phase());
        assertTrue(queue.offer(new InputCommand(host, 149, false, false, false)));
        assertTrue(queue.offer(new InputCommand(host, 151, false, false, true, true, true, true, false)));
        loop.tick();
        var session = match.session();
        assertTrue(session.characters().getFirst().grounded());
        assertTrue(session.activeAttacks().isEmpty());
        assertEquals("IDLE", session.examinators().getFirst().phase());

        queue.offer(new InputCommand(host, 152, false, false, false));
        queue.offer(new InputCommand(host, 153, false, false, true, true, true, true, false));
        loop.tick();
        assertFalse(session.characters().getFirst().grounded());
        assertFalse(session.activeAttacks().isEmpty());
        assertEquals("FLY", session.examinators().getFirst().phase());
    }

    @Test
    void exactlyOneHundredStressEliminatesAndTheSpectatorCanLeaveSeparately() {
        var match = closeRangeMatch(ArenaType.COMBAT);
        UUID host = join(match, 0);
        UUID target = join(match, 1);
        UUID guest = join(match, 2);
        var session = match.session();
        List<GameEvent> events = new ArrayList<>();
        session.subscribe(events::add);
        advance(match, 5 * GameConstants.TICK_RATE);
        for (int hit = 0; hit < 4; hit++) {
            fire(match, host);
        }
        assertEquals(80, session.characters().get(1).stressLevel());
        fire(match, host);
        assertEquals(MatchPhase.NPC_WAVE, match.phase());
        assertNull(match.result());
        assertEquals(List.of(target), match.eliminatedPlayers().stream().map(player -> player.id()).toList());
        assertFalse(events.stream().anyMatch(PlayerLeftEvent.class::isInstance));
        match.handle(new InputCommand(target, 500, false, true, true, true, true, true, false));
        advance(match, 1);
        assertTrue(session.activeAttacks().stream().noneMatch(attack -> attack.sourceId().equals(target)));
        assertTrue(session.examinators().stream().noneMatch(ability -> ability.ownerId().equals(target)));
        assertEquals(List.of(host, guest), session.characters().stream().map(player -> player.playerId()).toList());

        match.handle(new LeavePlayerCommand(target));
        assertEquals(target, assertInstanceOf(PlayerLeftEvent.class, events.getLast()).playerId());
        assertEquals(1, match.eliminatedPlayers().size());
        advance(match, 1);
        assertNull(match.result());
        match.handle(new LeavePlayerCommand(guest));
        advance(match, 1);
        assertEquals(MatchPhase.FINISHED, match.phase());
        assertEquals(host, match.result().winner().id());
        double finalX = session.characters().getFirst().x();
        var outcome = match.result();
        match.handle(new InputCommand(host, 600, false, true, true, true, true, true, false));
        assertPostMatchDelay(match);
        assertEquals(finalX, session.characters().getFirst().x());
        assertSame(outcome, match.result());
    }

    @Test
    void simultaneousDamageEliminationsAreResolvedTogetherBeforeWaveCleanup() {
        var match = closeRangeMatch(ArenaType.COMBAT);
        UUID first = join(match, 0);
        UUID second = join(match, 1);
        advance(match, 5 * GameConstants.TICK_RATE);
        match.handle(new InputCommand(second, 0, true, false, false));
        advance(match, 1);
        match.handle(new InputCommand(second, 1, false, false, false));
        for (int hit = 0; hit < 4; hit++) {
            fire(match, first, second);
        }
        assertEquals(List.of(80.0, 80.0), match.session().characters().stream().map(player -> player.stressLevel()).toList());
        match.session().npcControllerIds().forEach(match.session()::removeNPC);
        match.session().startAttack(first, AttackType.RANGED);
        match.session().startAttack(second, AttackType.RANGED);
        advance(match, 1);
        assertEquals(MatchPhase.FINISHED, match.phase());
        assertEquals(List.of(first, second), match.eliminatedPlayers().stream().map(player -> player.id()).toList());
        assertNull(match.result().winner());
        assertTrue(match.session().characters().isEmpty());
        assertPostMatchDelay(match);
    }

    @Test
    void guestDepartureOnWarningBoundaryWinsWithoutEnteringTheNextWave() {
        var match = closeRangeMatch(ArenaType.COMBAT);
        UUID host = join(match, 0);
        UUID guest = join(match, 1);
        advance(match, 5 * GameConstants.TICK_RATE);
        match.session().npcControllerIds().forEach(match.session()::removeNPC);
        advance(match, 7 * GameConstants.TICK_RATE);
        assertEquals(MatchPhase.WAVE_WARNING, match.phase());
        match.handle(new LeavePlayerCommand(guest));
        advance(match, 1);
        assertEquals(MatchPhase.FINISHED, match.phase());
        assertEquals(1, match.waveNumber());
        assertTrue(match.session().npcs().isEmpty());
        assertTrue(match.eliminatedPlayers().isEmpty());
        assertEquals(host, match.result().winner().id());
    }

    @Test
    void trainingReusesRespawnWithoutStressEliminationAndStartsSolo() {
        var match = closeRangeMatch(ArenaType.TRAINING);
        UUID first = join(match, 0);
        advance(match, 1);
        assertEquals(MatchPhase.TRAINING, match.phase());
        join(match, 1);
        for (int hit = 0; hit < 5; hit++) {
            fire(match, first);
        }
        var target = match.session().characters().get(1);
        assertEquals(100, target.stressLevel());
        assertEquals(target.maxHealth(), target.health());
        assertTrue(match.eliminatedPlayers().isEmpty());
        assertNull(match.result());
        assertEquals(MatchPhase.TRAINING, match.phase());
    }

    private static void assertPostMatchDelay(MatchController match) {
        var outcome = match.result();
        assertEquals(2, match.remainingPhaseSeconds());
        advance(match, 2 * GameConstants.TICK_RATE - 1);
        assertEquals(MatchPhase.FINISHED, match.phase());
        assertEquals(GameConstants.TICK_SECONDS, match.remainingPhaseSeconds());
        assertSame(outcome, match.result());
        advance(match, 1);
        assertEquals(MatchPhase.POST_MATCH_STATS, match.phase());
        assertEquals(0, match.remainingPhaseSeconds());
        assertSame(outcome, match.result());
        advance(match, 2 * GameConstants.TICK_RATE);
        assertEquals(MatchPhase.POST_MATCH_STATS, match.phase());
        assertSame(outcome, match.result());
    }

    private static GameSession trainingSession() {
        return new GameSession(UUID.randomUUID(), new ArenaDirector().construct(new TrainingArenaBuilder()));
    }

    private static MatchController closeRangeMatch(ArenaType type) {
        var arena = new Arena("Close range", type, 960, 540,
                List.of(new StationaryPlatform(UUID.randomUUID(), new Position(0, 480), 960, 60)),
                List.of(new Position(180, 416), new Position(232, 416), new Position(350, 416), new Position(450, 416)),
                type == ArenaType.COMBAT ? List.of(new NPCSpawn(1, new Position(830, 416), 830, 850)) : List.of(),
                480, Optional.empty());
        return new MatchController(GameSession.awaitingNpcWave(UUID.randomUUID(), arena));
    }

    private static UUID join(MatchController match, int slot) {
        UUID player = UUID.randomUUID();
        match.handle(new JoinPlayerCommand(player, slot, "Žaidėjas " + slot, CharacterType.GOGIS));
        return player;
    }

    private static void fire(MatchController match, UUID... players) {
        for (UUID player : players) {
            match.session().startAttack(player, AttackType.RANGED);
        }
        advance(match, (int) Math.ceil(GameConstants.RANGED_COOLDOWN_SECONDS * GameConstants.TICK_RATE) + 1);
    }

    private static void advance(MatchController match, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            match.advance(GameConstants.TICK_SECONDS);
        }
    }
}
