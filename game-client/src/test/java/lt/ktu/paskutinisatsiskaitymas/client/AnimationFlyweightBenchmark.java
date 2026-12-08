package lt.ktu.paskutinisatsiskaitymas.client;

import com.sun.management.ThreadMXBean;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import lt.ktu.paskutinisatsiskaitymas.protocol.JsonMessageCodec;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;

/** Offscreen A/B benchmark. Each invocation measures one scenario and mode in its own JVM. */
public final class AnimationFlyweightBenchmark {
    static final int WIDTH = 960;
    static final int HEIGHT = 540;
    static final long STEP_NANOS = TimeUnit.SECONDS.toNanos(1) / 60;
    private static final ImageAssets ASSETS = AssetManager.getInstance()::getImage;
    private static final long PARTICLE_SEED = 42;

    private AnimationFlyweightBenchmark() { }

    public static void main(String[] args) throws Exception {
        if (args[0].equals("show-stress")) {
            SwingUtilities.invokeAndWait(() -> showStress(Integer.parseInt(args[1])));
            return;
        }
        var codec = new JsonMessageCodec();
        var replay = new ArrayList<WorldSnapshot>();
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            replay.add((WorldSnapshot) codec.decode(line));
        }
        if (args[0].equals("verify")) {
            SwingUtilities.invokeAndWait(() -> {
                verify("ordinary", replay);
                verify("stress", replay);
            });
            return;
        }
        var result = new ParticleStatsReport[1];
        SwingUtilities.invokeAndWait(() -> result[0] = measure(args, replay));
        ParticleStatsSink.appendCsv(Path.of(args[4]), result[0]);
    }

    private static ParticleStatsReport measure(String[] args, List<WorldSnapshot> replay) {
        String scenario = args[0];
        boolean shared = switch (args[2]) {
            case "with" -> true;
            case "without" -> false;
            default -> throw new IllegalArgumentException(args[2]);
        };
        int cycle = cycle(scenario, replay);
        int warmupFrames = 3 * cycle;
        int measuredFrames = 5 * cycle;
        // Rehearse the same mode without warming the production singleton's clip cache.
        warmup(scenario, replay, shared, warmupFrames);
        var scope = new Scope(shared, true, entityCount(scenario));
        var samples = new Samples(measuredFrames);
        var collectors = ManagementFactory.getGarbageCollectorMXBeans();
        var threads = ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean
                && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled() ? bean : null;
        try (Surface surface = new Surface(); Workload work = workload(scenario, replay, scope, measuredFrames)) {
            long baselineHeap = ParticleStats.usedHeapAfterGc();
            long beforePrepare = allocated(threads);
            long startPrepare = System.nanoTime();
            work.prepare();
            long prepareNanos = System.nanoTime() - startPrepare;
            long prepareBytes = delta(beforePrepare, allocated(threads));
            long preparedHeap = ParticleStats.usedHeapAfterGc();

            var gcBefore = GcSample.read(collectors);
            long bytesBefore = allocated(threads);
            long framesStart = System.nanoTime();
            for (int frame = 0; frame < measuredFrames; frame++) {
                long start = System.nanoTime();
                long animationNanos = work.update(frame);
                long drawStart = System.nanoTime();
                work.draw(surface.graphics);
                long finish = System.nanoTime();
                samples.record(frame, animationNanos, finish - drawStart, finish - start);
            }
            long framesNanos = System.nanoTime() - framesStart;
            long frameBytes = delta(bytesBefore, allocated(threads));
            var gcAfter = GcSample.read(collectors);
            Counts counts = scope.counts();
            Reference.reachabilityFence(work);
            Reference.reachabilityFence(surface);

            var columns = new ArrayList<Map.Entry<String, String>>();
            add(columns, "timestamp_utc", Instant.now());
            add(columns, "revision", args[5]);
            add(columns, "source_sha256", args[6]);
            add(columns, "replay_sha256", scenario.equals("ordinary") ? args[7] : "");
            add(columns, "scenario", scenario);
            add(columns, "mode", args[2]);
            add(columns, "run", args[3]);
            add(columns, "java_runtime", System.getProperty("java.runtime.version"));
            add(columns, "max_heap_bytes", Runtime.getRuntime().maxMemory());
            add(columns, "entities", entityCount(scenario));
            add(columns, "width_px", WIDTH);
            add(columns, "height_px", HEIGHT);
            add(columns, "warmup_frames", warmupFrames);
            add(columns, "measured_frames", measuredFrames);
            add(columns, "prepare_ms", prepareNanos / 1e6);
            add(columns, "clips_created", counts.clips());
            add(columns, "frames_created", counts.frames());
            add(columns, "fallback_clips", counts.fallbacks());
            add(columns, "prepare_alloc_bytes", nullableLong(prepareBytes));
            add(columns, "measured_alloc_bytes", nullableLong(frameBytes));
            add(columns, "heap_before_bytes", baselineHeap);
            add(columns, "heap_prepared_bytes", preparedHeap);
            add(columns, "retained_heap_bytes", preparedHeap - baselineHeap);
            add(columns, "gc_count", nullableLong(delta(gcBefore.count(), gcAfter.count())));
            add(columns, "gc_pause_ms", nullableLong(delta(gcBefore.millis(), gcAfter.millis())));
            add(columns, "measured_duration_ms", framesNanos / 1e6);
            add(columns, "offscreen_frames_per_s", measuredFrames * 1e9 / framesNanos);
            add(columns, "visible_game_fps", "");
            samples.addTo(columns);
            return new ParticleStatsReport(columns);
        }
    }

    private static void warmup(String scenario, List<WorldSnapshot> replay, boolean shared, int frames) {
        var scope = new Scope(shared, false, entityCount(scenario));
        try (Surface surface = new Surface(); Workload work = workload(scenario, replay, scope, frames)) {
            work.prepare();
            for (int frame = 0; frame < frames; frame++) {
                work.update(frame);
                work.draw(surface.graphics);
            }
        }
    }

    private static void verify(String scenario, List<WorldSnapshot> replay) {
        int cycle = cycle(scenario, replay);
        var without = new Scope(false, false, entityCount(scenario));
        var with = new Scope(true, scenario.equals("ordinary"), entityCount(scenario));
        try (Surface left = new Surface(); Surface right = new Surface();
                Workload baseline = workload(scenario, replay, without, cycle);
                Workload flyweight = workload(scenario, replay, with, cycle)) {
            baseline.prepare();
            flyweight.prepare();
            var actions = EnumSet.noneOf(AnimationAction.class);
            var baselineSignature = new StringBuilder();
            var sharedSignature = new StringBuilder();
            for (int frame = 0; frame < cycle; frame++) {
                baseline.update(frame);
                flyweight.update(frame);
                baselineSignature.setLength(0);
                sharedSignature.setLength(0);
                baseline.describeFrame(baselineSignature);
                flyweight.describeFrame(sharedSignature);
                if (baselineSignature.compareTo(sharedSignature) != 0) {
                    throw new AssertionError(scenario + " disagrees on the animation at frame " + frame);
                }
                baseline.draw(left.graphics);
                flyweight.draw(right.graphics);
                if (!Arrays.equals(left.pixels(), right.pixels())) {
                    throw new AssertionError(scenario + " disagrees on the pixels at frame " + frame);
                }
                flyweight.recordActions(actions);
            }
            // The first two Training players and the first two stress entities use the same character.
            String character = scenario.equals("ordinary") ? replay.getFirst().players().getFirst().character()
                    : SelectCharacter.CHARACTERS.getFirst();
            AnimationClip a = without.factories.get(0).getClip(character, "idle");
            AnimationClip b = without.factories.get(1).getClip(character, "idle");
            AnimationClip c = with.factories.get(0).getClip(character, "idle");
            AnimationClip d = with.factories.get(1).getClip(character, "idle");
            if (a == b || c != d || a.frameAt(0) == b.frameAt(0) || c.frameAt(0) != d.frameAt(0)) {
                throw new AssertionError("Unexpected clip or frame identity");
            }
            if (scenario.equals("ordinary") && !actions.containsAll(EnumSet.of(AnimationAction.IDLE,
                    AnimationAction.WALK, AnimationAction.JUMP_UP, AnimationAction.FALL, AnimationAction.LAND,
                    AnimationAction.PRONE_ENTER, AnimationAction.PRONE_HOLD, AnimationAction.PRONE_EXIT,
                    AnimationAction.MELEE, AnimationAction.RANGED))) {
                throw new AssertionError("Ordinary replay did not cover the expected actions. Observed " + actions);
            }
            Counts before = without.counts();
            Counts after = with.counts();
            if (before.fallbacks() != 0 || after.fallbacks() != 0) {
                throw new AssertionError("Benchmark artwork is incomplete: " + before + ", " + after);
            }
            System.out.printf("%s verified %d identical frames and expected clip/frame identity. %s vs %s. Actions %s.%n",
                    scenario, cycle, before, after, actions);
        }
    }

    private static int entityCount(String scenario) {
        return scenario.equals("ordinary") ? 4 : AnimationStressScene.ENTITIES;
    }

    private static int cycle(String scenario, List<WorldSnapshot> replay) {
        return switch (scenario) {
            case "ordinary" -> replay.size() * 2;
            case "stress" -> AnimationStressScene.CYCLE_FRAMES;
            default -> throw new IllegalArgumentException(scenario);
        };
    }

    private static Workload workload(String scenario, List<WorldSnapshot> replay, Scope scope, int measuredFrames) {
        return scenario.equals("ordinary") ? new Ordinary(replay, scope, measuredFrames) : new Stress(scope);
    }

    private interface Workload extends AutoCloseable {
        void prepare();
        long update(int frame);
        void draw(Graphics2D g);
        void describeFrame(StringBuilder state);
        default void recordActions(EnumSet<AnimationAction> actions) { }
        @Override default void close() { }
    }

    private static final class Ordinary implements Workload {
        private final GamePanel panel;
        private final WorldSnapshot[] snapshots;
        private final List<UUID> identities;
        private final int cycle;
        private long nowNanos;
        private long animationNanos;

        Ordinary(List<WorldSnapshot> replay, Scope scope, int measuredFrames) {
            cycle = replay.size() * 2;
            identities = replay.getFirst().players().stream().map(p -> p.playerId()).toList();
            snapshots = new WorldSnapshot[(measuredFrames + cycle + 1) / 2];
            for (int i = 0; i < snapshots.length; i++) {
                WorldSnapshot snap = replay.get(i % replay.size());
                snapshots[i] = new WorldSnapshot(i * 2L, snap.arena(), snap.players(), snap.items(), snap.npcs(),
                        snap.attacks(), snap.projectiles(), snap.examinators(), snap.match());
            }
            panel = new GamePanel(ParticleStatsSink.NONE, id -> scope.get(), () -> nowNanos,
                    new Random(PARTICLE_SEED), time -> animationNanos = time);
            panel.setSize(WIDTH, HEIGHT);
            panel.setLocalPlayerId(identities.getFirst());
        }

        @Override
        public void prepare() {
            for (int frame = 0; frame < cycle; frame++) {
                present(frame);
            }
        }

        @Override
        public long update(int frame) {
            return present(cycle + frame);
        }

        private long present(int frame) {
            nowNanos = (frame + 1L) * STEP_NANOS;
            if (frame % 2 == 0) {
                if (!panel.setSnapshot(snapshots[frame / 2])) {
                    throw new AssertionError("Rejected replay frame " + frame);
                }
            } else {
                panel.advancePresentation();
            }
            return animationNanos;
        }

        @Override
        public void draw(Graphics2D g) {
            panel.paint(g);
        }

        @Override
        public void describeFrame(StringBuilder state) {
            for (UUID id : identities) {
                PlayerAnimation animation = panel.animationFor(id);
                state.append(animation.action()).append(':').append(animation.playback().frameIndex())
                        .append(':').append(animation.facesRight()).append(',');
            }
        }

        @Override
        public void recordActions(EnumSet<AnimationAction> actions) {
            identities.forEach(id -> actions.add(panel.animationFor(id).action()));
        }

        @Override
        public void close() {
            panel.clearGame();
        }
    }

    private static final class Stress implements Workload {
        private final AnimationStressScene scene;

        Stress(Scope scope) {
            scene = new AnimationStressScene(scope);
        }

        @Override
        public void prepare() {
            scene.prepare();
        }

        @Override
        public long update(int frame) {
            long start = System.nanoTime();
            scene.update(frame);
            return System.nanoTime() - start;
        }

        @Override
        public void draw(Graphics2D g) {
            scene.draw(g);
        }

        @Override
        public void describeFrame(StringBuilder state) {
            scene.describeFrame(state);
        }
    }

    private static void showStress(int seconds) {
        var scene = new AnimationStressScene(AnimationClipFactory::shared);
        scene.prepare();
        scene.update(0);
        var panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                scene.draw((Graphics2D) graphics);
            }
        };
        panel.setPreferredSize(new Dimension(WIDTH, HEIGHT));
        JFrame window = new JFrame("Animation stress | With Flyweight | 2,048 entities");
        window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        window.setResizable(false);
        window.add(panel);
        window.pack();
        window.setLocationRelativeTo(null);
        window.setVisible(true);
        var frame = new int[] {1};
        var timer = new Timer(16, event -> {
            if (!window.isDisplayable()) {
                ((Timer) event.getSource()).stop();
                return;
            }
            scene.update(frame[0]++);
            panel.repaint();
        });
        timer.start();
        Timer end = new Timer(seconds * 1000, event -> {
            timer.stop();
            window.dispose();
        });
        end.setRepeats(false);
        end.start();
        System.out.println("Stress window ready");
    }

    private static final class Scope implements Supplier<AnimationClipFactory> {
        private final List<AnimationClipFactory> factories;
        private final AnimationClipFactory shared;

        Scope(boolean flyweight, boolean production, int entities) {
            factories = new ArrayList<>(entities);
            shared = !flyweight ? null : production ? AnimationClipFactory.shared() : new AnimationClipFactory(ASSETS);
        }

        @Override
        public AnimationClipFactory get() {
            AnimationClipFactory factory = shared == null ? new AnimationClipFactory(ASSETS) : shared;
            factories.add(factory);
            return factory;
        }

        Counts counts() {
            var unique = Collections.newSetFromMap(new IdentityHashMap<AnimationClip, Boolean>());
            for (AnimationClipFactory factory : factories) {
                unique.addAll(factory.cachedClips());
            }
            int frames = 0;
            int fallbacks = 0;
            for (AnimationClip clip : unique) {
                frames += clip.frameCount();
                if (clip.idleFallback()) {
                    fallbacks++;
                }
            }
            return new Counts(unique.size(), frames, fallbacks);
        }
    }

    private record Counts(int clips, int frames, int fallbacks) { }

    private static final class Surface implements AutoCloseable {
        private final BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        private final Graphics2D graphics = image.createGraphics();

        int[] pixels() {
            return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        }

        @Override
        public void close() {
            graphics.dispose();
        }
    }

    private record GcSample(long count, long millis) {
        static GcSample read(List<java.lang.management.GarbageCollectorMXBean> collectors) {
            long count = 0;
            long millis = 0;
            for (var collector : collectors) {
                long collections = collector.getCollectionCount();
                long time = collector.getCollectionTime();
                count = count < 0 || collections < 0 ? -1 : count + collections;
                millis = millis < 0 || time < 0 ? -1 : millis + time;
            }
            return new GcSample(count, millis);
        }
    }

    private static final class Samples {
        private final long[] update;
        private final long[] draw;
        private final long[] frame;

        Samples(int frames) {
            update = new long[frames];
            draw = new long[frames];
            frame = new long[frames];
        }

        void record(int index, long updateNanos, long drawNanos, long frameNanos) {
            update[index] = updateNanos;
            draw[index] = drawNanos;
            frame[index] = frameNanos;
        }

        void addTo(List<Map.Entry<String, String>> columns) {
            percentiles(columns, "update", update);
            percentiles(columns, "draw", draw);
            percentiles(columns, "frame", frame);
        }

        private static void percentiles(List<Map.Entry<String, String>> columns, String name, long[] times) {
            Arrays.sort(times);
            add(columns, name + "_p50_ms", times[(int) Math.ceil(times.length * 0.50) - 1] / 1e6);
            add(columns, name + "_p95_ms", times[(int) Math.ceil(times.length * 0.95) - 1] / 1e6);
        }
    }

    private static long allocated(ThreadMXBean threads) {
        return threads == null ? -1 : threads.getCurrentThreadAllocatedBytes();
    }

    private static long delta(long start, long end) {
        return start < 0 || end < 0 ? -1 : end - start;
    }

    private static Object nullableLong(long value) {
        return value < 0 ? "" : value;
    }

    private static void add(List<Map.Entry<String, String>> out, String key, Object value) {
        String formatted = value instanceof Double number ? String.format(Locale.ROOT, "%.6f", number) : value.toString();
        out.add(Map.entry(key, formatted));
    }
}
