package lt.ktu.paskutinisatsiskaitymas.application;

final class PostMatchStatsState implements MatchState {
    @Override
    public void advance(MatchController match, double seconds) { }

    @Override
    public MatchPhase phase() { return MatchPhase.POST_MATCH_STATS; }
}
