package lt.ktu.paskutinisatsiskaitymas.application;

final class NpcWaveState implements MatchState {
    @Override
    public void enter(MatchController match) { match.beginNpcWave(); }

    @Override
    public void advance(MatchController match, double seconds) {
        match.advanceGameplay(seconds);
        if (!match.session().hasLivingNpcs()) {
            match.requestState(new CooldownState());
        }
    }

    @Override
    public MatchPhase phase() { return MatchPhase.NPC_WAVE; }
}
