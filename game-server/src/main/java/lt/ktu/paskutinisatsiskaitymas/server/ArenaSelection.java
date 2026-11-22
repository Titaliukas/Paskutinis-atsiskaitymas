package lt.ktu.paskutinisatsiskaitymas.server;

import lt.ktu.paskutinisatsiskaitymas.domain.Arena;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaDirector;
import lt.ktu.paskutinisatsiskaitymas.domain.CombatArenaBuilder;
import lt.ktu.paskutinisatsiskaitymas.domain.IArenaBuilder;
import lt.ktu.paskutinisatsiskaitymas.domain.TrainingArenaBuilder;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;

/** Builds an arena for a newly created lobby, with Combat as the fallback. */
final class ArenaSelection {
    private ArenaSelection() { }

    static Arena create(ArenaId arenaType) {
        IArenaBuilder builder = switch (arenaType == null ? ArenaId.COMBAT : arenaType) {
            case COMBAT -> new CombatArenaBuilder();
            case TRAINING -> new TrainingArenaBuilder();
        };
        return new ArenaDirector().construct(builder);
    }
}
