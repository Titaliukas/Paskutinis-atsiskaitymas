package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import javax.imageio.ImageIO;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;

/** Proxy pattern real subject: owns the asset catalog and decodes a PNG from the classpath on every request. */
public final class ClasspathImageAssets implements ImageAssets {
    private static final System.Logger LOG = System.getLogger(ClasspathImageAssets.class.getName());

    private record Portrait(String sourceKey, int left, int top, int size) { }

    private static final Map<String, String> RESOURCES = new LinkedHashMap<>();
    private static final Map<String, Portrait> PORTRAITS = new LinkedHashMap<>();

    static {
        RESOURCES.put("ARENA_COMBAT", "assets/combat_arena_v2.png");
        RESOURCES.put("ARENA_TRAINING", "assets/training_arena_v2.png");
        RESOURCES.put("SPEED_BOOST", "assets/SPEED.png");
        RESOURCES.put("JUMP_BOOST", "assets/JUMP.png");
        RESOURCES.put("SHIELD", "assets/SHIELD.png");
        for (String name : SelectCharacter.CHARACTERS) {
            RESOURCES.put(name, "assets/" + name + ".png");
            RESOURCES.put(name + "_PROJECTILE", "assets/" + name + "_PROJECTILE.png");
            RESOURCES.put(name + "_MELEE", "assets/" + name + "_MELEE.png");
            for (AnimationAction action : AnimationAction.values()) {
                String path = "assets/animations/" + name.toLowerCase(Locale.ROOT) + "/" + action.fileName();
                if (ClasspathImageAssets.class.getResource("/" + path) != null) {
                    RESOURCES.put(action.assetKey(name), path);
                }
            }
        }
        for (String name : new String[] {"NPC_PATROL", "NPC_CHASE", "NPC_ATTACK", "NPC_FLEE"}) {
            RESOURCES.put(name, "assets/" + name + ".png");
        }
        // Head and shoulders in the first 128 × 128 cell of each idle strip.
        PORTRAITS.put("PATASIJUS_PORTRAIT", new Portrait(AnimationAction.IDLE.assetKey("PATASIJUS"), 45, 12, 40));
        PORTRAITS.put("VACIJUS_PORTRAIT", new Portrait(AnimationAction.IDLE.assetKey("VACIJUS"), 45, 7, 38));
        PORTRAITS.put("JURGELINIS_PORTRAIT", new Portrait(AnimationAction.IDLE.assetKey("JURGELINIS"), 45, 12, 40));
        PORTRAITS.put("GOGIS_PORTRAIT", new Portrait(AnimationAction.IDLE.assetKey("GOGIS"), 45, 12, 38));
        for (StateArt art : StateArt.values()) {
            RESOURCES.put(stateKey(art), art.resourcePath());
        }
        for (String key : ExaminatorArt.KEYS) {
            String resource = "assets/" + key + ".png";
            if (ClasspathImageAssets.class.getResource("/" + resource) != null) {
                RESOURCES.put(key, resource);
            }
        }
    }

    private final LongAdder decoded = new LongAdder();

    /** Every key this loader can serve: bundled images, portrait crops and the Examinator sprites that exist. */
    public static Set<String> keys() {
        Set<String> keys = new LinkedHashSet<>(RESOURCES.keySet());
        keys.addAll(PORTRAITS.keySet());
        return Set.copyOf(keys);
    }

    /** Catalog key for a match-state banner; upper case so the protection proxy accepts it. */
    static String stateKey(StateArt art) {
        return "STATE_" + art.name();
    }

    static boolean isPortrait(String key) {
        return PORTRAITS.containsKey(key);
    }

    static String portraitSource(String key) {
        return PORTRAITS.get(key).sourceKey();
    }

    /** Number of PNG files decoded by this instance, a portrait crop counting as zero. */
    public long decodedCount() {
        return decoded.sum();
    }

    @Override
    public Image getImage(String key) {
        if (key == null) {
            return null;
        }
        if (isPortrait(key)) {
            return crop(key, getImage(portraitSource(key)));
        }
        String resource = RESOURCES.get(key);
        return resource == null ? null : decode(resource);
    }

    /** Crops a portrait from an already decoded source so callers can share one raster per character. */
    Image crop(String portraitKey, Image source) {
        if (!(source instanceof BufferedImage image) || !isPortrait(portraitKey)
                || !AnimationClipFactory.validStrip(image, AnimationAction.IDLE)) {
            return null;
        }
        Portrait portrait = PORTRAITS.get(portraitKey);
        return image.getSubimage(portrait.left(), portrait.top(), portrait.size(), portrait.size());
    }

    private Image decode(String resourcePath) {
        try (var stream = ClasspathImageAssets.class.getResourceAsStream("/" + resourcePath)) {
            if (stream == null) {
                LOG.log(System.Logger.Level.WARNING, "Image not found: {0}", resourcePath);
                return null;
            }
            Image image = ImageIO.read(stream);
            if (image == null) {
                LOG.log(System.Logger.Level.WARNING, "Unsupported image: {0}", resourcePath);
                return null;
            }
            decoded.increment();
            return image;
        } catch (IOException exception) {
            LOG.log(System.Logger.Level.WARNING, "Cannot load image: " + resourcePath, exception);
            return null;
        }
    }
}
