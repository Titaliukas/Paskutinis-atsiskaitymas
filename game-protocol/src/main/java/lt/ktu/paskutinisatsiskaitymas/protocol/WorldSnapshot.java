package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;
import java.util.Objects;

/** Authoritative state broadcast. It contains transport DTOs rather than domain entities. */
public record WorldSnapshot(long tick, ArenaSnapshot arena, List<PlayerSnapshot> players, List<ItemSnapshot> items,
        List<NPCSnapshot> npcs, List<AttackSnapshot> attacks,
        List<ProjectileSnapshot> projectiles, List<ExaminatorSnapshot> examinators, MatchSnapshot match) implements Message {
    public WorldSnapshot(long tick, ArenaSnapshot arena, List<PlayerSnapshot> players, List<ItemSnapshot> items,
            List<NPCSnapshot> npcs, List<AttackSnapshot> attacks, List<ProjectileSnapshot> projectiles) {
        this(tick, arena, players, items, npcs, attacks, projectiles, List.of());
    }

    public WorldSnapshot(long tick, ArenaSnapshot arena, List<PlayerSnapshot> players, List<ItemSnapshot> items,
            List<NPCSnapshot> npcs, List<AttackSnapshot> attacks, List<ProjectileSnapshot> projectiles,
            List<ExaminatorSnapshot> examinators) {
        this(tick, arena, players, items, npcs, attacks, projectiles, examinators,
                ArenaId.TRAINING.id().equals(arena.arenaType())
                        ? new MatchSnapshot(MatchSnapshot.Phase.TRAINING, 0, 0, List.of(), List.of(), null)
                        : new MatchSnapshot(MatchSnapshot.Phase.NPC_WAVE, 0, 1, List.of(), List.of(), null));
    }

    public WorldSnapshot {
        if (tick < 0) {
            throw new IllegalArgumentException("Snapshot tick cannot be negative");
        }
        Objects.requireNonNull(arena, "arena");
        Objects.requireNonNull(match, "match");
        players = List.copyOf(players);
        items = List.copyOf(items);
        npcs = List.copyOf(npcs);
        attacks = List.copyOf(attacks);
        projectiles = List.copyOf(projectiles);
        examinators = List.copyOf(examinators);
        List<PlayerSnapshot> roster = players;
        if (examinators.size() > 4 || examinators.stream().map(ExaminatorSnapshot::ownerId).distinct().count()
                != examinators.size() || examinators.stream().anyMatch(ability -> roster.stream()
                .noneMatch(player -> player.playerId().equals(ability.ownerId())))) {
            throw new IllegalArgumentException("Examinator owners must be distinct current players");
        }
        if (projectiles.stream().map(ProjectileSnapshot::id).distinct().count() != projectiles.size()) {
            throw new IllegalArgumentException("Projectile IDs must be unique");
        }
        if (npcs.stream().map(NPCSnapshot::id).distinct().count() != npcs.size()) {
            throw new IllegalArgumentException("NPC IDs must be unique");
        }
        if (players.size() > 4) {
            throw new IllegalArgumentException("A snapshot can contain at most four players");
        }
        if (ArenaId.TRAINING.id().equals(arena.arenaType()) != (match.phase() == MatchSnapshot.Phase.TRAINING)
                || match.eliminations().stream().anyMatch(eliminated -> roster.stream()
                        .anyMatch(player -> player.playerId().equals(eliminated.playerId())))
                || match.upcomingSpawns().stream().anyMatch(spawn -> spawn.x() < 0 || spawn.x() >= arena.width()
                        || spawn.y() < 0 || spawn.y() >= arena.height())) {
            throw new IllegalArgumentException("Match presentation does not match the world");
        }
    }
}
