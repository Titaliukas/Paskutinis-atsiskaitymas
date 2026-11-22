package lt.ktu.paskutinisatsiskaitymas.protocol;

/** Feedback sent only to the client that submitted the console request. */
public record ConsoleResult(boolean success, String message) implements Message {
    public ConsoleResult {
        message = WireText.require(message, "message", 256);
    }
}
