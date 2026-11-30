package lt.ktu.paskutinisatsiskaitymas.application;

/** The lifecycle and tick behavior of one match phase. */
public interface MatchState {
    default void enter(MatchController match) { }

    void advance(MatchController match, double seconds);

    default void exit(MatchController match) { }

    MatchPhase phase();
}
