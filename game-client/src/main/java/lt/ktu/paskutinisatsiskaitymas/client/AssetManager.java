package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;

/**
 * One shared image cache per client JVM. Callers must treat cached images as read-only. The lookup is served by an
 * {@link ImageAssets} chosen at startup with {@code -Dgame.assets.proxy} (see {@link ImageAssetsFactory}).
 */
public final class AssetManager {
    private static final AssetManager INSTANCE = new AssetManager();
    private final ImageAssets assets;
    private final String mode;

    private AssetManager() {
        mode = System.getProperty(ImageAssetsFactory.PROPERTY, ImageAssetsFactory.DEFAULT_MODE);
        assets = ImageAssetsFactory.fromSystemProperty();
    }

    /** Initializes the cache on first access; normal startup calls this before creating Swing UI. */
    public static AssetManager getInstance() {
        return INSTANCE;
    }

    /** Returns the shared image, or null for an unknown or unavailable asset so rendering can fall back. */
    public Image getImage(String key) {
        return assets.getImage(key);
    }

    /** The active {@code game.assets.proxy} mode, for diagnostics. */
    public String mode() {
        return mode;
    }

    Image stateImage(StateArt art) {
        return getImage(ClasspathImageAssets.stateKey(art));
    }

    /** Selects by the validated transport identity; never by a display name or domain type. */
    public Image arenaBackground(String arenaType) {
        return switch (arenaType) {
            case "combat" -> getImage("ARENA_COMBAT");
            case "training" -> getImage("ARENA_TRAINING");
            default -> null;
        };
    }
}
