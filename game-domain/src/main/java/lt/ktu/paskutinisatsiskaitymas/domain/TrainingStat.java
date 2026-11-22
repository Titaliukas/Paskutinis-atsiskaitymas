package lt.ktu.paskutinisatsiskaitymas.domain;

/** Base stats a player can override for practice in Training. Values are percentages. */
public enum TrainingStat {
    HEALTH, SPEED, JUMP;

    public static final int MIN_PERCENT = 1;
    public static final int MAX_PERCENT = 1_000;

    public static int requirePercent(int percent) {
        if (percent < MIN_PERCENT || percent > MAX_PERCENT) {
            throw new IllegalArgumentException(
                    "Stat value must be between " + MIN_PERCENT + " and " + MAX_PERCENT);
        }
        return percent;
    }
}
