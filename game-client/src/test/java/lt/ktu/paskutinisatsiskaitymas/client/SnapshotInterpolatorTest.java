package lt.ktu.paskutinisatsiskaitymas.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.NPCSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlatformSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import org.junit.jupiter.api.Test;

class SnapshotInterpolatorTest {
    private static final long MS = 1_000_000L;
    private static final UUID PLAYER = UUID.randomUUID();

    @Test
    void easesPlayerNpcAndPlatformPositionsAcrossTheArrivalGap() {
        SnapshotInterpolator interpolator = new SnapshotInterpolator();
        interpolator.accept(world(1, 100, 200, 300), 1_000 * MS);
        interpolator.accept(world(2, 110, 220, 320), 1_033 * MS);

        assertTrue(interpolator.animating(1_033 * MS));
        WorldSnapshot start = interpolator.sample(1_033 * MS);
        assertEquals(100, start.players().getFirst().x(), 1e-9);
        assertEquals(200, start.npcs().getFirst().x(), 1e-9);
        assertEquals(300, start.arena().platforms().getLast().x(), 1e-9);

        WorldSnapshot halfway = interpolator.sample(1_049 * MS + MS / 2);
        assertEquals(105, halfway.players().getFirst().x(), 1e-9);
        assertEquals(210, halfway.npcs().getFirst().x(), 1e-9);
        assertEquals(310, halfway.arena().platforms().getLast().x(), 1e-9);
        assertEquals(2, halfway.tick());

        assertFalse(interpolator.animating(1_066 * MS));
        assertEquals(110, interpolator.sample(1_066 * MS).players().getFirst().x(), 1e-9);
    }

    @Test
    void showsTheNewestSnapshotAtOnceForBurstsStallsRepeatsAndTeleports() {
        SnapshotInterpolator interpolator = new SnapshotInterpolator();
        assertNull(interpolator.sample(0));
        interpolator.accept(world(1, 100, 200, 300), 1_000 * MS);
        WorldSnapshot burst = world(2, 110, 220, 320);
        interpolator.accept(burst, 1_001 * MS);
        assertSame(burst, interpolator.sample(1_001 * MS));

        WorldSnapshot stalled = world(3, 120, 240, 340);
        interpolator.accept(stalled, 1_500 * MS);
        assertSame(stalled, interpolator.sample(1_500 * MS));

        WorldSnapshot repeated = world(3, 130, 250, 350);
        interpolator.accept(repeated, 1_533 * MS);
        assertSame(repeated, interpolator.sample(1_533 * MS));

        interpolator.accept(world(4, 900, 250, 350), 1_566 * MS);
        assertEquals(900, interpolator.sample(1_570 * MS).players().getFirst().x(), 1e-9);

        interpolator.clear();
        assertNull(interpolator.sample(1_570 * MS));
        assertFalse(interpolator.animating(1_570 * MS));
    }

    private static WorldSnapshot world(long tick, double playerX, double npcX, double platformX) {
        ArenaSnapshot arena = new ArenaSnapshot("combat", 960, 540, List.of(new PlatformSnapshot(0, 421, 960, 119),
                new PlatformSnapshot(platformX, 280, 120, 6, "service")));
        PlayerSnapshot player = new PlayerSnapshot(PLAYER, 0, "Alice", playerX, 300, 42, 64, true, false, 0, 100,
                100, 0, "PATASIJUS", false);
        NPCSnapshot npc = new NPCSnapshot(1, npcX, 300, 40, 60, "PATROL", true, 0, false);
        return new WorldSnapshot(tick, arena, List.of(player), List.of(), List.of(npc), List.of(), List.of());
    }
}
