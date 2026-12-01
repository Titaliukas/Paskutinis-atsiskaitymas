package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;

/** Renders small stepped or Bayer-dithered gradients that are drawn scaled up with hard pixel edges. */
final class PixelGradient {
    enum Axis { HORIZONTAL, VERTICAL, DIAGONAL }

    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
    private static final int GLOW_BANDS = 6;

    private PixelGradient() { }

    /**
     * Quantises the gradient into {@code bands} colours. With {@code dithered}, pixels near a band edge
     * alternate between the two neighbouring bands following a fixed 4x4 pattern, so the result never shimmers.
     */
    static BufferedImage render(Color[] stops, int columns, int rows, int bands, boolean dithered, Axis axis) {
        if (stops.length < 2) {
            throw new IllegalArgumentException("A gradient needs at least two colours");
        }
        if (columns < 1 || rows < 1 || bands < 2) {
            throw new IllegalArgumentException("Gradient needs positive size and at least two bands");
        }
        int[] palette = new int[bands];
        for (int band = 0; band < bands; band++) {
            palette[band] = colourAt(stops, band / (double) (bands - 1)).getRGB();
        }
        BufferedImage image = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                double position = position(axis, x, y, columns, rows) * (bands - 1);
                int lower = (int) Math.floor(position);
                double fraction = position - lower;
                double threshold = dithered ? (BAYER[(y % 4) * 4 + x % 4] + 0.5) / 16.0 : 0.5;
                int band = Math.min(bands - 1, lower + (fraction > threshold ? 1 : 0));
                image.setRGB(x, y, palette[band]);
            }
        }
        return image;
    }

    /**
     * Two soft glows fading into {@code base}: the first stop in the top-left corner and the last stop in the
     * bottom-right corner. The fade is an ordered dither, so tinted pixels thin out instead of blending.
     */
    static BufferedImage cornerGlow(Color[] stops, Color base, int columns, int rows, double strength) {
        if (stops.length < 2) {
            throw new IllegalArgumentException("A gradient needs at least two colours");
        }
        if (columns < 1 || rows < 1) {
            throw new IllegalArgumentException("Glow needs a positive size");
        }
        int baseRgb = base.getRGB();
        int[] palette = new int[GLOW_BANDS];
        for (int band = 0; band < GLOW_BANDS; band++) {
            palette[band] = colourAt(stops, band / (double) (GLOW_BANDS - 1)).getRGB();
        }
        BufferedImage image = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                double u = x / (double) Math.max(1, columns - 1);
                double v = y / (double) Math.max(1, rows - 1);
                double intensity = Math.max(falloff(u, v), falloff(1 - u, 1 - v)) * strength;
                double threshold = (BAYER[(y % 4) * 4 + x % 4] + 0.5) / 16.0;
                image.setRGB(x, y, intensity > threshold
                        ? palette[(int) Math.round(u * (GLOW_BANDS - 1))] : baseRgb);
            }
        }
        return image;
    }

    /** A rectangle (in image cells) that radiates a dithered halo in its own colours. */
    record Halo(Rectangle cells, Color[] stops) { }

    /**
     * Corner glows in {@code cornerStops} plus a halo of up to {@code reach} cells around each rectangle.
     * Where glows overlap, the stronger one wins, so each halo keeps its own colours next to its card.
     */
    static BufferedImage stage(Color[] cornerStops, Color base, int columns, int rows, double cornerStrength,
            List<Halo> halos, int reach) {
        if (columns < 1 || rows < 1 || reach < 1) {
            throw new IllegalArgumentException("Stage needs a positive size and reach");
        }
        int baseRgb = base.getRGB();
        int[] cornerPalette = bands(cornerStops);
        List<int[]> haloPalettes = halos.stream().map(halo -> bands(halo.stops())).toList();
        BufferedImage image = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                double u = x / (double) Math.max(1, columns - 1);
                double v = y / (double) Math.max(1, rows - 1);
                double intensity = Math.max(falloff(u, v), falloff(1 - u, 1 - v)) * cornerStrength;
                int colour = cornerPalette[band(u)];
                for (int index = 0; index < halos.size(); index++) {
                    Rectangle card = halos.get(index).cells();
                    double distance = distance(x, y, card);
                    if (distance > 0 && distance < reach) {
                        double strength = (1 - distance / reach) * 0.9;
                        if (strength > intensity) {
                            intensity = strength;
                            double across = (x - card.x) / (double) Math.max(1, card.width);
                            colour = haloPalettes.get(index)[band(Math.max(0, Math.min(1, across)))];
                        }
                    }
                }
                double threshold = (BAYER[(y % 4) * 4 + x % 4] + 0.5) / 16.0;
                image.setRGB(x, y, intensity > threshold ? colour : baseRgb);
            }
        }
        return image;
    }

    private static int[] bands(Color[] stops) {
        if (stops.length < 2) {
            throw new IllegalArgumentException("A gradient needs at least two colours");
        }
        int[] palette = new int[GLOW_BANDS];
        for (int band = 0; band < GLOW_BANDS; band++) {
            palette[band] = colourAt(stops, band / (double) (GLOW_BANDS - 1)).getRGB();
        }
        return palette;
    }

    private static int band(double position) {
        return (int) Math.round(position * (GLOW_BANDS - 1));
    }

    private static double distance(int x, int y, Rectangle card) {
        int dx = Math.max(Math.max(card.x - x, 0), x - (card.x + card.width - 1));
        int dy = Math.max(Math.max(card.y - y, 0), y - (card.y + card.height - 1));
        return Math.hypot(dx, dy);
    }

    private static double falloff(double u, double v) {
        return Math.max(0, 1 - Math.hypot(u, v * 1.4) / 0.75);
    }

    /** Draws the image scaled with nearest-neighbour sampling. */
    static void paint(Graphics2D g, BufferedImage image, int x, int y, int width, int height) {
        Object previous = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(image, x, y, width, height, null);
        if (previous != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, previous);
        }
    }

    private static double position(Axis axis, int x, int y, int columns, int rows) {
        double horizontal = x / (double) Math.max(1, columns - 1);
        double vertical = y / (double) Math.max(1, rows - 1);
        return switch (axis) {
            case HORIZONTAL -> horizontal;
            case VERTICAL -> vertical;
            case DIAGONAL -> horizontal * 0.75 + vertical * 0.25;
        };
    }

    private static Color colourAt(Color[] stops, double t) {
        double scaled = Math.min(t, 1.0) * (stops.length - 1);
        int index = Math.min((int) Math.floor(scaled), stops.length - 2);
        double fraction = scaled - index;
        Color from = stops[index];
        Color to = stops[index + 1];
        return new Color(
                (int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * fraction),
                (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * fraction),
                (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * fraction));
    }
}
