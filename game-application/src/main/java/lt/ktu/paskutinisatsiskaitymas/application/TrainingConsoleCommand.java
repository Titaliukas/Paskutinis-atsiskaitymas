package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Evaluates one parsed expression for the player identified by the server. */
public record TrainingConsoleCommand(UUID playerId, TrainingConsoleInterpreter.Expression expression,
        Consumer<Result> reply) implements GameCommand {
    public TrainingConsoleCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(expression, "expression");
        Objects.requireNonNull(reply, "reply");
    }

    public record Result(boolean success, String message) { }
}
