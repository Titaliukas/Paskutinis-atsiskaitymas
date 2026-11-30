package lt.ktu.paskutinisatsiskaitymas.application;

final class CooldownState implements MatchState {
    @Override
    public void enter(MatchController match) {
        match.session().clearCombatEffects();
        match.startPhaseTimer(5);
    }

    @Override
    public void advance(MatchController match, double seconds) {
        match.advanceGameplay(seconds);
        if (match.phaseTimerElapsed(seconds)) {
            match.requestState(new WaveWarningState());
        }
    }

    @Override
    public MatchPhase phase() { return MatchPhase.COOLDOWN; }
}
