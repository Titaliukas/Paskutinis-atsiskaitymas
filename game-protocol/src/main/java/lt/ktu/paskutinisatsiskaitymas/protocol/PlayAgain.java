package lt.ktu.paskutinisatsiskaitymas.protocol;

/** An explicit host request to restart after the specified round. */
public record PlayAgain(long round) implements Message {
    public PlayAgain {
        if (round < 0) {
            throw new IllegalArgumentException("Round cannot be negative");
        }
    }
}
