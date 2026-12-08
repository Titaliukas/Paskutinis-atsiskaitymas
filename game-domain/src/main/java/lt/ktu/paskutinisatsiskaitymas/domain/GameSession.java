package lt.ktu.paskutinisatsiskaitymas.domain;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

/** Single authoritative match aggregate. Callers must confine mutation to the game-loop thread. */
public final class GameSession {
    private final UUID id;
    private final Arena arenaTemplate;
    private final Arena arena;
    private final PlayerTargets characters = new PlayerTargets();
    private final Map<UUID, Player> spectators = new LinkedHashMap<>();
    private final NpcTargets NPCs = new NpcTargets();
    private final Map<UUID, Examinator> examinators = new LinkedHashMap<>();
    private final Map<Integer, NPCBehaviorController> NPCControllers = new LinkedHashMap<>();
    private final Map<Integer, UUID> targetCharacters = new LinkedHashMap<>();
    private final Projectiles projectiles = new Projectiles();
    private long nextTargetId = 1;
    private final ItemFactory itemFactory = new ItemFactory();
    private final Map<UUID, Item> activeItems = new LinkedHashMap<>();
    private final Random random = new Random();
    private double sinceLastItemSpawn;
    private final List<GameEventListener> listeners = new CopyOnWriteArrayList<>();
    private final Map<UUID, Attack> activeAttacks = new LinkedHashMap<>();

    public GameSession(UUID id, Arena arena) {
        this(id, arena, true);
    }

    public static GameSession awaitingNpcWave(UUID id, Arena arena) {
        return new GameSession(id, arena, false);
    }

    private GameSession(UUID id, Arena arena, boolean spawnInitialNpcs) {
        this.id = Objects.requireNonNull(id, "id");
        arenaTemplate = Objects.requireNonNull(arena, "arena");
        this.arena = new Arena(arena.name(), arena.type(), arena.width(), arena.height(),
                arena.platforms().stream().map(Platform::clone).toList(), arena.playerSpawns(),
                arena.npcSpawns(), arena.groundY(), arena.sidePassage());
        if (spawnInitialNpcs) {
            spawnArenaNpcs();
        }
    }

    /** Creates an empty round from the original arena, including its initial platform positions. */
    public GameSession freshCombatRound() {
        return awaitingNpcWave(UUID.randomUUID(), arenaTemplate);
    }

    public static GameSession createDefault() {
        return new GameSession(UUID.randomUUID(), new ArenaDirector().construct(new CombatArenaBuilder()));
    }
    
    public void addPlayer(Player player, int slot, CharacterType characterType) {
        addPlayer(player, slot, characterType, CharacterBuild.DEFAULT);
    }

    public void addPlayer(Player player, int slot, CharacterType characterType, CharacterBuild build) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(characterType, "characterType");
        Objects.requireNonNull(build, "build");

        if (characters.size() + spectators.size() >= GameConstants.MAX_PLAYERS) {
            throw new IllegalStateException("The match already has four players");
        }

        if (characters.containsKey(player.id()) || spectators.containsKey(player.id())
                || characters.values().stream()
                        .anyMatch(character -> character.state().slot() == slot)) {
            throw new IllegalArgumentException("Player ID and slot must be unique");
        }

        if (nextTargetId > Integer.MAX_VALUE) {
            throw new IllegalStateException("Session target identities exhausted");
        }

        if (slot < 0 || slot >= arena.playerSpawns().size()) {
            throw new IllegalArgumentException("Player slot must be between 0 and 3");
        }

        characters.add(new GameCharacter(
                UUID.randomUUID(),
                player,
                slot,
                arena.playerSpawns().get(slot),
                true,
                characterType,
                build
        ));

        GameCharacter joined = characters.get(player.id());
        examinators.put(player.id(), new Examinator(joined, List.of(characters, NPCs, projectiles), arena));
        targetCharacters.put((int) nextTargetId++, joined.id());
        publish(new PlayerJoinedEvent(player.id(), player.nickname()));
    }

    public void removePlayer(UUID playerId) {
        GameCharacter removed = removeCharacter(playerId);
        Player leaving = removed == null ? spectators.remove(playerId) : new Player(playerId, removed.state().nickname());
        if (leaving != null) {
            publish(new PlayerLeftEvent(leaving.id(), leaving.nickname()));
        }
    }

    public void eliminatePlayer(UUID playerId) {
        GameCharacter removed = removeCharacter(playerId);
        if (removed != null) {
            spectators.put(playerId, new Player(playerId, removed.state().nickname()));
            activeAttacks.values().removeIf(attack -> attack.sourceId().equals(playerId));
        }
    }

    private GameCharacter removeCharacter(UUID playerId) {
        GameCharacter removed = characters.remove(Objects.requireNonNull(playerId, "playerId"));
        if (removed != null) {
            examinators.remove(playerId);
            Integer targetId = targetCharacters.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(removed.id())).map(Map.Entry::getKey)
                    .findFirst().orElseThrow();
            targetCharacters.remove(targetId);
            projectiles.removeTarget(targetId);
            NPCControllers.values().forEach(controller -> controller.clearTarget(targetId));
        }
        return removed;
    }

    public void clearCombatEffects() {
        examinators.values().forEach(Examinator::finish);
        activeAttacks.clear();
        projectiles.clear();
    }

    public void resetTrainingPlayer(UUID playerId) {
        trainingCharacter(playerId).resetTraining();
    }

    public void setTrainingStat(UUID playerId, TrainingStat stat, int percent) {
        trainingCharacter(playerId).setTrainingStat(stat, TrainingStat.requirePercent(percent));
    }

    private GameCharacter trainingCharacter(UUID playerId) {
        if (arena.type() != ArenaType.TRAINING) {
            throw new IllegalArgumentException("The console is available only in Training");
        }
        GameCharacter character = characters.get(playerId);
        if (character == null) {
            throw new IllegalArgumentException("Your character is no longer in the arena");
        }
        return character;
    }

    public void subscribe(GameEventListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void unsubscribe(GameEventListener listener) {
        listeners.remove(listener);
    }

    private void publish(GameEvent event) {
        for (GameEventListener listener : listeners) {
            try {
                listener.onEvent(event);
            } catch (RuntimeException exception) {
                System.getLogger(GameSession.class.getName())
                        .log(System.Logger.Level.ERROR, "Game event listener failed", exception);
            }
        }
    }

    public void advance(Map<UUID, MovementInput> inputByPlayer, double seconds) {
        Objects.requireNonNull(inputByPlayer, "inputByPlayer");
        NPCGeometry.positive(seconds, "seconds");
        applyPostures(inputByPlayer);
        advancePlatforms(inputByPlayer, seconds);
        for (Map.Entry<UUID, GameCharacter> entry : characters.entrySet()) {
            entry.getValue().advance(inputByPlayer.getOrDefault(entry.getKey(), MovementInput.NONE), arena, seconds);
        }
        examinators.values().forEach(examinator -> examinator.update(seconds));
        projectiles.removeInactive();
        spawnItemIfDue(seconds, random);
        resolveItemCollisions();
        activeAttacks.values().removeIf(attack -> attack.update(characters.view(), NPCs.values(), arena, seconds));
        // STRATEGY-REPORT R5 BEGIN: The existing owner tick selects, delegates, integrates, and resolves.
        List<NPCTarget> targets = npcTargets();
        for (Map.Entry<Integer, NPC> entry : NPCs.entrySet()) {
            NPC npc = entry.getValue();
            NPCBehaviorController controller = NPCControllers.get(entry.getKey());
            controller.update(targets, seconds);
            NPCTarget target = targets.stream().filter(value -> value.id().equals(npc.state().targetId()))
                    .findFirst().orElse(null);
            NPCAction action = npc.advance(arena, target, seconds);
            if (action.hasAttackRequest()) {
                controller.onAttackResolved(resolveNPCAction(entry.getKey(), action));
            }
            if (action.hasThrowRequest()) {
                resolveNPCThrow(entry.getKey(), action);
            }
        }
        NPCs.removeInactive();
        NPCControllers.keySet().removeIf(id -> !NPCs.containsKey(id));
        // STRATEGY-REPORT R5 END
        projectiles.advance(arena, NPCs.view(), List.copyOf(characters.values()), seconds);
    }

    /** Apply every player's current posture before any ordinary attack or Examinator shot is eligible. */
    public void applyPostures(Map<UUID, MovementInput> inputByPlayer) {
        for (GameCharacter character : characters) {
            character.setProne(inputByPlayer.getOrDefault(character.playerId(), MovementInput.NONE).prone());
        }
    }

    public boolean startExaminator(GameCharacter source) {
        Objects.requireNonNull(source, "source");
        if (characters.get(source.playerId()) != source) {
            throw new IllegalArgumentException("Source does not belong to this session");
        }
        return examinators.get(source.playerId()).activate();
    }

    public boolean startExaminator(UUID playerId) {
        GameCharacter source = characters.get(Objects.requireNonNull(playerId, "playerId"));
        return source != null && startExaminator(source);
    }

    public List<ExaminatorState> examinators() {
        return examinators.values().stream().map(Examinator::state).toList();
    }

    private void advancePlatforms(Map<UUID, MovementInput> inputByPlayer, double seconds) {
        List<PlatformPassenger> candidates = new ArrayList<>();
        for (Map.Entry<UUID, GameCharacter> entry : characters.entrySet()) {
            if (entry.getValue().isProne()
                    || !inputByPlayer.getOrDefault(entry.getKey(), MovementInput.NONE).jumpRequested()) {
                candidates.add(entry.getValue());
            }
        }
        candidates.addAll(NPCs.values());
        Map<Platform, List<PlatformPassenger>> assignments = new LinkedHashMap<>();
        // Assign against the old geometry before any platform can move a passenger into another support.
        for (Platform platform : arena.platforms()) {
            List<PlatformPassenger> standing = candidates.stream().filter(platform::supports).toList();
            candidates.removeAll(standing);
            assignments.put(platform, standing);
        }
        assignments.forEach((platform, standing) -> platform.update(seconds, standing));
    }

    /** Adds a matched entity/controller pair on the owner thread; boundaries are left-edge coordinates. */
    public void spawnNPC(Integer npcId, Position spawn, double leftBoundary, double rightBoundary) {
        NPCGeometry.id(Objects.requireNonNull(npcId, "npcId"));
        Objects.requireNonNull(spawn, "spawn");
        if (NPCs.containsKey(npcId) || rightBoundary > arena.width() - GameConstants.PLAYER_WIDTH
                || spawn.x() > arena.width() - GameConstants.PLAYER_WIDTH
                || spawn.y() > arena.height() - GameConstants.PLAYER_HEIGHT) {
            throw new IllegalArgumentException("Duplicate ID or geometry outside arena");
        }
        PatrolStrategy patrol = new PatrolStrategy(leftBoundary, rightBoundary);
        NPC npc = new NPC(npcId, spawn, GameConstants.PLAYER_WIDTH, GameConstants.PLAYER_HEIGHT,
                GameConstants.NPC_SPEED, GameConstants.NPC_ATTACK_RANGE, GameConstants.NPC_ATTACK_DAMAGE,
                GameConstants.NPC_ATTACK_COOLDOWN_SECONDS, patrol);
        NPCBehaviorController controller = new NPCBehaviorController(npc, patrol,
                GameConstants.NPC_DETECTION_RADIUS, GameConstants.NPC_DETECTION_SECONDS,
                GameConstants.NPC_SAFE_DISTANCE, GameConstants.NPC_MAX_CHASE_SECONDS,
                GameConstants.NPC_MAX_FLEE_SECONDS);
        NPCs.put(npcId, npc);
        NPCControllers.put(npcId, controller);
    }

    public void spawnArenaNpcs() {
        for (NPCSpawn spawn : arena.npcSpawns()) {
            spawnNPC(spawn.id(), spawn.position(), spawn.leftBoundary(), spawn.rightBoundary());
        }
    }

    public boolean hasLivingNpcs() {
        return NPCs.values().stream().anyMatch(NPC::alive);
    }

    public void removeNPC(Integer npcId) {
        NPC removed = NPCs.remove(Objects.requireNonNull(npcId, "npcId"));
        if (removed != null) {
            removed.retire();
        }
        NPCControllers.remove(npcId);
        projectiles.removeSource(npcId);
    }

    public List<NPCView> npcs() {
        return NPCs.entrySet().stream()
                .map(entry -> new NPCView(entry.getValue().state(), NPCControllers.get(entry.getKey()).activity()))
                .toList();
    }

    public List<Integer> npcControllerIds() { return List.copyOf(NPCControllers.keySet()); }

    public List<NPCTarget> npcTargets() {
        return targetCharacters.entrySet().stream().map(entry -> {
            GameCharacterState state = characterForTarget(entry.getKey()).state();
            return new NPCTarget(entry.getKey(), state.x(), state.y(),
                    GameConstants.PLAYER_WIDTH, GameConstants.PLAYER_HEIGHT);
        }).toList();
    }

    private GameCharacter characterForTarget(Integer targetId) {
        UUID characterId = targetCharacters.get(targetId);
        return characters.values().stream().filter(character -> character.id().equals(characterId))
                .findFirst().orElse(null);
    }

    /** Returns true only if damage changed player state. False also covers rejection or shield block. */
    public boolean resolveNPCAction(Integer npcId, NPCAction action) {
        Objects.requireNonNull(action, "action");
        // STRATEGY-REPORT R5 BEGIN: Revalidate current geometry and cooldown before any state mutation.
        NPC npc = NPCs.get(npcId);
        if (npc == null || !action.hasAttackRequest() || !npc.state().alive() || !npc.state().attackReady()
                || npc.state().stunned()
                || NPCControllers.get(npcId).activity() != NPCActivity.ATTACK
                || !action.attackTargetId().equals(npc.state().targetId())) {
            return false;
        }
        GameCharacter target = characterForTarget(action.attackTargetId());
        if (target == null) {
            return false;
        }
        GameCharacterState state = target.state();
        NPCTarget current = new NPCTarget(action.attackTargetId(), state.x(), state.y(),
                GameConstants.PLAYER_WIDTH, GameConstants.PLAYER_HEIGHT);
        if (NPCGeometry.distance(npc.state(), current) > npc.state().attackRange()) {
            return false;
        }
        npc.recordAttackAttempt();
        return target.takeDamage(npc.attackDamage());
        // STRATEGY-REPORT R5 END
    }

    /** Revalidates chase intent on the owner thread. A full arena still consumes the throw interval. */
    public boolean resolveNPCThrow(Integer npcId, NPCAction action) {
        Objects.requireNonNull(action, "action");
        NPC npc = NPCs.get(npcId);
        if (npc == null || !action.hasThrowRequest() || !npc.state().alive() || npc.state().stunned()
                || !npc.state().throwReady() || NPCControllers.get(npcId).activity() != NPCActivity.CHASE
                || !action.throwTargetId().equals(npc.state().targetId())) {
            return false;
        }
        GameCharacter target = characterForTarget(action.throwTargetId());
        if (target == null) {
            return false;
        }
        GameCharacterState body = target.state();
        ProjectileType type = npc.recordThrowAttempt();
        boolean spawned = projectiles.spawn(npc.state(), new NPCTarget(action.throwTargetId(), body.x(), body.y(),
                GameConstants.PLAYER_WIDTH, GameConstants.PLAYER_HEIGHT), type);
        if (spawned) {
            npc.recordProjectileSpawned();
        }
        return spawned;
    }

    public List<ProjectileState> projectiles() { return projectiles.states(); }

    public void spawnItemIfDue(double seconds, Random random) {
        if (!Double.isFinite(seconds) || seconds <= 0) {
            throw new IllegalArgumentException("Tick duration must be finite and positive");
        }
        Objects.requireNonNull(random, "random");

        sinceLastItemSpawn += seconds;
        if (activeItems.size() >= GameConstants.ITEM_MAX_ACTIVE
                || sinceLastItemSpawn < GameConstants.ITEM_SPAWN_INTERVAL_SECONDS) {
            return;
        }
        sinceLastItemSpawn = 0;

        ItemType[] types = ItemType.values();
        ItemType type = types[random.nextInt(types.length)];
        double spawnX = Math.max(GameConstants.ITEM_RADIUS, Math.min(arena.width() - GameConstants.ITEM_RADIUS,
                random.nextDouble() * (arena.width() - GameConstants.PLAYER_WIDTH)));
        double spawnY = arena.groundY() - GameConstants.PLAYER_HEIGHT;
        Position position = new Position(spawnX, spawnY);

        Item item = itemFactory.create(type, position);
        activeItems.put(item.id(), item);
        publish(new ItemSpawnedEvent(item.id(), item.type()));
    }
    
    private void resolveItemCollisions() {
        for (GameCharacter character : characters.values()) {
            activeItems.values().removeIf(item -> {
                if (item.collected()) {
                    return false;
                }
                boolean overlaps = character.overlaps(item.position(), GameConstants.ITEM_RADIUS);
                if (overlaps) {
                    item.apply(character);
                    item.markCollected();
                    GameCharacterState state = character.state();
                    publish(new ItemCollectedEvent(state.playerId(), state.nickname(), item.type()));
                    return true;
                }
                return false;
            });
        }
    }
    
    /** Starts an attack for the player if it exists and the cooldown for that attack type has elapsed. */
    public void startAttack(UUID playerId, AttackType type) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(type, "type");
        GameCharacter source = characters.get(playerId);
        if (source == null || !source.tryUseCooldown(type)) {
            return;
        }
        int direction = source.facing();
        List<AttackEffect> effects = source.characterType().loadout().effectsFor(type);
        Attack attack = switch (type) {
            case RANGED -> new ProjectileAttack(UUID.randomUUID(), playerId, direction,
                    effects,
                    new Position(direction > 0 ? source.x() + GameConstants.PLAYER_WIDTH : source.x(),
                            source.y() + GameConstants.PLAYER_HEIGHT / 2.0));
            case MELEE -> new MeleeAttack(UUID.randomUUID(), playerId, direction,
                    effects);
        };
        activeAttacks.put(attack.id(), attack);
        source.recordAttackStart(attack, type);
    }

    public List<AttackState> activeAttacks() {
        return activeAttacks.values().stream().map(Attack::state).toList();
    }

    public List<Item> activeItems() {
        return List.copyOf(activeItems.values());
    }

    public UUID id() { return id; }
    public Arena arena() { return arena; }

    public List<Player> players() {
        return characters.values().stream()
                .map(character -> new Player(character.state().playerId(), character.state().nickname()))
                .toList();
    }

    public List<GameCharacterState> characters() {
        return characters.values().stream().map(GameCharacter::state).toList();
    }
}
