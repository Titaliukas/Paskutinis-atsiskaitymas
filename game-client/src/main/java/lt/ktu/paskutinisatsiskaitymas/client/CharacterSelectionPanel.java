package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.EnumMap;
import javax.swing.ButtonGroup;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.JSlider;
import javax.swing.SwingConstants;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.StatAllocation;

/** EDT-owned portrait picker. Programmatic selection never emits a user action. */
final class CharacterSelectionPanel extends JPanel {
    private static final Color BACKGROUND = KtuTheme.NAVY;
    private static final Color ACCENT = KtuTheme.PERIWINKLE;
    private static final int PIXEL = 6;
    private Color[] palette = CharacterPalette.gradient(SelectCharacter.DEFAULT_CHARACTER);
    private static final double GLOW_STRENGTH = 0.6;
    private static final double GLOW_TINT = 0.55;
    private BufferedImage strip;
    private BufferedImage glow;
    private final Map<String, JToggleButton> cards = new LinkedHashMap<>();
    private Consumer<String> selectionListener = character -> { };
    private String selectedCharacter = SelectCharacter.DEFAULT_CHARACTER;
    private final Map<SelectableStat, JSlider> sliders = new EnumMap<>(SelectableStat.class);
    private final Map<SelectableStat, JLabel> values = new EnumMap<>(SelectableStat.class);
    private final JLabel budget = new JLabel("", SwingConstants.CENTER);
    private final JLabel budgetHint = new JLabel(" ", SwingConstants.CENTER);
    private BiConsumer<SelectableStat, Integer> statChangeListener = (stat, value) -> { };
    private StatAllocation stats = StatAllocation.DEFAULT;
    private boolean synchronizing;

    CharacterSelectionPanel() {
        super(new GridBagLayout());
        setBackground(BACKGROUND);
        setPreferredSize(new Dimension(960, 540));
        setMinimumSize(new Dimension(640, 360));
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.insets = new Insets(0, 24, 4, 24);
        JLabel title = new JLabel("Choose your character", SwingConstants.CENTER);
        title.setFont(KtuTheme.heading(24f));
        title.setForeground(Color.WHITE);
        constraints.gridy = 0;
        add(title, constraints);
        JLabel hint = new JLabel("Choose a portrait and adjust your stats, then confirm your character.", SwingConstants.CENTER);
        hint.setForeground(KtuTheme.PERIWINKLE);
        hint.setFont(KtuTheme.body(24f));
        constraints.gridy = 1;
        constraints.insets = new Insets(0, 24, 8, 24);
        add(hint, constraints);

        JPanel row = new JPanel(new GridLayout(1, SelectCharacter.CHARACTERS.size(), 12, 0));
        row.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        AssetManager assets = AssetManager.getInstance();
        for (String character : SelectCharacter.CHARACTERS) {
            JToggleButton card = new CharacterCard(character, assets.getImage(character + "_PORTRAIT"));
            cards.put(character, card);
            group.add(card);
            row.add(card);
            card.addActionListener(event -> {
                if (isEnabled() && !selectedCharacter.equals(character)) {
                    setSelectedCharacter(character);
                    selectionListener.accept(character);
                }
            });
        }
        constraints.gridy = 2;
        constraints.insets = new Insets(0, 24, 8, 24);
        add(row, constraints);
        constraints.gridy = 3;
        constraints.insets = new Insets(0, 32, 0, 32);
        add(createStatsPanel(), constraints);
        setSelectedCharacter(selectedCharacter);
        setStats(stats);
    }

    private JPanel createStatsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints cell = new GridBagConstraints();
        cell.insets = new Insets(1, 0, 1, 8);
        cell.fill = GridBagConstraints.HORIZONTAL;
        for (SelectableStat stat : SelectableStat.values()) {
            cell.gridy = stat.ordinal();
            cell.gridx = 0;
            cell.weightx = 0;
            JLabel label = new JLabel(stat.label());
            label.setForeground(Color.WHITE);
            panel.add(label, cell);
            JSlider slider = new JSlider(50, 150, 100);
            slider.setUI(new PixelSliderUI(slider));
            slider.putClientProperty(PixelSliderUI.PALETTE, palette);
            slider.setOpaque(false);
            slider.setMinorTickSpacing(5);
            slider.setSnapToTicks(true);
            slider.setToolTipText("50–150%, steps of 5; shared 300-point budget");
            slider.getAccessibleContext().setAccessibleName(stat.label());
            label.setLabelFor(slider);
            sliders.put(stat, slider);
            cell.gridx = 1;
            cell.weightx = 1;
            panel.add(slider, cell);
            JLabel value = new JLabel("100%", SwingConstants.RIGHT);
            value.setPreferredSize(new Dimension(64, 24));
            value.setForeground(ACCENT);
            values.put(stat, value);
            cell.gridx = 2;
            cell.weightx = 0;
            panel.add(value, cell);
            slider.addChangeListener(event -> sliderChanged(stat));
        }
        cell.gridx = 0;
        cell.gridy = 3;
        cell.gridwidth = 3;
        budget.setForeground(Color.WHITE);
        panel.add(budget, cell);
        cell.gridy = 4;
        budgetHint.setForeground(ACCENT);
        panel.add(budgetHint, cell);
        return panel;
    }

    private void sliderChanged(SelectableStat stat) {
        if (synchronizing) {
            return;
        }
        if (!isEnabled()) {
            setStats(stats);
            return;
        }
        JSlider slider = sliders.get(stat);
        int requested = Math.round(slider.getValue() / 5f) * 5;
        int allowed = Math.min(150, stat.value(stats) + CharacterSelection.remainingPoints(stats));
        int value = Math.max(50, Math.min(requested, allowed));
        boolean blocked = requested > allowed;
        synchronizing = true;
        try {
            slider.setValue(value);
        } finally {
            synchronizing = false;
        }
        StatAllocation preview = stat.withValue(stats, value);
        showStats(preview);
        budgetHint.setText(blocked ? "Lower another stat to free points" : " ");
        if (!slider.getValueIsAdjusting() && !preview.equals(stats)) {
            stats = preview;
            statChangeListener.accept(stat, value);
            budgetHint.setText(blocked ? "Lower another stat to free points" : " ");
        }
    }

    void setStatChangeListener(BiConsumer<SelectableStat, Integer> listener) {
        statChangeListener = Objects.requireNonNull(listener, "listener");
    }

    void setStats(StatAllocation allocation) {
        CharacterSelection.validateStats(allocation);
        synchronizing = true;
        try {
            stats = allocation;
            sliders.forEach((stat, slider) -> {
                slider.setValueIsAdjusting(false);
                slider.setValue(stat.value(allocation));
            });
            showStats(allocation);
            budgetHint.setText(" ");
        } finally {
            synchronizing = false;
        }
    }

    private void showStats(StatAllocation allocation) {
        values.forEach((stat, label) -> label.setText(stat.value(allocation) + "%"));
        budget.setText("Points remaining: " + CharacterSelection.remainingPoints(allocation) + " / 150");
    }

    void setSelectionListener(Consumer<String> listener) {
        selectionListener = Objects.requireNonNull(listener, "listener");
    }

    void setSelectedCharacter(String character) {
        JToggleButton card = cards.get(character);
        if (card == null) {
            throw new IllegalArgumentException("Unknown character");
        }
        selectedCharacter = character;
        card.setSelected(true);
        palette = CharacterPalette.gradient(character);
        sliders.values().forEach(slider -> {
            slider.putClientProperty(PixelSliderUI.PALETTE, palette);
            slider.repaint();
        });
        strip = null;
        glow = null;
        repaint();
    }

    Color[] backgroundPalette() {
        return palette.clone();
    }

    /** Corner glows and a dithered band along the bottom edge, both in the selected character's colours. */
    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        int columns = Math.max(1, (getWidth() + PIXEL - 1) / PIXEL);
        int rows = Math.max(1, (getHeight() + PIXEL - 1) / PIXEL);
        if (glow == null || glow.getWidth() != columns || glow.getHeight() != rows) {
            glow = PixelGradient.cornerGlow(KtuTheme.muted(palette, GLOW_TINT), BACKGROUND, columns, rows,
                    GLOW_STRENGTH);
        }
        if (strip == null || strip.getWidth() != columns) {
            strip = PixelGradient.render(palette, columns, 3, 7, true, PixelGradient.Axis.HORIZONTAL);
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            PixelGradient.paint(g, glow, 0, 0, columns * PIXEL, rows * PIXEL);
            PixelGradient.paint(g, strip, 0, getHeight() - 3 * PIXEL, columns * PIXEL, 3 * PIXEL);
        } finally {
            g.dispose();
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        cards.values().forEach(card -> card.setEnabled(enabled));
        sliders.values().forEach(slider -> slider.setEnabled(enabled));
        if (!enabled) {
            setStats(stats);
        }
    }

    /** Standard Swing toggle semantics with a gradient card face and an explicit keyboard-focus outline. */
    private static final class CharacterCard extends JToggleButton {
        private static final int SHADOW = 6;
        private final Image portrait;
        private final Color[] colours;
        private BufferedImage face;

        private CharacterCard(String character, Image portrait) {
            super(character);
            this.portrait = portrait;
            this.colours = CharacterPalette.gradient(character);
            setPreferredSize(new Dimension(160, 168));
            setMinimumSize(new Dimension(112, 168));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setRolloverEnabled(true);
            setToolTipText("Select " + character);
            getAccessibleContext().setAccessibleName(character);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
                int width = getWidth() - SHADOW;
                int height = getHeight() - SHADOW;
                boolean active = isSelected() || getModel().isRollover() && isEnabled();
                if (isSelected()) {
                    g.setColor(KtuTheme.MAGENTA);
                    g.fillRect(SHADOW, SHADOW, width, height);
                }
                int columns = Math.max(1, width / PIXEL);
                int rows = Math.max(1, height / PIXEL);
                if (face == null || face.getWidth() != columns || face.getHeight() != rows) {
                    face = PixelGradient.render(colours, columns, rows, 6, true, PixelGradient.Axis.VERTICAL);
                }
                PixelGradient.paint(g, face, 0, 0, width, height);
                if (!active) {
                    g.setColor(new Color(11, 16, 48, 160));
                    g.fillRect(0, 0, width, height);
                }
                g.setColor(isSelected() ? Color.WHITE : KtuTheme.FRAME);
                g.fillRect(0, 0, width, 3);
                g.fillRect(0, height - 3, width, 3);
                g.fillRect(0, 0, 3, height);
                g.fillRect(width - 3, 0, 3, height);

                int size = Math.min(80, width - 32);
                int x = (width - size) / 2;
                int y = 16;
                g.setColor(BACKGROUND);
                g.fillRect(x - 3, y - 3, size + 6, size + 6);
                if (portrait != null) {
                    double scale = Math.min((double) size / portrait.getWidth(null),
                            (double) size / portrait.getHeight(null));
                    int portraitWidth = (int) Math.round(portrait.getWidth(null) * scale);
                    int portraitHeight = (int) Math.round(portrait.getHeight(null) * scale);
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                            RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g.drawImage(portrait, x + (size - portraitWidth) / 2, y + (size - portraitHeight) / 2,
                            portraitWidth, portraitHeight, null);
                } else {
                    g.setFont(KtuTheme.heading(32f));
                    g.setColor(Color.LIGHT_GRAY);
                    centered(g, width, "?", y + size / 2 + 12);
                }
                g.setColor(BACKGROUND);
                g.fillRect(3, 108, width - 6, 26);
                g.setFont(KtuTheme.heading(16f));
                g.setColor(isEnabled() ? Color.WHITE : KtuTheme.DIM);
                centered(g, width, getText(), 127);
                if (isSelected()) {
                    g.setFont(KtuTheme.body(18f));
                    g.setColor(Color.WHITE);
                    centered(g, width, "Selected", 152);
                }
            } finally {
                g.dispose();
            }
        }

        private static void centered(Graphics2D g, int width, String text, int baseline) {
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(text, (width - metrics.stringWidth(text)) / 2, baseline);
        }
    }
}
