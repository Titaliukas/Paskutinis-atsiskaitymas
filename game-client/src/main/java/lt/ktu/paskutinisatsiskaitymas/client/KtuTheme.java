package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.InputStream;
import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.border.Border;

/** Colours, pixel fonts and Swing defaults of the KTU "AIS night" look. */
final class KtuTheme {
    static final Color NAVY = new Color(0x0B1030);
    static final Color PANEL = new Color(0x18204D);
    static final Color FRAME = new Color(0x2A3570);
    static final Color ROYAL = new Color(0x2A3AB8);
    static final Color PERIWINKLE = new Color(0x9AA6F5);
    static final Color TEXT = new Color(0xE8ECFF);
    static final Color CRIMSON = new Color(0xFF0044);
    static final Color MAGENTA = new Color(0xE600B0);
    static final Color DIM = new Color(0x6670A8);
    /** Cobalt to crimson, the colours of the KTU photography gradients. */
    static final Color[] BACKDROP = {new Color(0x4F7CF7), new Color(0x7A3FC8), CRIMSON};

    private KtuTheme() { }

    /** Silkscreen: uppercase pixel face for titles and buttons. Sizes in multiples of 8 stay crisp. */
    static Font heading(float size) {
        return Fonts.HEADING.deriveFont(size);
    }

    /** VT323: pixel terminal face for body text. */
    static Font body(float size) {
        return Fonts.BODY.deriveFont(size);
    }

    /** Mixes each colour toward navy; {@code share} is how much of the original colour remains. */
    static Color[] muted(Color[] colours, double share) {
        Color[] result = new Color[colours.length];
        for (int i = 0; i < colours.length; i++) {
            Color colour = colours[i];
            result[i] = new Color(mix(NAVY.getRed(), colour.getRed(), share),
                    mix(NAVY.getGreen(), colour.getGreen(), share), mix(NAVY.getBlue(), colour.getBlue(), share));
        }
        return result;
    }

    private static int mix(int base, int colour, double share) {
        return (int) Math.round(base + (colour - base) * share);
    }

    static Border pixelBorder(Color color, int thickness, int padVertical, int padHorizontal) {
        return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(color, thickness),
                BorderFactory.createEmptyBorder(padVertical, padHorizontal, padVertical, padHorizontal));
    }

    /** Sets Swing defaults for plain components. Call once before creating any window. */
    static void install() {
        Border field = pixelBorder(FRAME, 3, 3, 6);
        UIManager.put("Panel.background", NAVY);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Label.font", heading(16f));
        for (String kind : new String[] {"TextField", "TextArea", "PasswordField"}) {
            UIManager.put(kind + ".background", PANEL);
            UIManager.put(kind + ".foreground", Color.WHITE);
            UIManager.put(kind + ".caretForeground", Color.WHITE);
            UIManager.put(kind + ".selectionBackground", ROYAL);
            UIManager.put(kind + ".selectionForeground", Color.WHITE);
            UIManager.put(kind + ".inactiveBackground", NAVY);
            UIManager.put(kind + ".inactiveForeground", DIM);
            UIManager.put(kind + ".font", body(24f));
            UIManager.put(kind + ".border", field);
        }
        for (String kind : new String[] {"ComboBox", "List"}) {
            UIManager.put(kind + ".background", PANEL);
            UIManager.put(kind + ".foreground", Color.WHITE);
            UIManager.put(kind + ".selectionBackground", ROYAL);
            UIManager.put(kind + ".selectionForeground", Color.WHITE);
            UIManager.put(kind + ".font", heading(16f));
        }
        UIManager.put("ComboBox.disabledBackground", NAVY);
        UIManager.put("ComboBox.disabledForeground", DIM);
        UIManager.put("ComboBox.buttonBackground", ROYAL);
        UIManager.put("Table.background", NAVY);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.gridColor", FRAME);
        UIManager.put("Table.selectionBackground", ROYAL);
        UIManager.put("Table.selectionForeground", Color.WHITE);
        UIManager.put("Table.font", body(24f));
        UIManager.put("TableHeader.background", PANEL);
        UIManager.put("TableHeader.foreground", PERIWINKLE);
        UIManager.put("TableHeader.font", heading(16f));
        UIManager.put("Viewport.background", NAVY);
        UIManager.put("ScrollPane.background", NAVY);
        UIManager.put("ScrollPane.border", BorderFactory.createLineBorder(FRAME, 3));
        UIManager.put("ScrollBar.background", PANEL);
        UIManager.put("ScrollBar.track", PANEL);
        UIManager.put("ScrollBar.thumb", ROYAL);
        UIManager.put("ScrollBar.thumbShadow", FRAME);
        UIManager.put("ScrollBar.thumbHighlight", PERIWINKLE);
        UIManager.put("ToolTip.background", PANEL);
        UIManager.put("ToolTip.foreground", Color.WHITE);
        UIManager.put("ToolTip.font", body(24f));
        UIManager.put("ToolTip.border", pixelBorder(FRAME, 2, 2, 4));
    }

    /** Loads the bundled TTFs once; falls back to a platform monospace face if a resource is unusable. */
    private static final class Fonts {
        static final Font HEADING = load("/fonts/Silkscreen-Regular.ttf", new Font(Font.MONOSPACED, Font.BOLD, 12));
        static final Font BODY = load("/fonts/VT323-Regular.ttf", new Font(Font.MONOSPACED, Font.PLAIN, 12));

        private Fonts() { }

        private static Font load(String resource, Font fallback) {
            try (InputStream stream = KtuTheme.class.getResourceAsStream(resource)) {
                if (stream == null) {
                    throw new IOException("Missing font resource " + resource);
                }
                return Font.createFont(Font.TRUETYPE_FONT, stream);
            } catch (IOException | FontFormatException exception) {
                System.getLogger(KtuTheme.class.getName())
                        .log(System.Logger.Level.WARNING, "Pixel font unavailable: " + resource, exception);
                return fallback;
            }
        }
    }
}
