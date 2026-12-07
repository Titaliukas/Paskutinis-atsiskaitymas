package lt.ktu.paskutinisatsiskaitymas.application;

public enum MatchPhase {
    STARTING(false, false),
    COUNTDOWN(false, false),
    NPC_WAVE(true, true),
    COOLDOWN(true, false),
    WAVE_WARNING(true, false),
    FINISHED(false, false),
    POST_MATCH_STATS(false, false),
    TRAINING(true, true);

    private final boolean jump;
    private final boolean combat;

    MatchPhase(boolean jump, boolean combat) {
        this.jump = jump;
        this.combat = combat;
    }

    boolean allowsJump() { return jump; }

    boolean allowsCombat() { return combat; }
}
