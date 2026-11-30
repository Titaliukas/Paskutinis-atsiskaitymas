package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;

/** Proxy pattern subject: read-only image lookup shared by the real loader and every proxy. */
public interface ImageAssets {
    /** Returns the shared image, or null for an unknown or unavailable key so rendering can fall back. */
    Image getImage(String key);
}
