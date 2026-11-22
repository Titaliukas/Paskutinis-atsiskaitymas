package lt.ktu.paskutinisatsiskaitymas.protocol;

/** One line of console input. The server derives the player identity from the connection. */
public record ConsoleRequest(String line) implements Message {
    public static final int MAX_LINE_LENGTH = 128;

    public ConsoleRequest {
        line = WireText.require(line, "line", MAX_LINE_LENGTH);
    }
}
