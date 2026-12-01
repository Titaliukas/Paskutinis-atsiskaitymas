package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PixelGradientTest {
    private static final Color[] STOPS = {Color.BLACK, Color.WHITE};

    @Test
    void steppedGradientStartsAndEndsOnTheStopsWithTheRequestedBandCount() {
        BufferedImage image = PixelGradient.render(STOPS, 60, 2, 5, false, PixelGradient.Axis.HORIZONTAL);
        assertEquals(Color.BLACK.getRGB(), image.getRGB(0, 0));
        assertEquals(Color.WHITE.getRGB(), image.getRGB(59, 1));
        Set<Integer> colours = new HashSet<>();
        for (int x = 0; x < image.getWidth(); x++) {
            colours.add(image.getRGB(x, 0));
        }
        assertEquals(5, colours.size());
    }

    @Test
    void ditheredGradientIsDeterministicAndMixesNeighbouringBandsOnlyNearEdges() {
        BufferedImage first = PixelGradient.render(STOPS, 40, 8, 3, true, PixelGradient.Axis.HORIZONTAL);
        BufferedImage second = PixelGradient.render(STOPS, 40, 8, 3, true, PixelGradient.Axis.HORIZONTAL);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 40; x++) {
                assertEquals(first.getRGB(x, y), second.getRGB(x, y));
            }
        }
        assertEquals(Color.BLACK.getRGB(), first.getRGB(0, 0));
        assertEquals(Color.WHITE.getRGB(), first.getRGB(39, 7));
        boolean mixedColumn = false;
        for (int x = 0; x < 40 && !mixedColumn; x++) {
            Set<Integer> column = new HashSet<>();
            for (int y = 0; y < 8; y++) {
                column.add(first.getRGB(x, y));
            }
            mixedColumn = column.size() > 1;
        }
        assertTrue(mixedColumn, "Pixels between two bands must alternate");
    }

    @Test
    void multiStopGradientPassesThroughTheMiddleStop() {
        Color[] stops = {Color.RED, Color.GREEN, Color.BLUE};
        BufferedImage image = PixelGradient.render(stops, 3, 1, 3, false, PixelGradient.Axis.HORIZONTAL);
        assertEquals(Color.RED.getRGB(), image.getRGB(0, 0));
        assertEquals(Color.GREEN.getRGB(), image.getRGB(1, 0));
        assertEquals(Color.BLUE.getRGB(), image.getRGB(2, 0));
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> PixelGradient.render(new Color[] {Color.RED}, 4, 4, 4, true, PixelGradient.Axis.VERTICAL));
        assertThrows(IllegalArgumentException.class,
                () -> PixelGradient.render(STOPS, 0, 4, 4, true, PixelGradient.Axis.VERTICAL));
        assertThrows(IllegalArgumentException.class,
                () -> PixelGradient.render(STOPS, 4, 4, 1, true, PixelGradient.Axis.VERTICAL));
    }
}
