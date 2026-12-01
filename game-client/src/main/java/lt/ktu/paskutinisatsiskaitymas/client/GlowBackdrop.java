package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.image.BufferedImage;
import javax.swing.JPanel;

/** Navy container that can paint subtle dithered corner glows behind non-opaque children. */
final class GlowBackdrop extends JPanel {
    private static final int PIXEL = 6;
    private static final double STRENGTH = 0.6;
    /** Share of the glow colour mixed into navy; keeps text on top readable. */
    private static final double TINT = 0.55;
    private static final Color[] STOPS = KtuTheme.muted(KtuTheme.BACKDROP, TINT);
    private boolean glow;
    private BufferedImage image;

    GlowBackdrop(LayoutManager layout) {
        super(layout);
        setOpaque(true);
        setBackground(KtuTheme.NAVY);
    }

    void setGlow(boolean glow) {
        if (this.glow != glow) {
            this.glow = glow;
            repaint();
        }
    }

    boolean glowing() {
        return glow;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (!glow) {
            return;
        }
        int columns = Math.max(1, (getWidth() + PIXEL - 1) / PIXEL);
        int rows = Math.max(1, (getHeight() + PIXEL - 1) / PIXEL);
        if (image == null || image.getWidth() != columns || image.getHeight() != rows) {
            image = PixelGradient.cornerGlow(STOPS, KtuTheme.NAVY, columns, rows, STRENGTH);
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            PixelGradient.paint(g, image, 0, 0, columns * PIXEL, rows * PIXEL);
        } finally {
            g.dispose();
        }
    }
}
