package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Font;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KtuThemeTest {
    private static final String LITHUANIAN = "ąčęėįšųūž ĄČĘĖĮŠŲŪŽ";

    @Test
    void bundledPixelFontsLoadAtTheRequestedSize() {
        Font heading = KtuTheme.heading(16f);
        Font body = KtuTheme.body(20f);
        assertTrue(heading.getFamily().toLowerCase().contains("silkscreen"), heading.getFamily());
        assertTrue(body.getFamily().toLowerCase().contains("vt323"), body.getFamily());
        assertEquals(16f, heading.getSize2D());
        assertEquals(20f, body.getSize2D());
    }

    @Test
    void bodyFontCoversLithuanianNicknamesAndHeadingFontCoversEnglishLabels() {
        // Silkscreen has no Lithuanian glyphs, so user-supplied text must always use the body font.
        assertEquals(-1, KtuTheme.body(20f).canDisplayUpTo(LITHUANIAN));
        assertEquals(-1, KtuTheme.heading(16f).canDisplayUpTo("Settings Windowed Fullscreen 1922 / ?"));
    }
}
