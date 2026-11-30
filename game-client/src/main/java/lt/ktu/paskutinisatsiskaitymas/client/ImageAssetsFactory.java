package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Builds the proxy chain from a comma-separated mode such as {@code virtual,protection,logging}. The base is
 * {@code eager} (default) or {@code virtual}; {@code protection} then wraps it, and {@code logging} is outermost.
 */
public final class ImageAssetsFactory {
    public static final String PROPERTY = "game.assets.proxy";
    public static final String DEFAULT_MODE = "eager";
    private static final Set<String> MODES = Set.of("eager", "virtual", "protection", "logging");

    private ImageAssetsFactory() { }

    /** Reads {@code -Dgame.assets.proxy}; when logging is active its report is printed at JVM shutdown. */
    public static ImageAssets fromSystemProperty() {
        ImageAssets assets = create(System.getProperty(PROPERTY, DEFAULT_MODE), new ClasspathImageAssets());
        if (assets instanceof LoggingImageAssetsProxy logging) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.err.println(logging.report())));
        }
        return assets;
    }

    public static ImageAssets create(String mode) {
        return create(mode, new ClasspathImageAssets());
    }

    public static ImageAssets create(String mode, ClasspathImageAssets real) {
        Set<String> chosen = parse(mode);
        ImageAssets assets = chosen.contains("virtual") ? new VirtualImageAssetsProxy(real) : new EagerImageAssets(real);
        if (chosen.contains("protection")) {
            assets = new ProtectionImageAssetsProxy(assets, ClasspathImageAssets.keys());
        }
        if (chosen.contains("logging")) {
            assets = new LoggingImageAssetsProxy(assets);
        }
        return assets;
    }

    /** Validates a mode and returns its normalized lower-case tokens. */
    static Set<String> parse(String mode) {
        Set<String> chosen = new HashSet<>();
        for (String token : (mode == null ? "" : mode).split(",", -1)) {
            String name = token.trim().toLowerCase(Locale.ROOT);
            if (!MODES.contains(name)) {
                throw new IllegalArgumentException("Unknown " + PROPERTY + " mode '" + token + "'; use a comma list of "
                        + "eager|virtual|protection|logging");
            }
            if (!chosen.add(name)) {
                throw new IllegalArgumentException("Duplicate " + PROPERTY + " mode '" + name + "'");
            }
        }
        if (chosen.contains("eager") && chosen.contains("virtual")) {
            throw new IllegalArgumentException(PROPERTY + " accepts either eager or virtual, not both");
        }
        return chosen;
    }
}
