package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;

/** Immutable arena dimensions and renderable platform geometry. */
public record ArenaSnapshot(String arenaType, double width, double height, List<PlatformSnapshot> platforms,
        SidePassageSnapshot sidePassage) {
    public ArenaSnapshot(String arenaType, double width, double height, List<PlatformSnapshot> platforms) {
        this(arenaType, width, height, platforms, null);
    }

    public ArenaSnapshot {
        ArenaId arena = ArenaId.fromId(arenaType);
        WireNumbers.positive(width, "width");
        WireNumbers.positive(height, "height");
        platforms = List.copyOf(platforms);
        if (sidePassage != null && (arena != ArenaId.COMBAT || sidePassage.supportY() > height)) {
            throw new IllegalArgumentException("Passage must be inside a Combat arena");
        }
    }
}
