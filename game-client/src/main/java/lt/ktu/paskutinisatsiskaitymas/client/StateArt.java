package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Rectangle;
import java.util.Locale;

/** Asset names and text fields in the supplied PNGs' original pixels. */
enum StateArt {
    STARTING,
    COUNTDOWN_3,
    COUNTDOWN_2,
    COUNTDOWN_1,
    FIGHT,
    WAVE_START(1010, 192, 76, 44),
    COOLDOWN(976, 144, 104, 44),
    WAVE_WARNING(1042, 140, 64, 44),
    NPC_SPAWN_MARKER,
    PLAYER_ELIMINATED(648, 326, 386, 30),
    VICTORY(566, 618, 468, 50),
    DEFEAT(566, 618, 468, 50),
    NO_WINNER,
    SPECTATOR;

    private final Rectangle textBounds;
    private final String resourcePath = "assets/state/state_" + name().toLowerCase(Locale.ROOT) + ".png";

    StateArt() { textBounds = null; }

    StateArt(int x, int y, int width, int height) {
        textBounds = new Rectangle(x, y, width, height);
    }

    String resourcePath() { return resourcePath; }

    Rectangle textBounds() { return textBounds; }
}
