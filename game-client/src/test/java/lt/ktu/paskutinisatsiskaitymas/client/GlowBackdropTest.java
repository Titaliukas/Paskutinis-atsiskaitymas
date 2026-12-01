package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyMember;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GlowBackdropTest {
    @Test
    void cornerGlowTintsOppositeCornersWithTheEndStopsAndLeavesTheCentreBase() {
        Color[] stops = {Color.BLUE, Color.RED};
        BufferedImage glow = PixelGradient.cornerGlow(stops, Color.BLACK, 80, 50, 1.0);
        assertEquals(Color.BLUE.getRGB(), glow.getRGB(0, 0));
        assertEquals(Color.RED.getRGB(), glow.getRGB(79, 49));
        assertEquals(Color.BLACK.getRGB(), glow.getRGB(40, 25));
        assertEquals(Color.BLACK.getRGB(), glow.getRGB(79, 0), "Top-right corner stays base");
        assertThrows(IllegalArgumentException.class,
                () -> PixelGradient.cornerGlow(new Color[] {Color.RED}, Color.BLACK, 4, 4, 1));
    }

    @Test
    void stageHalosUseEachCardsOwnColoursAndFadeToTheBase() {
        Color[] corners = {Color.DARK_GRAY, Color.GRAY};
        var left = new PixelGradient.Halo(new Rectangle(10, 10, 10, 10), new Color[] {Color.GREEN, Color.GREEN});
        var right = new PixelGradient.Halo(new Rectangle(50, 10, 10, 10), new Color[] {Color.RED, Color.RED});
        BufferedImage stage = PixelGradient.stage(corners, Color.BLACK, 80, 40, 0, List.of(left, right), 8);
        assertEquals(Color.GREEN.getRGB(), stage.getRGB(9, 15), "Right next to the left card");
        assertEquals(Color.RED.getRGB(), stage.getRGB(63, 15), "Just right of the right card");
        assertEquals(Color.BLACK.getRGB(), stage.getRGB(35, 35), "Far from both cards");
        assertEquals(Color.BLACK.getRGB(), stage.getRGB(15, 15), "Card interiors are left to the card");
    }

    @Test
    void waitingRoomSeatsUseQuietBlueUntilACharacterIsConfirmed() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            UUID host = UUID.randomUUID();
            LobbyPanel panel = new LobbyPanel(() -> { });
            panel.showLobby(new LobbyState("ABC123", host, LobbyState.Phase.WAITING,
                    List.of(new LobbyMember(host, 0, "Host", "GOGIS"),
                            new LobbyMember(UUID.randomUUID(), 1, "Guest", null))), host);
            var roster = (JPanel) ((JPanel) panel.getComponent(0)).getComponent(0);
            Color[] confirmed = (Color[]) ((JComponent) roster.getComponent(0)).getClientProperty("lobby.halo");
            Color[] choosing = (Color[]) ((JComponent) roster.getComponent(1)).getClientProperty("lobby.halo");
            Color[] empty = (Color[]) ((JComponent) roster.getComponent(3)).getClientProperty("lobby.halo");
            assertArrayEquals(choosing, empty, "Choosing and empty seats look the same");
            assertFalse(Arrays.equals(confirmed, empty));
            for (Color colour : empty) {
                int distance = Math.abs(colour.getRed() - KtuTheme.NAVY.getRed())
                        + Math.abs(colour.getGreen() - KtuTheme.NAVY.getGreen())
                        + Math.abs(colour.getBlue() - KtuTheme.NAVY.getBlue());
                assertTrue(distance < 120, "Empty halo stays close to the background: " + colour);
            }
        });
    }

    @Test
    void backdropPaintsTheGlowOnlyWhenEnabled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GlowBackdrop backdrop = new GlowBackdrop(null);
            backdrop.setSize(240, 150);
            assertEquals(1, colours(backdrop).size(), "Plain navy while off");
            backdrop.setGlow(true);
            assertTrue(backdrop.glowing());
            assertTrue(colours(backdrop).size() > 2, "Corner glows add gradient colours");
        });
    }

    private static Set<Integer> colours(GlowBackdrop backdrop) {
        BufferedImage image = new BufferedImage(240, 150, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        backdrop.paint(g);
        g.dispose();
        Set<Integer> result = new HashSet<>();
        for (int y = 0; y < 150; y++) {
            for (int x = 0; x < 240; x++) {
                result.add(image.getRGB(x, y));
            }
        }
        return result;
    }
}
