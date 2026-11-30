package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Virtual proxy (delayed creation): an image is decoded on its first request and shared afterwards. */
public final class VirtualImageAssetsProxy implements ImageAssets {
    private final ClasspathImageAssets real;
    private final Map<String, Image> cache = new ConcurrentHashMap<>();

    public VirtualImageAssetsProxy(ClasspathImageAssets real) {
        this.real = real;
    }

    @Override
    public Image getImage(String key) {
        if (key == null) {
            return null;
        }
        if (ClasspathImageAssets.isPortrait(key)) {
            Image source = getImage(ClasspathImageAssets.portraitSource(key));
            return source == null ? null : cache.computeIfAbsent(key, portrait -> real.crop(portrait, source));
        }
        return cache.computeIfAbsent(key, real::getImage);
    }
}
