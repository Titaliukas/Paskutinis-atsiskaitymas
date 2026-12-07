package lt.ktu.paskutinisatsiskaitymas.application;

import java.util.List;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;

/** A host restart accepted by the lobby mediator, with the confirmed builds for the next round. */
public record RestartMatchCommand(long round, List<JoinPlayerCommand> players) implements GameCommand {
    public RestartMatchCommand {
        players = List.copyOf(players);
        if (round < 0 || players.size() < 2 || players.size() > GameConstants.MAX_PLAYERS
                || players.stream().map(JoinPlayerCommand::playerId).distinct().count() != players.size()
                || players.stream().map(JoinPlayerCommand::slot).distinct().count() != players.size()) {
            throw new IllegalArgumentException("Invalid restart roster or round");
        }
    }
}
