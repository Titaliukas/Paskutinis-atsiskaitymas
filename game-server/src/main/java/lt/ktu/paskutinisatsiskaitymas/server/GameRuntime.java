package lt.ktu.paskutinisatsiskaitymas.server;

import java.util.Objects;
import java.util.UUID;
import lt.ktu.paskutinisatsiskaitymas.domain.Arena;
import lt.ktu.paskutinisatsiskaitymas.domain.ArenaType;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import lt.ktu.paskutinisatsiskaitymas.application.AuthoritativeGameLoop;
import lt.ktu.paskutinisatsiskaitymas.application.BoundedCommandQueue;
import lt.ktu.paskutinisatsiskaitymas.application.GameCommand;
import lt.ktu.paskutinisatsiskaitymas.application.MatchController;
import lt.ktu.paskutinisatsiskaitymas.application.TrainingConsoleCommand;
import lt.ktu.paskutinisatsiskaitymas.domain.GameConstants;
import lt.ktu.paskutinisatsiskaitymas.domain.GameSession;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import lt.ktu.paskutinisatsiskaitymas.application.EventLogObserver;
import lt.ktu.paskutinisatsiskaitymas.application.StatsObserver;
import lt.ktu.paskutinisatsiskaitymas.protocol.GameEventMessage;

/** Owns the one simulation thread, command queue, match, and snapshot cadence. */
final class GameRuntime implements AutoCloseable {
    static final int COMMAND_QUEUE_CAPACITY = 512;
    static final int SNAPSHOT_RATE = 30;
    private static final System.Logger LOG = System.getLogger(GameRuntime.class.getName());
    private final BoundedCommandQueue<GameCommand> commands =
            new BoundedCommandQueue<>(COMMAND_QUEUE_CAPACITY);
    private MatchController match;
    private AuthoritativeGameLoop loop;
    private final Arena arena;
    private final Consumer<GameEventMessage> eventBroadcaster;
    private final Consumer<WorldSnapshot> broadcaster;
    private final AtomicBoolean started = new AtomicBoolean();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "authoritative-game-loop");
        thread.setDaemon(false);
        return thread;
    });
    private final StatsObserver stats = new StatsObserver();


    GameRuntime(Consumer<WorldSnapshot> broadcaster, Consumer<GameEventMessage> eventBroadcaster, Arena arena) {
        this.broadcaster = Objects.requireNonNull(broadcaster, "broadcaster");
        this.eventBroadcaster = Objects.requireNonNull(eventBroadcaster, "eventBroadcaster");
        this.arena = Objects.requireNonNull(arena, "arena");
    }

    private void initializeWorld() {
        UUID sessionId = UUID.randomUUID();
        var session = arena.type() == ArenaType.COMBAT ? GameSession.awaitingNpcWave(sessionId, arena)
                : new GameSession(sessionId, arena);
        match = new MatchController(session);
        loop = new AuthoritativeGameLoop(commands, match);
        match.session().subscribe(new EventLogObserver());
        match.session().subscribe(stats);
        match.session().subscribe(new ClientNotificationObserver(eventBroadcaster));
    }

    StatsObserver stats() {
        return stats;
    }

    BoundedCommandQueue<GameCommand> commands() {
        return commands;
    }

    boolean offerConsole(TrainingConsoleCommand command) {
        // Keep space for lifecycle work even when many console requests are queued together.
        // Only input is replaceable if the queue later fills.
        return commands.size() < COMMAND_QUEUE_CAPACITY - 2 * GameConstants.MAX_PLAYERS && commands.offer(command);
    }

    void start() {
        if (!started.compareAndSet(false, true)) {
            return;
        }
        long periodNanos = TimeUnit.SECONDS.toNanos(1) / GameConstants.TICK_RATE;
        scheduler.scheduleAtFixedRate(this::safeTick, 0, periodNanos, TimeUnit.NANOSECONDS);
    }

    private void safeTick() {
        try {
            if (loop == null) {
                initializeWorld();
            }
            loop.tick();
            int ticksPerSnapshot = GameConstants.TICK_RATE / SNAPSHOT_RATE;
            if (loop.tickNumber() % ticksPerSnapshot == 0) {
                broadcaster.accept(SnapshotMapper.map(loop.tickNumber(), match));
            }
        } catch (RuntimeException exception) {
            LOG.log(System.Logger.Level.ERROR, "Authoritative game tick failed", exception);
        }
    }

    boolean isTerminated() {
        return scheduler.isTerminated();
    }

    @Override
    public void close() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(3, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
                scheduler.awaitTermination(3, TimeUnit.SECONDS);
            }
        } catch (InterruptedException exception) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
