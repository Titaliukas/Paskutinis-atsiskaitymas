package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import javax.imageio.ImageIO;

/** Proxy pattern real subject: owns the asset catalog and decodes a PNG from the classpath on every request. */
public final class ClasspathImageAssets implements ImageAssets {
    private static final System.Logger LOG = System.getLogger(ClasspathImageAssets.class.getName());

    private record Portrait(String sourceKey, double left, double top, double size) { }

    private static final Map<String, String> RESOURCES = new LinkedHashMap<>();
    private static final Map<String, Portrait> PORTRAITS = new LinkedHashMap<>();

    static {
        RESOURCES.put("ARENA_COMBAT", "assets/combat_arena_v2.png");
        RESOURCES.put("ARENA_TRAINING", "assets/training_arena_v2.png");
        RESOURCES.put("SPEED_BOOST", "assets/SPEED.png");
        RESOURCES.put("JUMP_BOOST", "assets/JUMP.png");
        RESOURCES.put("SHIELD", "assets/SHIELD.png");
        for (String name : new String[] {"PATASIJUS", "VACIJUS", "JURGELINIS", "GOGIS"}) {
            RESOURCES.put(name, "assets/" + name + ".png");
            RESOURCES.put(name + "_PROJECTILE", "assets/" + name + "_PROJECTILE.png");
            RESOURCES.put(name + "_MELEE", "assets/" + name + "_MELEE.png");
        }
        for (String name : new String[] {"NPC_PATROL", "NPC_CHASE", "NPC_ATTACK", "NPC_FLEE"}) {
            RESOURCES.put(name, "assets/" + name + ".png");
        }
        // Square head-and-shoulders crops normalize the differently sized source sprites.
        PORTRAITS.put("PATASIJUS_PORTRAIT", new Portrait("PATASIJUS", 0.165, 0, 0.660));
        PORTRAITS.put("VACIJUS_PORTRAIT", new Portrait("VACIJUS", 0.280, 0.026, 0.391));
        PORTRAITS.put("JURGELINIS_PORTRAIT", new Portrait("JURGELINIS", 0.147, 0, 0.697));
        PORTRAITS.put("GOGIS_PORTRAIT", new Portrait("GOGIS", 0.376, 0, 0.254));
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
        if (!(source instanceof BufferedImage image) || !isPortrait(portraitKey)) {
            return null;
        }
        Portrait portrait = PORTRAITS.get(portraitKey);
        int unit = Math.min(image.getWidth(), image.getHeight());
        int size = Math.max(1, (int) Math.round(unit * portrait.size()));
        int left = (int) Math.round(unit * portrait.left());
        int top = (int) Math.round(unit * portrait.top());
        return image.getSubimage(left, top, size, size);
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
