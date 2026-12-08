package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnimationClipFactoryTest {
    @Test
    void allSuppliedStripsLoadWithTheirAuthoredFrameCounts() {
        var clips = AnimationClipFactory.shared();
        for (String character : SelectCharacter.CHARACTERS) {
            for (AnimationAction action : AnimationAction.values()) {
                var clip = clips.getClip(character, action.name());
                assertNotNull(clip, character + " " + action);
                assertEquals(action.frameCount, clip.frameCount());
                assertEquals(action.looping, clip.looping());
                assertFalse(clip.idleFallback());
            }
        }
        assertSame(clips.getClip("PATASIJUS", "walk"), clips.getClip(" patasijus ", "WALK"));
        assertNotSame(clips.getClip("PATASIJUS", "walk"), clips.getClip("GOGIS", "walk"));
    }

    @Test
    void framesReuseTheStripAndPlaybackCursorsAdvanceIndependently() {
        var strip = new BufferedImage(768, 128, BufferedImage.TYPE_INT_ARGB);
        List<String> requests = new ArrayList<>();
        var clips = new AnimationClipFactory(key -> {
            requests.add(key);
            return strip;
        });
        var first = new AnimationPlayer();
        var second = new AnimationPlayer();
        AnimationClip clip = clips.getClip("GOGIS", "walk");
        first.selectClip(clip);
        second.selectClip(clips.getClip("Gogis", "WALK"));
        assertSame(first.currentFrame(), second.currentFrame());
        first.advance(clip.frameAt(0).durationNanos());
        first.selectClip(clip);
        assertSame(clip.frameAt(1), first.currentFrame());
        assertSame(clip.frameAt(0), second.currentFrame());
        first.advance(clip.durationNanos() * 50);
        assertSame(clip.frameAt(1), first.currentFrame());
        assertEquals(List.of("ANIMATION_GOGIS_WALK"), requests);
    }

    @Test
    void missingAndInvalidStripsUseOneFrameFromTheNewIdleArtwork() {
        var idle = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        idle.setRGB(64, 117, Color.RED.getRGB());
        var invalid = new BufferedImage(255, 128, BufferedImage.TYPE_INT_ARGB);
        var clips = new AnimationClipFactory(key -> switch (key) {
            case "ANIMATION_PATASIJUS_IDLE" -> idle;
            case "ANIMATION_PATASIJUS_WALK" -> invalid;
            default -> null;
        });
        var prone = clips.getClip("PATASIJUS", "prone_hold");
        assertSame(prone, clips.getClip("Patasijus", "PRONE_HOLD"));
        assertTrue(prone.idleFallback());
        assertEquals(1, prone.frameCount());
        assertTrue(clips.getClip("PATASIJUS", "walk").idleFallback());
        var swing = clips.getClip("PATASIJUS", "melee");
        assertEquals(1, swing.frameCount());
        assertFalse(swing.looping());
        assertEquals(AnimationAction.MELEE.frameNanos * AnimationAction.MELEE.frameCount,
                swing.frameAt(0).durationNanos());
        assertNull(clips.getClip("GOGIS", "melee"));

        var canvas = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        try {
            prone.frameAt(0).draw(g, new Rectangle2D.Double(43, 14, 42, 104), true);
            assertEquals(Color.RED.getRGB(), canvas.getRGB(64, 117));
            assertEquals(0, canvas.getRGB(64, 118));
        } finally {
            g.dispose();
        }
    }

    @Test
    void clipCopiesFramesAndOneShotClampsAtItsLastFrame() {
        AnimationClip supplied = AnimationClipFactory.shared().getClip("VACIJUS", "land");
        var frames = new ArrayList<>(List.of(supplied.frameAt(0), supplied.frameAt(1)));
        AnimationClip clip = new AnimationClip(frames, false, false);
        frames.clear();
        assertEquals(2, clip.frameCount());
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip(frames, false, false));
        var player = new AnimationPlayer();
        player.selectClip(clip);
        player.advance(Long.MAX_VALUE);
        assertSame(clip.frameAt(1), player.currentFrame());
        assertTrue(player.oneShotComplete());
        player.selectClip(clip);
        assertTrue(player.oneShotComplete());
    }
}
