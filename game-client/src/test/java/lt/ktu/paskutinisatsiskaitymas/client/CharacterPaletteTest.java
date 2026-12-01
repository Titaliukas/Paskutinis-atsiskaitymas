package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.util.HashSet;
import java.util.Set;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CharacterPaletteTest {
    @Test
    void everySelectableCharacterHasItsOwnAccentAndAGradient() {
        Set<Color> accents = new HashSet<>();
        for (String character : SelectCharacter.CHARACTERS) {
            accents.add(CharacterPalette.accent(character));
            assertTrue(CharacterPalette.gradient(character).length >= 2, character);
        }
        assertEquals(SelectCharacter.CHARACTERS.size(), accents.size(), "Accents must differ per character");
    }

    @Test
    void gradientsAreDefensiveCopiesAndUnknownCharactersFallBack() {
        Color[] stops = CharacterPalette.gradient("GOGIS");
        stops[0] = Color.BLACK;
        assertNotEquals(Color.BLACK, CharacterPalette.gradient("GOGIS")[0]);
        assertNotNull(CharacterPalette.accent("UNKNOWN"));
        assertTrue(CharacterPalette.gradient("UNKNOWN").length >= 2);
    }
}
