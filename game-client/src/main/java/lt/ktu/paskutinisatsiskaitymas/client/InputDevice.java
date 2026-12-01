package lt.ktu.paskutinisatsiskaitymas.client;

import com.studiohartman.jamepad.ControllerManager;
import java.awt.Component;
import java.util.List;

/** Input devices offered in the connection form; the single place that picks the matching adapter. */
enum InputDevice {
    KEYBOARD("Keyboard", false),
    XBOX("Xbox controller", true),
    PLAYSTATION("PlayStation controller", true),
    EIGHT_BIT_DO("8BitDo controller", true);

    private final String label;
    private final boolean gamepad;

    InputDevice(String label, boolean gamepad) {
        this.label = label;
        this.gamepad = gamepad;
    }

    boolean gamepad() {
        return gamepad;
    }

    /** Creates and starts the adapter. Gamepad devices need an initialised manager. */
    InputSource create(Component keyboardSource, ControllerManager manager) {
        return switch (this) {
            case KEYBOARD -> new KeyboardInputAdapter(keyboardSource);
            case XBOX -> started(new XboxInputAdapter(manager));
            case PLAYSTATION -> started(new PlayStationInputAdapter(manager));
            case EIGHT_BIT_DO -> started(new EightBitDoInputAdapter(manager));
        };
    }

    /** Button guide for the device, shown when it is selected. */
    String controlsHint() {
        return switch (this) {
            case KEYBOARD -> "Keyboard: A/D or arrows move, Space/W/Up jump, J ranged, K melee, L Examinator, S/Down prone";
            case XBOX -> "Xbox: left stick move, A jump, X ranged, B melee, Y Examinator, D-pad Down prone";
            case PLAYSTATION -> "PlayStation: left stick move, Cross jump, Square ranged, Circle melee, Triangle Examinator, D-pad Down prone";
            case EIGHT_BIT_DO -> "8BitDo: left stick move, bottom face button jump, "
                    + "left face button/right shoulder ranged, right face button/left shoulder melee, top face Examinator, D-pad Down prone";
        };
    }

    /** One line of the settings control guide. */
    record ControlRow(String binding, String action) { }

    /** Binding to action rows for the settings guide. */
    List<ControlRow> controls() {
        return switch (this) {
            case KEYBOARD -> List.of(new ControlRow("A/D, Left/Right", "Move"),
                    new ControlRow("Space, W, Up", "Jump"), new ControlRow("J", "Ranged attack"),
                    new ControlRow("K", "Melee attack"), new ControlRow("L", "Examinator"),
                    new ControlRow("S, Down", "Prone"));
            case XBOX -> List.of(new ControlRow("Left stick", "Move"), new ControlRow("A", "Jump"),
                    new ControlRow("X", "Ranged attack"), new ControlRow("B", "Melee attack"),
                    new ControlRow("Y", "Examinator"), new ControlRow("D-pad Down", "Prone"));
            case PLAYSTATION -> List.of(new ControlRow("Left stick", "Move"), new ControlRow("Cross", "Jump"),
                    new ControlRow("Square", "Ranged attack"), new ControlRow("Circle", "Melee attack"),
                    new ControlRow("Triangle", "Examinator"), new ControlRow("D-pad Down", "Prone"));
            case EIGHT_BIT_DO -> List.of(new ControlRow("Left stick", "Move"),
                    new ControlRow("Bottom face", "Jump"),
                    new ControlRow("Left face, Right shoulder", "Ranged attack"),
                    new ControlRow("Right face, Left shoulder", "Melee attack"),
                    new ControlRow("Top face", "Examinator"), new ControlRow("D-pad Down", "Prone"));
        };
    }

    private static InputSource started(GamepadInputAdapter adapter) {
        adapter.start();
        return adapter;
    }

    @Override
    public String toString() {
        return label;
    }
}
