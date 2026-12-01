package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.swing.JSlider;
import javax.swing.plaf.basic.BasicSliderUI;

/** Slider with a stepped-gradient fill and a square thumb. Fill colours come from a client property. */
final class PixelSliderUI extends BasicSliderUI {
    static final String PALETTE = "pixel.palette";
    private static final int TRACK = 12;
    private static final int STEP = 4;

    PixelSliderUI(JSlider slider) {
        super(slider);
    }

    @Override
    protected Dimension getThumbSize() {
        return new Dimension(12, 24);
    }

    @Override
    public void paintTrack(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            Rectangle track = trackRect;
            int y = track.y + (track.height - TRACK) / 2;
            g.setColor(slider.isEnabled() ? KtuTheme.FRAME : KtuTheme.PANEL);
            g.fillRect(track.x, y, track.width, TRACK);
            g.setColor(KtuTheme.PANEL);
            g.fillRect(track.x + 2, y + 2, track.width - 4, TRACK - 4);
            int fill = Math.max(0, thumbRect.x + thumbRect.width / 2 - track.x - 2);
            if (fill > 0 && slider.isEnabled()) {
                int columns = Math.max(1, fill / STEP);
                Color[] stops = palette();
                PixelGradient.paint(g, PixelGradient.render(stops, columns, 2, 6, false,
                        PixelGradient.Axis.HORIZONTAL), track.x + 2, y + 2, columns * STEP, TRACK - 4);
            }
        } finally {
            g.dispose();
        }
    }

    @Override
    public void paintThumb(Graphics g) {
        Rectangle thumb = thumbRect;
        g.setColor(slider.isEnabled() ? Color.WHITE : KtuTheme.DIM);
        g.fillRect(thumb.x, thumb.y, thumb.width, thumb.height);
        g.setColor(KtuTheme.NAVY);
        g.fillRect(thumb.x + thumb.width / 2 - 1, thumb.y + 4, 2, thumb.height - 8);
    }

    @Override
    public void paintFocus(Graphics g) {
        // The thumb already shows focus through the arrow keys; no outline needed.
    }

    private Color[] palette() {
        return slider.getClientProperty(PALETTE) instanceof Color[] stops && stops.length >= 2
                ? stops : KtuTheme.BACKDROP;
    }
}
