package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import lt.ktu.paskutinisatsiskaitymas.client.MatchPresentation.Banner;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;

/** Shows the finalized Combat result and server-confirmed rematch controls on the EDT. */
final class PostMatchStatsPanel extends JPanel {
    private final JLabel waves = label("");
    private final JLabel eliminations = label("");
    private final JLabel readiness = label("");
    private final PixelButton ready = new PixelButton("Ready", PixelButton.Variant.SECONDARY);
    private final PixelButton playAgain = new PixelButton("Play Again", PixelButton.Variant.ACCENT);
    private final ResultArt result = new ResultArt();
    private boolean guestReady;
    private boolean canPlayAgain;
    private boolean busy;

    PostMatchStatsPanel(Consumer<Boolean> setReady, Runnable restart) {
        super(new BorderLayout(0, 12));
        setBackground(KtuTheme.NAVY);
        setBorder(KtuTheme.pixelBorder(KtuTheme.FRAME, 3, 16, 20));

        JLabel title = new JLabel("Match stats", SwingConstants.CENTER);
        title.setFont(KtuTheme.heading(24f));
        title.setForeground(KtuTheme.TEXT);
        add(title, BorderLayout.NORTH);
        add(result, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(0, 12));
        footer.setOpaque(false);
        JPanel stats = new JPanel(new GridLayout(2, 3, 8, 0));
        stats.setBorder(KtuTheme.pixelBorder(KtuTheme.FRAME, 2, 8, 12));
        stats.setBackground(KtuTheme.PANEL);
        stats.add(label("Waves reached"));
        stats.add(label("Players eliminated"));
        stats.add(label("Damage dealt"));
        stats.add(waves);
        stats.add(eliminations);
        stats.add(label("Unavailable"));
        footer.add(stats, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        actions.setOpaque(false);
        actions.add(readiness);
        actions.add(ready);
        actions.add(playAgain);
        footer.add(actions, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);

        ready.addActionListener(event -> setReady.accept(!guestReady));
        playAgain.addActionListener(event -> restart.run());
    }

    void showResult(MatchSnapshot match, UUID localPlayerId) {
        Banner banner = MatchOverlayElement.phaseBanner(match, localPlayerId);
        String outcome = banner.text() == null ? "No winner" : "Winner · " + banner.text();
        result.banner = new Banner(banner.art(), banner.text() == null ? null : outcome);
        result.getAccessibleContext().setAccessibleName(outcome);
        result.repaint();
        waves.setText(Integer.toString(match.waveNumber()));
        eliminations.setText(Integer.toString(match.eliminations().size()));
    }

    void showReadiness(LobbyState lobby, UUID localPlayerId) {
        boolean host = lobby.hostId().equals(localPlayerId);
        int readyCount = lobby.readyGuests().size();
        guestReady = lobby.readyGuests().contains(localPlayerId);
        canPlayAgain = host && readyCount > 0;
        ready.setVisible(!host);
        ready.setText(guestReady ? "Unready" : "Ready");
        ready.setVariant(guestReady ? PixelButton.Variant.PRIMARY : PixelButton.Variant.SECONDARY);
        playAgain.setVisible(host);
        readiness.setText(host ? "Ready guests · " + readyCount
                : guestReady ? "Ready for the next round" : "Ready up to play the next round");
        setBusy(busy);
    }

    void setBusy(boolean value) {
        busy = value;
        ready.setEnabled(!busy);
        playAgain.setEnabled(canPlayAgain && !busy);
    }

    private static JLabel label(String text) {
        JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setForeground(KtuTheme.PERIWINKLE);
        label.setFont(KtuTheme.body(24f));
        return label;
    }

    private static final class ResultArt extends JPanel {
        private Banner banner;

        private ResultArt() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            MatchOverlayElement.drawBanner((Graphics2D) graphics, AssetManager.getInstance(),
                    getWidth(), getHeight(), banner, 0);
        }
    }
}
