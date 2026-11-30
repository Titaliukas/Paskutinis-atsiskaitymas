package lt.ktu.paskutinisatsiskaitymas.application;

final class FinishedState implements MatchState {
    private final MatchController.Result outcome;

    FinishedState(MatchController.Result outcome) { this.outcome = outcome; }

    @Override
    public void enter(MatchController match) { match.finish(outcome); }

    @Override
    public void advance(MatchController match, double seconds) { }

    @Override
    public MatchPhase phase() { return MatchPhase.FINISHED; }
}
