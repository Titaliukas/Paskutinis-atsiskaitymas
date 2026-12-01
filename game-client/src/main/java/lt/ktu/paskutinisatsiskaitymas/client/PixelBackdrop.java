package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.image.BufferedImage;
import javax.swing.JPanel;

/** Container painting a dithered gradient behind its children. The gradient is cached per size. */
class PixelBackdrop extends JPanel {
    private static final int PIXEL = 6;
    private final Color[] stops;
    private final int bands;
    private BufferedImage image;

    PixelBackdrop(LayoutManager layout, Color[] stops, int bands) {
        super(layout);
        this.stops = stops.clone();
        this.bands = bands;
        setOpaque(true);
        setBackground(stops[0]);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        int columns = Math.max(1, (getWidth() + PIXEL - 1) / PIXEL);
        int rows = Math.max(1, (getHeight() + PIXEL - 1) / PIXEL);
        if (image == null || image.getWidth() != columns || image.getHeight() != rows) {
            image = PixelGradient.render(stops, columns, rows, bands, true, PixelGradient.Axis.DIAGONAL);
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            PixelGradient.paint(g, image, 0, 0, columns * PIXEL, rows * PIXEL);
        } finally {
            g.dispose();
        }
    }
}
