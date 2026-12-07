package lt.ktu.paskutinisatsiskaitymas.protocol;

/** Sets a guest's readiness for the specified completed round. */
public record SetRematchReady(long round, boolean ready) implements Message {
    public SetRematchReady {
        if (round < 0) {
            throw new IllegalArgumentException("Round cannot be negative");
        }
    }
}
