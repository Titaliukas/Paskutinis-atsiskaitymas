package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;

/** Flyweight factory. The production instance shares clips across all game panels in the client. */
final class AnimationClipFactory {
    private static final System.Logger LOG = System.getLogger(AnimationClipFactory.class.getName());
    private static final AnimationClipFactory SHARED = new AnimationClipFactory(
            key -> AssetManager.getInstance().getImage(key));
    private static final int CELL_SIZE = AnimationFrame.CELL_SIZE;

    private record Key(String character, AnimationAction action) { }

    private final Map<Key, Optional<AnimationClip>> clips = new HashMap<>();
    private final ImageAssets assets;

    AnimationClipFactory(ImageAssets assets) {
        this.assets = assets;
    }

    static AnimationClipFactory shared() {
        return SHARED;
    }

    synchronized List<AnimationClip> cachedClips() {
        return clips.values().stream().flatMap(Optional::stream).toList();
    }

    synchronized AnimationClip getClip(String character, String action) {
        if (character == null || action == null) {
            return null;
        }
        String name = character.strip().toUpperCase(Locale.ROOT);
        if (!SelectCharacter.CHARACTERS.contains(name)) {
            return null;
        }
        AnimationAction requested;
        try {
            requested = AnimationAction.valueOf(action.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
        Key key = new Key(name, requested);
        Optional<AnimationClip> cached = clips.get(key);
        if (cached == null) {
            cached = Optional.ofNullable(load(key));
            clips.put(key, cached);
        }
        return cached.orElse(null);
    }

    private AnimationClip load(Key key) {
        AnimationAction action = key.action();
        String assetKey = action.assetKey(key.character());
        if (assets.getImage(assetKey) instanceof BufferedImage strip) {
            if (validStrip(strip, action)) {
                int count = strip.getWidth() / CELL_SIZE;
                int groundAnchor = switch (key.character()) {
                    case "PATASIJUS", "JURGELINIS" -> 118;
                    default -> 120;
                };
                List<AnimationFrame> frames = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    frames.add(new AnimationFrame(strip.getSubimage(i * CELL_SIZE, 0, CELL_SIZE, CELL_SIZE),
                            groundAnchor, action.frameNanos));
                }
                return new AnimationClip(frames, action.looping, false);
            }
            LOG.log(System.Logger.Level.WARNING, "Invalid 128-pixel animation strip: {0}", assetKey);
        }
        if (action == AnimationAction.IDLE) {
            return null;
        }
        AnimationClip idle = getClip(key.character(), AnimationAction.IDLE.name());
        return idle == null ? null : new AnimationClip(
                List.of(idle.frameAt(0).withDuration(action.frameNanos * action.frameCount)), action.looping, true);
    }

    static boolean validStrip(BufferedImage strip, AnimationAction action) {
        return strip.getHeight() == CELL_SIZE && strip.getColorModel().hasAlpha()
                && (strip.getWidth() == action.frameCount * CELL_SIZE
                || action == AnimationAction.IDLE && strip.getWidth() == CELL_SIZE);
    }
}
