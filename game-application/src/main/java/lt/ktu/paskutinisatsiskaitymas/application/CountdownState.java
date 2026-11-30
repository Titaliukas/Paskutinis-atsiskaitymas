package lt.ktu.paskutinisatsiskaitymas.application;

final class CountdownState implements MatchState {
    @Override
    public void enter(MatchController match) { match.startPhaseTimer(3); }

    @Override
    public void advance(MatchController match, double seconds) {
        if (match.phaseTimerElapsed(seconds)) {
            match.requestState(new NpcWaveState());
        }
    }

    @Override
    public MatchPhase phase() { return MatchPhase.COUNTDOWN; }
}
