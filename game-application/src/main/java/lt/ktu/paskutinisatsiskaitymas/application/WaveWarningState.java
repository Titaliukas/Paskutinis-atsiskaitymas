package lt.ktu.paskutinisatsiskaitymas.application;

final class WaveWarningState implements MatchState {
    @Override
    public void enter(MatchController match) { match.startPhaseTimer(2); }

    @Override
    public void advance(MatchController match, double seconds) {
        match.advanceGameplay(seconds);
        if (match.phaseTimerElapsed(seconds)) {
            match.requestState(new NpcWaveState());
        }
    }

    @Override
    public MatchPhase phase() { return MatchPhase.WAVE_WARNING; }
}
