package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JButton;

/** Square pixel button; all behaviour stays standard {@link JButton}. */
final class PixelButton extends JButton {
    enum Variant { PRIMARY, SECONDARY, DANGER, ACCENT }

    private static final int FRAME = 3;
    private static final int OFFSET = 3;
    private Variant variant;

    PixelButton(String text, Variant variant) {
        super(text);
        this.variant = variant;
        setFont(KtuTheme.heading(16f));
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
    }

    void setVariant(Variant variant) {
        this.variant = variant;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        return new Dimension(metrics.stringWidth(getText()) + 2 * (FRAME + 10) + OFFSET,
                metrics.getHeight() + 2 * (FRAME + 4) + OFFSET);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            boolean enabled = isEnabled();
            boolean hover = enabled && getModel().isRollover();
            boolean pressed = enabled && getModel().isArmed();
            Color frame = enabled ? frameColor() : KtuTheme.FRAME;
            Color fill = enabled ? fillColor(hover) : KtuTheme.NAVY;
            Color text = enabled ? textColor() : KtuTheme.DIM;
            int width = getWidth() - OFFSET;
            int height = getHeight() - OFFSET;
            int shift = pressed ? OFFSET : 0;
            if (!pressed && enabled && (variant == Variant.PRIMARY || variant == Variant.ACCENT)) {
                g.setColor(Color.BLACK);
                g.fillRect(OFFSET, OFFSET, width, height);
            }
            g.translate(shift, shift);
            g.setColor(frame);
            g.fillRect(0, 0, width, height);
            g.setColor(fill);
            g.fillRect(FRAME, FRAME, width - 2 * FRAME, height - 2 * FRAME);
            g.setFont(getFont());
            g.setColor(text);
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(getText(), (width - metrics.stringWidth(getText())) / 2,
                    (height - metrics.getHeight()) / 2 + metrics.getAscent());
        } finally {
            g.dispose();
        }
    }

    private Color frameColor() {
        return switch (variant) {
            case PRIMARY, SECONDARY -> Color.WHITE;
            case DANGER -> KtuTheme.CRIMSON;
            case ACCENT -> KtuTheme.MAGENTA;
        };
    }

    private Color fillColor(boolean hover) {
        return switch (variant) {
            case PRIMARY -> hover ? KtuTheme.TEXT : Color.WHITE;
            case ACCENT -> hover ? new Color(0xFF2AC8) : KtuTheme.MAGENTA;
            case SECONDARY, DANGER -> hover ? KtuTheme.PANEL : KtuTheme.NAVY;
        };
    }

    private Color textColor() {
        return switch (variant) {
            case PRIMARY -> KtuTheme.NAVY;
            case SECONDARY, ACCENT -> Color.WHITE;
            case DANGER -> new Color(0xFF6F8F);
        };
    }
}
