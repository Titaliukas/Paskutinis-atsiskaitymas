package lt.ktu.paskutinisatsiskaitymas.application;

final class StartingState implements MatchState {
    @Override
    public void enter(MatchController match) {
        var session = match.session();
        session.npcControllerIds().forEach(session::removeNPC);
        match.startPhaseTimer(2);
    }

    @Override
    public void advance(MatchController match, double seconds) {
        if (match.phaseTimerElapsed(seconds)) {
            match.requestState(new CountdownState());
        }
    }

    @Override
    public MatchPhase phase() { return MatchPhase.STARTING; }
}
