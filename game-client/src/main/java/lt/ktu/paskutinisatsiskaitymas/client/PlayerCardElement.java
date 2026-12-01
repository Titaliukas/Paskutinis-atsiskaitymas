package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.math.BigDecimal;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;

final class PlayerCardElement implements HudElement {
    private final int slot;

    PlayerCardElement(int slot) {
        if (slot < 0 || slot > 3) {
            throw new IllegalArgumentException("Player slot must be between 0 and 3");
        }
        this.slot = slot;
    }

    int slot() {
        return slot;
    }

    @Override
    public void draw(Graphics2D g, HudContext context) {
        PlayerSnapshot player = context.snapshot().players().stream()
                .filter(value -> value.slot() == slot).findFirst().orElse(null);
        if (player == null) {
            return;
        }
        double cardScale = slot < 2 ? context.hudScale() : Math.max(0.1, context.bottomScale());
        int width = Math.min(248, (int) ((context.width() - 3 * HudStyle.CARD_MARGIN) / (2 * cardScale)));
        double margin = slot < 2 ? HudStyle.CARD_MARGIN : HudStyle.CARD_MARGIN * cardScale;
        double x = slot % 2 == 0 ? margin : context.width() - margin - width * cardScale;
        double y = slot < 2 ? margin : context.height() - margin - HudStyle.CARD_HEIGHT * cardScale;
        Graphics2D card = (Graphics2D) g.create();
        try {
            card.translate(x, y);
            card.scale(cardScale, cardScale);
            drawCard(card, player, width, context);
        } finally {
            card.dispose();
        }
    }

    private void drawCard(Graphics2D g, PlayerSnapshot player, int width, HudContext context) {
        Color accent = CharacterPalette.accent(player.character());
        boolean local = player.playerId().equals(context.localPlayerId());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        int height = HudStyle.CARD_HEIGHT;
        g.setColor(HudStyle.CARD_BACKGROUND);
        g.fillRect(0, 0, width, height);
        Color frame = local ? Color.WHITE : accent;
        g.setColor(frame);
        g.fillRect(0, 0, width, 3);
        g.fillRect(0, height - 3, width, 3);
        g.fillRect(0, 0, 3, height);
        g.fillRect(width - 3, 0, 3, height);
        drawPortrait(g, 12, 14, 64, player.character(), context.assets());
        int textX = 88;
        int textWidth = width - 100;
        Font original = g.getFont();
        g.setFont(KtuTheme.body(24f));
        g.setColor(Color.WHITE);
        g.drawString(HudStyle.ellipsize(g, player.nickname(), textWidth), textX, 24);
        g.setFont(KtuTheme.heading(8f));
        String stress = BigDecimal.valueOf(player.stressLevel()).stripTrailingZeros().toPlainString();
        g.setColor(KtuTheme.TEXT);
        g.drawString(HudStyle.ellipsize(g, "Stress: " + stress, textWidth), textX, 40);
        g.drawString(HudStyle.ellipsize(g, context.examinatorStatus(player.playerId()), textWidth), textX, 54);
        drawHealth(g, player, textX, 60, textWidth);
        g.setColor(local ? Color.WHITE : accent);
        g.drawString("Player " + (player.slot() + 1) + (local ? " (you)" : ""), textX, 84);
        g.setFont(original);
    }

    /** Stepped gradient bar in the character's colours; the unfilled part stays dark. */
    private static void drawHealth(Graphics2D g, PlayerSnapshot player, int x, int y, int width) {
        int barHeight = 8;
        g.setColor(KtuTheme.PANEL);
        g.fillRect(x, y, width, barHeight);
        double fraction = player.maxHealth() <= 0 ? 0
                : Math.max(0, Math.min(1, player.health() / (double) player.maxHealth()));
        int filled = (int) Math.round((width - 2) * fraction);
        if (filled > 0) {
            int columns = Math.max(1, filled / 3);
            PixelGradient.paint(g, PixelGradient.render(CharacterPalette.gradient(player.character()),
                    columns, 2, 6, false, PixelGradient.Axis.HORIZONTAL), x + 1, y + 1, columns * 3, barHeight - 2);
        }
    }

    private static void drawPortrait(Graphics2D g, int x, int y, int size, String character, AssetManager assets) {
        g.setColor(KtuTheme.PANEL);
        g.fillRect(x, y, size, size);
        Image portrait = assets.getImage(character + "_PORTRAIT");
        if (portrait != null) {
            double scale = Math.min((double) size / portrait.getWidth(null), (double) size / portrait.getHeight(null));
            int width = (int) Math.round(portrait.getWidth(null) * scale);
            int height = (int) Math.round(portrait.getHeight(null) * scale);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(portrait, x + (size - width) / 2, y + (size - height) / 2, width, height, null);
        } else {
            g.setColor(Color.LIGHT_GRAY);
            g.fillOval(x + size / 3, y + size / 8, size / 3, size / 3);
            g.fillRect(x + size / 6, y + size / 2, size * 2 / 3, size * 3 / 8);
        }
    }
}