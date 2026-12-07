package lt.ktu.paskutinisatsiskaitymas.application;

final class FinishedState implements MatchState {
    private final MatchController.Result outcome;

    FinishedState(MatchController.Result outcome) { this.outcome = outcome; }

    @Override
    public void enter(MatchController match) {
        match.finish(outcome);
        match.startPhaseTimer(2);
    }

    @Override
    public void advance(MatchController match, double seconds) {
        if (match.phaseTimerElapsed(seconds)) {
            match.requestState(new PostMatchStatsState());
        }
    }

    @Override
    public MatchPhase phase() { return MatchPhase.FINISHED; }
}
