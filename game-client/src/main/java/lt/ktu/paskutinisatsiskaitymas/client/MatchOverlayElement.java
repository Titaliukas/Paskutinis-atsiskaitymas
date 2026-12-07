package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.TextLayout;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.client.MatchPresentation.Banner;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot.Phase;

final class MatchOverlayElement implements HudElement {
    private static final int ART_WIDTH = 1600;
    private static final int ART_HEIGHT = 900;

    @Override
    public void draw(Graphics2D g, HudContext context) {
        var match = context.snapshot().match();
        // Leave the rooftop spawn marker visible above the warning banner.
        int phaseShiftY = match.phase() == Phase.WAVE_WARNING ? 135 : 0;
        drawBanner(g, context.assets(), context.width(), context.height(),
                phaseBanner(match, context.localPlayerId()), phaseShiftY);
        if (match.outcome() != null || match.phase() == Phase.TRAINING) {
            return;
        }
        Banner banner = context.matchBanner();
        // A quickly cleared wave can still be showing its banner when the cooldown appears above it.
        int shiftY = banner != null && banner.art() == StateArt.WAVE_START && match.phase() == Phase.COOLDOWN ? 200 : 0;
        drawBanner(g, context.assets(), context.width(), context.height(), banner, shiftY);
        UUID local = context.localPlayerId();
        if (isSpectator(match, local) || match.round() > 0 && local != null
                && context.snapshot().players().stream().noneMatch(player -> player.playerId().equals(local))) {
            drawSpectator(g, context);
        }
    }

    static Banner phaseBanner(MatchSnapshot match, UUID localPlayerId) {
        return switch (match.phase()) {
            case STARTING -> new Banner(StateArt.STARTING);
            case COUNTDOWN -> new Banner(switch ((int) Math.ceil(match.remainingSeconds())) {
                case 1 -> StateArt.COUNTDOWN_1;
                case 2 -> StateArt.COUNTDOWN_2;
                default -> StateArt.COUNTDOWN_3;
            });
            case COOLDOWN -> new Banner(StateArt.COOLDOWN, (int) Math.ceil(match.remainingSeconds()) + " s");
            case WAVE_WARNING -> new Banner(StateArt.WAVE_WARNING, Integer.toString(match.waveNumber() + 1));
            case FINISHED, POST_MATCH_STATS -> {
                var winner = match.outcome().winner();
                yield winner == null ? new Banner(StateArt.NO_WINNER)
                        : new Banner(winner.playerId().equals(localPlayerId) ? StateArt.VICTORY : StateArt.DEFEAT,
                                winner.nickname());
            }
            case NPC_WAVE, TRAINING -> null;
        };
    }

    static boolean isSpectator(MatchSnapshot match, UUID localPlayerId) {
        return match.outcome() == null && match.eliminations().stream()
                .anyMatch(player -> player.playerId().equals(localPlayerId));
    }

    static void drawBanner(Graphics2D g, AssetManager assets, int width, int height, Banner banner, int shiftY) {
        if (banner == null) {
            return;
        }
        Image image = assets.stateImage(banner.art());
        if (image == null) {
            return;
        }
        double scale = Math.min(width / (double) ART_WIDTH, height / (double) ART_HEIGHT);
        Graphics2D art = (Graphics2D) g.create();
        try {
            art.translate((width - ART_WIDTH * scale) / 2, (height - ART_HEIGHT * scale) / 2);
            art.scale(scale, scale);
            art.translate(0, shiftY);
            art.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            art.drawImage(image, 0, 0, null);
            if (banner.text() != null) {
                drawCenteredText(art, banner.text(), banner.art().textBounds());
            }
        } finally {
            art.dispose();
        }
    }

    private static void drawCenteredText(Graphics2D g, String text, Rectangle field) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, field.height);
        TextLayout layout = new TextLayout(text, font, g.getFontRenderContext());
        var bounds = layout.getBounds();
        double scale = Math.min(1, Math.min((field.width - 12) / bounds.getWidth(),
                (field.height - 6) / bounds.getHeight()));
        g.translate(field.getCenterX(), field.getCenterY());
        g.scale(scale, scale);
        g.setColor(Color.WHITE);
        layout.draw(g, (float) -bounds.getCenterX(), (float) -bounds.getCenterY());
    }

    private static void drawSpectator(Graphics2D g, HudContext context) {
        Image image = context.assets().stateImage(StateArt.SPECTATOR);
        if (image != null) {
            int width = (int) Math.round(192 * context.hudScale());
            int height = width / 4;
            g.drawImage(image, (context.width() - width) / 2, context.height() - height - HudStyle.CARD_MARGIN,
                    width, height, null);
        }
    }
}
