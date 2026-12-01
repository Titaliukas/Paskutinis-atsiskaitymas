package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JPanel;

/**
 * Pixel-drawn box in the spirit of the university mark: a white frame, lowercase "ktu" built from pixel
 * blocks and the year in the corner. The pixel size scales the whole mark.
 */
final class KtuLogo extends JPanel {
    private static final String[][] GLYPHS = {
        {"X....", "X....", "X..X.", "X.X..", "XX...", "X.X..", "X..X."},
        {".X...", ".X...", "XXXX.", ".X...", ".X...", ".X...", "..XX."},
        {".....", ".....", "X...X", "X...X", "X...X", "X..XX", ".XX.X"}};
    private static final int GLYPH_WIDTH = 5;
    private static final int GLYPH_ROWS = 7;
    private static final int COLUMNS = 3 * GLYPH_WIDTH + 2;
    private final int pixel;

    KtuLogo(int pixel) {
        if (pixel < 2) {
            throw new IllegalArgumentException("Pixel size must be at least 2");
        }
        this.pixel = pixel;
        setOpaque(false);
        getAccessibleContext().setAccessibleName("KTU");
    }

    private int frame() {
        return pixel;
    }

    private int padding() {
        return 2 * pixel;
    }

    private int edge() {
        return COLUMNS * pixel + 2 * (frame() + padding());
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(edge(), edge());
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            int size = edge();
            int frame = frame();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, size, frame);
            g.fillRect(0, size - frame, size, frame);
            g.fillRect(0, 0, frame, size);
            g.fillRect(size - frame, 0, frame, size);
            // Left and right margins are equal; the name sits slightly above the centre to leave room for the year.
            int left = frame + padding();
            int top = (size - GLYPH_ROWS * pixel) / 2 - pixel;
            for (int letter = 0; letter < GLYPHS.length; letter++) {
                int originX = left + letter * (GLYPH_WIDTH + 1) * pixel;
                for (int row = 0; row < GLYPH_ROWS; row++) {
                    for (int column = 0; column < GLYPH_WIDTH; column++) {
                        if (GLYPHS[letter][row].charAt(column) == 'X') {
                            g.fillRect(originX + column * pixel, top + row * pixel, pixel, pixel);
                        }
                    }
                }
            }
            if (pixel >= 2) {
                g.setFont(KtuTheme.heading(8f));
                g.drawString("1922", left, size - frame - pixel - 1);
            }
        } finally {
            g.dispose();
        }
    }
}
