package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Objects;

/** A read-only view of one cell in a shared strip and the time it stays on screen. */
final class AnimationFrame {
    static final int CELL_SIZE = 128;
    // The standing figures occupy roughly 104 pixels. Scale all poses against that same height.
    private static final double STANDING_PIXELS = 104;

    private final BufferedImage cell;
    private final int groundAnchor;
    private final long durationNanos;

    AnimationFrame(BufferedImage cell, int groundAnchor, long durationNanos) {
        this.cell = Objects.requireNonNull(cell, "cell");
        if (durationNanos <= 0) {
            throw new IllegalArgumentException("Frame duration must be positive");
        }
        this.groundAnchor = groundAnchor;
        this.durationNanos = durationNanos;
    }

    long durationNanos() {
        return durationNanos;
    }

    AnimationFrame withDuration(long durationNanos) {
        return new AnimationFrame(cell, groundAnchor, durationNanos);
    }

    void draw(Graphics2D g, Rectangle2D standing, boolean facesRight) {
        double scale = standing.getHeight() / STANDING_PIXELS;
        double size = CELL_SIZE * scale;
        Rectangle2D bounds = new Rectangle2D.Double(standing.getCenterX() - size / 2,
                standing.getMaxY() - groundAnchor * scale, size, size);
        SpriteDrawing.draw(g, cell, bounds, facesRight);
    }
}
