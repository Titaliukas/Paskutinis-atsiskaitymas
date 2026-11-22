package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.domain.TrainingStat;

/** Parses one console expression. Only evaluation on the game-loop thread can change the session. */
public final class TrainingConsoleInterpreter {
    private static final String STAT_USAGE = "stat <health|speed|jump> <number|random>";

    private TrainingConsoleInterpreter() { }

    public static Expression parse(String line) {
        String command = line.strip().toLowerCase(Locale.ROOT);
        if (command.startsWith("/")) {
            command = command.substring(1).stripLeading();
        }
        String[] tokens = command.split("\\s+");
        if (tokens.length == 1 && tokens[0].equals("help")) {
            return new Help();
        }
        if (tokens.length == 1 && tokens[0].equals("reset")) {
            return new Reset();
        }
        if (tokens[0].equals("stat")) {
            if (tokens.length != 3) {
                throw new IllegalArgumentException("Usage " + STAT_USAGE);
            }
            TrainingStat stat = switch (tokens[1]) {
                case "health" -> TrainingStat.HEALTH;
                case "speed" -> TrainingStat.SPEED;
                case "jump" -> TrainingStat.JUMP;
                default -> throw new IllegalArgumentException("Choose health, speed, or jump");
            };
            return new SetStat(stat, parseValue(tokens[2]));
        }
        throw new IllegalArgumentException("Unknown command. Type help for available commands");
    }

    private static StatValue parseValue(String token) {
        if (token.equals("random")) {
            return new RandomValue();
        }
        try {
            return new FixedValue(TrainingStat.requirePercent(Integer.parseInt(token)));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Enter a whole number or random", exception);
        }
    }

    public sealed interface Expression permits Help, Reset, SetStat {
        String evaluate(GameSession session, UUID playerId);
    }

    private record Help() implements Expression {
        @Override
        public String evaluate(GameSession session, UUID playerId) {
            return "help, reset, " + STAT_USAGE + " ("
                    + TrainingStat.MIN_PERCENT + "–" + TrainingStat.MAX_PERCENT + "%)";
        }
    }

    private record Reset() implements Expression {
        @Override
        public String evaluate(GameSession session, UUID playerId) {
            session.resetTrainingPlayer(playerId);
            return "Returned to spawn and restored your confirmed stats";
        }
    }

    private record SetStat(TrainingStat stat, StatValue value) implements Expression {
        @Override
        public String evaluate(GameSession session, UUID playerId) {
            int percent = value.evaluate();
            session.setTrainingStat(playerId, stat, percent);
            return stat.name().toLowerCase(Locale.ROOT) + " set to " + percent + "%";
        }
    }

    private sealed interface StatValue permits FixedValue, RandomValue {
        int evaluate();
    }

    private record FixedValue(int percent) implements StatValue {
        @Override
        public int evaluate() {
            return percent;
        }
    }

    private record RandomValue() implements StatValue {
        @Override
        public int evaluate() {
            return ThreadLocalRandom.current().nextInt(TrainingStat.MIN_PERCENT, TrainingStat.MAX_PERCENT + 1);
        }
    }
}
