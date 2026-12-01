package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyMember;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;

/** Waiting-room view; all actions go through the facade to the server mediator. EDT only. */
final class LobbyPanel extends JPanel {
    private static final String HALO = "lobby.halo";
    /** Empty or undecided seats: royal blue kept close to the navy background so it stays quiet. */
    private static final Color[] EMPTY_HALO = KtuTheme.muted(new Color[] {KtuTheme.ROYAL, KtuTheme.FRAME}, 0.4);
    private static final Color[] CORNERS = KtuTheme.muted(KtuTheme.BACKDROP, 0.5);
    private final JPanel roster = new JPanel(new GridLayout(1, 4, 12, 0));
    private final JButton start = new PixelButton("Start game", PixelButton.Variant.ACCENT);
    private final JLabel readiness = new JLabel();
    private boolean canStart;
    private boolean busy;

    LobbyPanel(Runnable startGame) {
        super(new BorderLayout(12, 16));
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        roster.setOpaque(false);
        JPanel players = new RosterStage(new GridBagLayout());
        players.setBackground(KtuTheme.NAVY);
        players.setBorder(BorderFactory.createLineBorder(KtuTheme.FRAME, 3));
        players.setBorder(BorderFactory.createCompoundBorder(players.getBorder(),
                BorderFactory.createEmptyBorder(20, 16, 20, 16)));
        GridBagConstraints row = new GridBagConstraints();
        row.weightx = 1;
        row.fill = GridBagConstraints.HORIZONTAL;
        players.add(roster, row);
        add(players, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(readiness);
        actions.add(start);
        add(actions, BorderLayout.SOUTH);
        start.setEnabled(false);
        start.addActionListener(event -> startGame.run());
    }

    void showLobby(LobbyState state, UUID localPlayerId) {
        roster.removeAll();
        for (int slot = 0; slot < 4; slot++) {
            int playerSlot = slot;
            LobbyMember member = state.members().stream().filter(value -> value.slot() == playerSlot)
                    .findFirst().orElse(null);
            roster.add(playerCard(member, state.hostId(), localPlayerId));
        }
        roster.revalidate();
        roster.repaint();
        roster.getParent().repaint();
        boolean host = state.hostId().equals(localPlayerId);
        boolean allConfirmed = state.members().stream().allMatch(member -> member.character() != null);
        boolean enoughPlayers = state.arenaType() == ArenaId.TRAINING || state.members().size() >= 2;
        start.setVisible(host);
        canStart = host && enoughPlayers && allConfirmed && state.phase() == LobbyState.Phase.WAITING;
        if (!enoughPlayers) {
            readiness.setText("Combat needs at least two confirmed players.");
        } else {
            readiness.setText(allConfirmed ? "Waiting for the host to start." : "Waiting for all players to choose.");
        }
        start.setEnabled(canStart && !busy);
    }

    void setBusy(boolean busy) {
        this.busy = busy;
        start.setEnabled(canStart && !busy);
    }

    private JPanel playerCard(LobbyMember member, UUID hostId, UUID localPlayerId) {
        boolean local = member != null && member.playerId().equals(localPlayerId);
        String character = member == null ? null : member.character();
        Color accent = character == null ? KtuTheme.FRAME : CharacterPalette.accent(character);
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBackground(KtuTheme.PANEL);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(local ? Color.WHITE : accent, 3),
                BorderFactory.createEmptyBorder(0, 8, 12, 8)));
        card.setPreferredSize(new Dimension(190, 250));
        card.putClientProperty(HALO, character == null ? EMPTY_HALO
                : KtuTheme.muted(CharacterPalette.gradient(character), 0.8));

        JLabel portrait = new PortraitLabel(character == null ? null : CharacterPalette.gradient(character));
        portrait.setForeground(KtuTheme.DIM);
        portrait.setFont(KtuTheme.heading(32f));
        if (character != null) {
            Image image = AssetManager.getInstance().getImage(character + "_PORTRAIT");
            if (image != null) {
                portrait.setText(null);
                portrait.setIcon(new ImageIcon(image.getScaledInstance(112, 112, Image.SCALE_FAST)));
            }
            portrait.getAccessibleContext().setAccessibleName(character + " portrait");
        } else {
            portrait.getAccessibleContext().setAccessibleName(member == null ? "Empty player slot" : "Choosing character");
        }
        card.add(portrait, BorderLayout.NORTH);

        JLabel nickname = new JLabel(member == null ? "Waiting for player" : member.nickname(), SwingConstants.CENTER);
        nickname.putClientProperty("html.disable", Boolean.TRUE);
        nickname.setForeground(member == null ? KtuTheme.DIM : Color.WHITE);
        nickname.setFont(KtuTheme.body(24f));
        if (member != null) {
            nickname.setToolTipText("Player: " + member.nickname());
        }
        card.add(nickname, BorderLayout.CENTER);

        boolean host = member != null && member.playerId().equals(hostId);
        String roleText = host ? local ? "Host · You" : "Host" : local ? "You" : "";
        if (member != null && member.character() == null) {
            roleText = roleText.isEmpty() ? "Choosing character" : roleText + " · Choosing character";
        }
        JLabel role = new JLabel(roleText.isEmpty() ? " " : roleText, SwingConstants.CENTER);
        role.setForeground(KtuTheme.PERIWINKLE);
        role.setFont(KtuTheme.body(24f));
        card.add(role, BorderLayout.SOUTH);
        return card;
    }

    /** Framed roster area: faint corner glows plus a dithered halo around each seat in that seat's colours. */
    private final class RosterStage extends JPanel {
        private static final int PIXEL = 4;
        private static final int REACH = 12;
        private BufferedImage image;
        private List<Object> key = List.of();

        private RosterStage(LayoutManager layout) {
            super(layout);
            setBackground(KtuTheme.NAVY);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            int columns = Math.max(1, (getWidth() + PIXEL - 1) / PIXEL);
            int rows = Math.max(1, (getHeight() + PIXEL - 1) / PIXEL);
            List<PixelGradient.Halo> halos = new ArrayList<>();
            List<Object> nextKey = new ArrayList<>(List.of(columns, rows));
            for (Component seat : roster.getComponents()) {
                if (seat instanceof JComponent card && card.getClientProperty(HALO) instanceof Color[] stops) {
                    Rectangle bounds = SwingUtilities.convertRectangle(roster, seat.getBounds(), this);
                    Rectangle cells = new Rectangle(bounds.x / PIXEL, bounds.y / PIXEL,
                            Math.max(1, bounds.width / PIXEL), Math.max(1, bounds.height / PIXEL));
                    halos.add(new PixelGradient.Halo(cells, stops));
                    nextKey.add(cells);
                    nextKey.add(List.of(stops));
                }
            }
            if (image == null || !nextKey.equals(key)) {
                image = PixelGradient.stage(CORNERS, KtuTheme.NAVY, columns, rows, 0.45, halos, REACH);
                key = nextKey;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                PixelGradient.paint(g, image, 0, 0, columns * PIXEL, rows * PIXEL);
            } finally {
                g.dispose();
            }
        }
    }

    /** Portrait label that also paints a dithered band in the character's colours along its top edge. */
    private static final class PortraitLabel extends JLabel {
        private static final int PIXEL = 6;
        private static final int BAND = 3 * PIXEL;
        private final Color[] stops;
        private BufferedImage image;

        private PortraitLabel(Color[] stops) {
            super("?", SwingConstants.CENTER);
            this.stops = stops;
            setBorder(BorderFactory.createEmptyBorder(BAND + 4, 0, 0, 0));
            setPreferredSize(new Dimension(112, 112 + BAND + 4));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (stops == null) {
                graphics.setColor(KtuTheme.FRAME);
                graphics.fillRect(0, 0, getWidth(), BAND);
                return;
            }
            int columns = Math.max(1, (getWidth() + PIXEL - 1) / PIXEL);
            if (image == null || image.getWidth() != columns) {
                image = PixelGradient.render(stops, columns, 3, 6, true, PixelGradient.Axis.HORIZONTAL);
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.clipRect(0, 0, getWidth(), BAND);
                PixelGradient.paint(g, image, 0, 0, columns * PIXEL, BAND);
            } finally {
                g.dispose();
            }
        }
    }
}
