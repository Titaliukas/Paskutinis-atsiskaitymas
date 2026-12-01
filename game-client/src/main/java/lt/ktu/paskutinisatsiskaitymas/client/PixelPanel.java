package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.LayoutManager;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/** Navy panel with a square frame and a hard offset shadow painted inside its own bounds. */
final class PixelPanel extends JPanel {
    static final int FRAME = 4;
    static final int SHADOW = 6;
    private final Color frame;
    private final Color shadow;

    PixelPanel(LayoutManager layout, Color frame, Color shadow) {
        super(layout);
        this.frame = frame;
        this.shadow = shadow;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(FRAME + 10, FRAME + 14, FRAME + 10 + SHADOW, FRAME + 14 + SHADOW));
    }

    @Override
    protected void paintComponent(Graphics g) {
        int width = getWidth() - SHADOW;
        int height = getHeight() - SHADOW;
        if (shadow != null) {
            g.setColor(shadow);
            g.fillRect(SHADOW, SHADOW, width, height);
        }
        g.setColor(KtuTheme.NAVY);
        g.fillRect(0, 0, width, height);
        g.setColor(frame);
        g.fillRect(0, 0, width, FRAME);
        g.fillRect(0, height - FRAME, width, FRAME);
        g.fillRect(0, 0, FRAME, height);
        g.fillRect(width - FRAME, 0, FRAME, height);
    }
}
