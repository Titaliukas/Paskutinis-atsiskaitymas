package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;
import java.util.HashMap;
import java.util.Map;

/** Baseline without delayed creation: decodes the whole catalog once at construction, then serves from a map. */
public final class EagerImageAssets implements ImageAssets {
    private final Map<String, Image> images;

    public EagerImageAssets(ClasspathImageAssets real) {
        Map<String, Image> loaded = new HashMap<>();
        for (String key : ClasspathImageAssets.keys()) {
            if (!ClasspathImageAssets.isPortrait(key)) {
                Image image = real.getImage(key);
                if (image != null) {
                    loaded.put(key, image);
                }
            }
        }
        for (String key : ClasspathImageAssets.keys()) {
            if (ClasspathImageAssets.isPortrait(key)) {
                Image portrait = real.crop(key, loaded.get(ClasspathImageAssets.portraitSource(key)));
                if (portrait != null) {
                    loaded.put(key, portrait);
                }
            }
        }
        images = Map.copyOf(loaded);
    }

    @Override
    public Image getImage(String key) {
        return key == null ? null : images.get(key);
    }
}
