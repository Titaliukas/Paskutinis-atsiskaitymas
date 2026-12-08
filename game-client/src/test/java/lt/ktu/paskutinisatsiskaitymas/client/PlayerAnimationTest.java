package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackStartSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;
import org.junit.jupiter.api.Test;
import static lt.ktu.paskutinisatsiskaitymas.client.AnimationAction.*;
import static org.junit.jupiter.api.Assertions.*;

class PlayerAnimationTest {
    private final UUID id = UUID.randomUUID();
    private final PlayerAnimation player = new PlayerAnimation(snapshot(400, true, 0, false, null));
    private long tick;

    @Test
    void selectsMovementLandingAndProneTransitions() {
        assertAction(IDLE, snapshot(400, true, 0, false, null));
        assertAction(WALK, snapshot(400, true, -250, false, null));
        assertFalse(player.facesRight());
        assertAction(JUMP_UP, snapshot(388, false, 250, false, null));
        accept(snapshot(388, false, 250, false, null), tick, false);
        assertEquals(JUMP_UP, player.action());
        assertTrue(player.facesRight());
        assertAction(FALL, snapshot(392, false, 0, false, null));
        assertAction(LAND, snapshot(400, true, 0, false, null));
        finish();
        assertEquals(IDLE, player.action());
        assertAction(PRONE_ENTER, snapshot(400, true, 0, true, null));
        assertAction(PRONE_ENTER, snapshot(400, true, 0, true, null));
        finish();
        assertEquals(PRONE_HOLD, player.action());
        assertAction(PRONE_EXIT, snapshot(400, true, 0, false, null));
        assertAction(PRONE_EXIT, snapshot(400, true, 0, false, null));
        assertAction(JUMP_UP, snapshot(380, false, 0, false, null));
    }

    @Test
    void repeatedAttackIdentityKeepsPlaybackAndGenuinelyNewAttackRestartsIt() {
        var clip = AnimationClipFactory.shared().getClip("GOGIS", "melee");
        var attack = new AttackStartSnapshot(UUID.randomUUID(), "MELEE", -1);
        assertAction(MELEE, snapshot(400, true, 250, false, attack));
        assertFalse(player.facesRight());
        player.playback().advance(clip.frameAt(0).durationNanos());
        assertAction(MELEE, snapshot(400, true, 250, false, attack));
        assertSame(clip.frameAt(1), player.playback().currentFrame());

        var next = new AttackStartSnapshot(UUID.randomUUID(), "MELEE", 1);
        assertAction(MELEE, snapshot(400, true, 250, false, next));
        assertSame(clip.frameAt(0), player.playback().currentFrame());
        finish();
        assertAction(WALK, snapshot(400, true, 250, false, next));
        assertAction(RANGED, snapshot(400, true, 0, false,
                new AttackStartSnapshot(UUID.randomUUID(), "RANGED", -1)));
        assertAction(PRONE_ENTER, snapshot(400, true, 0, true, null));
    }

    @Test
    void examinatorCastBeginsAtTheStartOfFlightOnly() {
        PlayerSnapshot idle = snapshot(400, true, 0, false, null);
        accept(idle, ++tick, false);
        accept(idle, ++tick, true);
        assertEquals(EXAMINATOR_CAST, player.action());
        finish();
        accept(idle, ++tick, true);
        assertEquals(IDLE, player.action());
        accept(idle, ++tick, false);
        accept(idle, ++tick, true);
        assertEquals(EXAMINATOR_CAST, player.action());
    }

    private void assertAction(AnimationAction action, PlayerSnapshot snapshot) {
        accept(snapshot, ++tick, false);
        assertEquals(action, player.action());
    }

    private void accept(PlayerSnapshot snapshot, long tick, boolean flying) {
        player.accept(snapshot, tick, flying);
        player.playback().selectClip(AnimationClipFactory.shared().getClip(player.character(), player.action().name()));
    }

    private void finish() {
        player.playback().advance(Long.MAX_VALUE);
        assertTrue(player.finishOneShot());
    }

    private PlayerSnapshot snapshot(double y, boolean grounded, double velocityX, boolean prone,
            AttackStartSnapshot attack) {
        return new PlayerSnapshot(id, 0, "Player", 300, y, 42, 64, grounded, false, velocityX,
                100, 100, 0, "GOGIS", false, prone, attack);
    }
}
