package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.regex.Pattern;

/**
 * Protection proxy (security): asset keys are partly built from server-supplied text such as character names and
 * item types, so only well-formed catalog keys ever reach the delegate. Anything else yields null (the renderer's
 * normal fallback) and is counted.
 */
public final class deleProtectionImageAssetsProxy implements ImageAssets {
    private static final System.Logger LOG = System.getLogger(ProtectionImageAssetsProxy.class.getName());
    private static final Pattern KEY_SHAPE = Pattern.compile("[A-Z0-9_]{1,40}");
    private static final int MAX_LOGGED_KEYS = 256;

    private final ImageAssets delegate;
    private final Set<String> allowed;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final LongAdder denials = new LongAdder();

    public ProtectionImageAssetsProxy(ImageAssets delegate, Set<String> allowed) {
        this.delegate = delegate;
        this.allowed = Set.copyOf(allowed);
    }

    @Override
    public Image getImage(String key) {
        if (key == null || !KEY_SHAPE.matcher(key).matches() || !allowed.contains(key)) {
            deny(key);
            return null;
        }
        return delegate.getImage(key);
    }

    public long denials() {
        return denials.sum();
    }

    private void deny(String key) {
        denials.increment();
        if (reported.size() < MAX_LOGGED_KEYS && reported.add(String.valueOf(key))) {
            LOG.log(System.Logger.Level.WARNING, "Rejected asset key: {0}", abbreviate(key));
        }
    }

    private static String abbreviate(String key) {
        if (key == null) {
            return "null";
        }
        return key.length() > 60 ? key.substring(0, 60) + "..." : key;
    }
}
