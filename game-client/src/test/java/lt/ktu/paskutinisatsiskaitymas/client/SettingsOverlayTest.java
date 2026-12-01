package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SettingsOverlayTest {
    private final List<String> events = new ArrayList<>();

    private SettingsOverlay overlay() {
        return new SettingsOverlay("Alice", List.of(InputDevice.KEYBOARD, InputDevice.XBOX),
                () -> events.add("save"), () -> events.add("cancel"), () -> events.add("leave"));
    }

    @Test
    void opensWithCurrentStateAndKeepsTheNicknameLockedInRooms() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsOverlay overlay = overlay();
            assertFalse(overlay.isOpen());
            overlay.open(true, InputDevice.XBOX, false, true, true);
            assertTrue(overlay.isOpen());
            assertTrue(overlay.fullscreenSelected());
            assertEquals(InputDevice.XBOX, overlay.selectedDevice());
            assertFalse(find(overlay, JTextField.class).isEnabled());
            assertTrue(find(overlay, "Leave room").isVisible());
            overlay.close();
            assertFalse(overlay.isOpen());
            overlay.open(false, InputDevice.KEYBOARD, true, false, true);
            assertTrue(find(overlay, JTextField.class).isEnabled());
            assertFalse(find(overlay, "Leave room").isVisible());
            assertFalse(overlay.fullscreenSelected());
        });
    }

    @Test
    void saveKeepsTheNicknameButCancelDiscardsEditsOnNextOpen() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsOverlay overlay = overlay();
            overlay.open(false, InputDevice.KEYBOARD, true, false, true);
            JTextField field = find(overlay, JTextField.class);
            field.setText("Bob");
            find(overlay, "Cancel").doClick();
            overlay.open(false, InputDevice.KEYBOARD, true, false, true);
            assertEquals("Alice", field.getText());
            assertEquals("Alice", overlay.nickname());
            field.setText("Carol");
            find(overlay, "Save").doClick();
            assertEquals("Carol", overlay.nickname());
            find(overlay, "Leave room").doClick();
            assertEquals(List.of("cancel", "save", "leave"), events);
        });
    }

    @Test
    void displayToggleAndDeviceGuideFollowTheSelection() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SettingsOverlay overlay = overlay();
            overlay.open(false, InputDevice.KEYBOARD, true, false, true);
            find(overlay, "Fullscreen (F11)").doClick();
            assertTrue(overlay.fullscreenSelected());
            find(overlay, "Windowed").doClick();
            assertFalse(overlay.fullscreenSelected());
            overlay.showFullscreen(true);
            assertTrue(overlay.fullscreenSelected(), "F11 updates the toggle");

            assertTrue(labels(overlay).contains("A/D, Left/Right"));
            @SuppressWarnings("unchecked")
            JComboBox<InputDevice> devices = find(overlay, JComboBox.class);
            devices.setSelectedItem(InputDevice.XBOX);
            assertEquals(InputDevice.XBOX, overlay.selectedDevice());
            assertTrue(labels(overlay).contains("Left stick"));
            assertFalse(labels(overlay).contains("A/D, Left/Right"));
        });
    }

    private static <T extends Component> T find(Container root, Class<T> type) {
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container container) {
                try {
                    return find(container, type);
                } catch (AssertionError ignored) {
                    // keep searching siblings
                }
            }
        }
        throw new AssertionError("No " + type.getSimpleName());
    }

    private static PixelButton find(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof PixelButton button && text.equals(button.getText())) {
                return button;
            }
            if (child instanceof Container container) {
                try {
                    return find(container, text);
                } catch (AssertionError ignored) {
                    // keep searching siblings
                }
            }
        }
        throw new AssertionError("No button " + text);
    }

    private static List<String> labels(Container root) {
        List<String> result = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (child instanceof JLabel label) {
                result.add(label.getText());
            }
            if (child instanceof Container container) {
                result.addAll(labels(container));
            }
        }
        return result;
    }
}
