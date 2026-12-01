package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Modal settings layer for the frame's glass pane: nickname, display mode and input device with a
 * device-specific control guide. EDT only. The window decides what saving, cancelling and leaving mean.
 */
final class SettingsOverlay extends JPanel {
    private final JTextField nickname;
    private final JComboBox<InputDevice> device = new JComboBox<>();
    private final PixelButton windowed = new PixelButton("Windowed", PixelButton.Variant.ACCENT);
    private final PixelButton fullscreen = new PixelButton("Fullscreen (F11)", PixelButton.Variant.SECONDARY);
    private final PixelButton leave = new PixelButton("Leave room", PixelButton.Variant.DANGER);
    private final PixelButton cancel = new PixelButton("Cancel", PixelButton.Variant.SECONDARY);
    private final PixelButton save = new PixelButton("Save", PixelButton.Variant.PRIMARY);
    private final JPanel guide = new JPanel(new GridLayout(0, 2, 12, 4));
    private String savedNickname;
    private boolean fullscreenSelected;

    SettingsOverlay(String initialNickname, List<InputDevice> devices, Runnable onSave, Runnable onCancel,
            Runnable onLeave) {
        super(new GridBagLayout());
        setOpaque(false);
        savedNickname = initialNickname;
        nickname = new JTextField(initialNickname, 20);
        nickname.getAccessibleContext().setAccessibleName("Nickname");
        devices.forEach(device::addItem);
        device.setUI(new PixelComboBoxUI());
        device.getAccessibleContext().setAccessibleName("Input device");
        device.addActionListener(event -> showGuide());

        PixelPanel dialog = new PixelPanel(new BorderLayout(0, 8), Color.WHITE, KtuTheme.MAGENTA);
        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Settings");
        title.setFont(KtuTheme.heading(24f));
        title.setForeground(Color.WHITE);
        form.add(left(title));
        form.add(Box.createVerticalStrut(8));
        form.add(left(label("Nickname", nickname)));
        form.add(nickname);
        form.add(Box.createVerticalStrut(8));
        JLabel displayLabel = new JLabel("Display");
        displayLabel.setForeground(KtuTheme.PERIWINKLE);
        form.add(left(displayLabel));
        JPanel modes = new JPanel(new GridLayout(1, 2, 8, 0));
        modes.setOpaque(false);
        modes.add(windowed);
        modes.add(fullscreen);
        form.add(modes);
        form.add(Box.createVerticalStrut(8));
        form.add(left(label("Input", device)));
        form.add(device);
        form.add(Box.createVerticalStrut(8));
        JLabel controls = new JLabel("Controls");
        controls.setForeground(KtuTheme.PERIWINKLE);
        form.add(left(controls));
        guide.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createDashedBorder(KtuTheme.FRAME, 3, 3),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        guide.setBackground(KtuTheme.PANEL);
        form.add(guide);
        dialog.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout());
        actions.setOpaque(false);
        actions.add(leave, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(cancel);
        right.add(save);
        actions.add(right, BorderLayout.EAST);
        dialog.add(actions, BorderLayout.SOUTH);
        add(dialog, new GridBagConstraints());

        windowed.addActionListener(event -> selectDisplay(false));
        fullscreen.addActionListener(event -> selectDisplay(true));
        save.addActionListener(event -> {
            savedNickname = nickname.getText();
            onSave.run();
        });
        cancel.addActionListener(event -> onCancel.run());
        leave.addActionListener(event -> onLeave.run());
        // Swallow mouse input so nothing underneath reacts while the overlay is open.
        addMouseListener(new MouseAdapter() { });
        addMouseMotionListener(new MouseAdapter() { });
        setFocusCycleRoot(true);
        setVisible(false);
        selectDisplay(false);
        showGuide();
    }

    /** Shows the overlay with the given current state; fields discarded by Cancel are reset here. */
    void open(boolean fullscreenNow, InputDevice current, boolean nicknameEditable, boolean inRoom,
            boolean leaveEnabled) {
        nickname.setText(savedNickname);
        nickname.setEnabled(nicknameEditable);
        nickname.setToolTipText(nicknameEditable ? null : "The nickname is fixed while you are in a room");
        device.setSelectedItem(current);
        selectDisplay(fullscreenNow);
        leave.setVisible(inRoom);
        leave.setEnabled(leaveEnabled);
        setVisible(true);
        revalidate();
        (nicknameEditable ? nickname : device).requestFocusInWindow();
    }

    void close() {
        setVisible(false);
    }

    boolean isOpen() {
        return isVisible();
    }

    String nickname() {
        return savedNickname;
    }

    InputDevice selectedDevice() {
        return (InputDevice) device.getSelectedItem();
    }

    boolean fullscreenSelected() {
        return fullscreenSelected;
    }

    /** Keeps the toggle in step with F11 while the overlay is open. */
    void showFullscreen(boolean value) {
        selectDisplay(value);
    }

    void setNicknameEditable(boolean editable) {
        nickname.setEnabled(editable);
    }

    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(new Color(6, 9, 24, 215));
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    private void selectDisplay(boolean value) {
        fullscreenSelected = value;
        windowed.setVariant(value ? PixelButton.Variant.SECONDARY : PixelButton.Variant.ACCENT);
        fullscreen.setVariant(value ? PixelButton.Variant.ACCENT : PixelButton.Variant.SECONDARY);
    }

    private void showGuide() {
        guide.removeAll();
        InputDevice selected = selectedDevice();
        if (selected != null) {
            for (InputDevice.ControlRow row : selected.controls()) {
                JLabel binding = new JLabel(row.binding());
                binding.setForeground(Color.WHITE);
                JLabel action = new JLabel(row.action());
                action.setForeground(KtuTheme.PERIWINKLE);
                guide.add(binding);
                guide.add(action);
            }
        }
        guide.revalidate();
        guide.repaint();
    }

    private static JLabel label(String text, JComponent target) {
        JLabel label = new JLabel(text);
        label.setForeground(KtuTheme.PERIWINKLE);
        label.setLabelFor(target);
        return label;
    }

    private static JComponent left(JComponent component) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.add(component);
        return row;
    }
}
