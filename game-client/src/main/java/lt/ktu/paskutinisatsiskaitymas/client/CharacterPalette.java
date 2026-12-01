package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.util.Map;

/**
 * Single source of truth for per-character colours, so a character looks the same in the picker,
 * the waiting room, the HUD and when tinting its body in the arena.
 */
final class CharacterPalette {
    private static final Palette DEFAULT = new Palette(new Color(0x4F7CF7),
            new Color(0x4F7CF7), new Color(0x7A3FC8), new Color(0xFF0044));
    private static final Map<String, Palette> PALETTES = Map.of(
            "PATASIJUS", DEFAULT,
            "VACIJUS", new Palette(new Color(0xF23A35), new Color(0xE8652C), new Color(0xF23A35)),
            "JURGELINIS", new Palette(new Color(0xF2A22A), new Color(0xF2A22A), new Color(0xEE4E2C)),
            "GOGIS", new Palette(new Color(0xE600B0),
                    new Color(0x7B3CF2), new Color(0xB21FD6), new Color(0xE600B0)));

    private CharacterPalette() { }

    /** Saturated colour used for frames, nameplates and body tinting. */
    static Color accent(String character) {
        return palette(character).accent();
    }

    /** Gradient stops (at least two) used for backgrounds and bars. */
    static Color[] gradient(String character) {
        return palette(character).stops().clone();
    }

    private static Palette palette(String character) {
        return PALETTES.getOrDefault(character, DEFAULT);
    }

    private record Palette(Color accent, Color... stops) { }
}
