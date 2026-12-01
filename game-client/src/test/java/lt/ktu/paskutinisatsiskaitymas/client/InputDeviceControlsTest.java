package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InputDeviceControlsTest {
    @Test
    void everyDeviceListsTheSameSixActionsWithBindings() {
        List<String> actions = InputDevice.KEYBOARD.controls().stream()
                .map(InputDevice.ControlRow::action).toList();
        assertEquals(6, actions.size());
        for (InputDevice device : InputDevice.values()) {
            List<InputDevice.ControlRow> rows = device.controls();
            assertEquals(actions, rows.stream().map(InputDevice.ControlRow::action).toList(), device.name());
            rows.forEach(row -> assertFalse(row.binding().isBlank(), device.name()));
        }
    }
}
