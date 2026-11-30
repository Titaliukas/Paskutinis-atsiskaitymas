package lt.ktu.paskutinisatsiskaitymas.application;

final class TrainingState implements MatchState {
    @Override
    public void advance(MatchController match, double seconds) { match.advanceGameplay(seconds); }

    @Override
    public MatchPhase phase() { return MatchPhase.TRAINING; }
}
