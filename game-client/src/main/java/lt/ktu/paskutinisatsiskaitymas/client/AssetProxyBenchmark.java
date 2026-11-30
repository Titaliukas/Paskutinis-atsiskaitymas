package lt.ktu.paskutinisatsiskaitymas.client;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Headless Proxy benchmark: one mode per JVM so class loading and heap are not shared between runs. It replays a
 * client's life (construct, lobby, arena, Examinator) and then hammers already loaded keys, recording time, heap and
 * decoded-image counts per phase, and appends one row to {@code asset-proxy-stats.csv}.
 * Usage: {@code AssetProxyBenchmark [--mode=eager|virtual|protection|logging,...] [--arena=combat|training] [--calls=n]}
 */
public final class AssetProxyBenchmark {
    private static final String USAGE = "Usage: AssetProxyBenchmark [--mode=eager] [--arena=combat|training] [--calls=1000000]";
    private static final List<String> CHARACTERS = List.of("PATASIJUS", "VACIJUS", "JURGELINIS", "GOGIS");
    private static final List<String> NPC_POSES = List.of("NPC_PATROL", "NPC_CHASE", "NPC_ATTACK", "NPC_FLEE");
    private static final List<String> HOSTILE_KEYS = List.of("../../etc/passwd", "patasijus_portrait", "UNKNOWN_KEY",
            "", "A".repeat(100), "EXAMINATOR_IDLE/../../x");

    private static final int HOSTILE_ROUNDS = 50_000;

    private AssetProxyBenchmark() { }

    public static void main(String[] args) throws IOException {
        String mode = ImageAssetsFactory.DEFAULT_MODE;
        String arena = "combat";
        long calls = 1_000_000;
        for (String arg : args) {
            int split = arg.indexOf('=');
            if (!arg.startsWith("--") || split < 0) {
                throw new IllegalArgumentException(USAGE);
            }
            String value = arg.substring(split + 1);
            switch (arg.substring(2, split)) {
                case "mode" -> mode = value;
                case "arena" -> arena = value;
                case "calls" -> calls = Long.parseLong(value);
                default -> throw new IllegalArgumentException(USAGE);
            }
        }
        if (!arena.equals("combat") && !arena.equals("training") || calls < 1) {
            throw new IllegalArgumentException(USAGE);
        }
        List<Map.Entry<String, String>> report = run(mode, arena, calls);
        ParticleStatsReport row = new ParticleStatsReport(report);
        System.out.println(row.toConsoleTable().replace("Particle statistics", "Asset proxy statistics"));
        Path csv = Path.of(System.getProperty("assets.stats.csv", "asset-proxy-stats.csv"));
        ParticleStatsSink.appendCsv(csv, row);
        System.out.println("Appended asset proxy statistics to " + csv.toAbsolutePath());
    }

    static List<Map.Entry<String, String>> run(String mode, String arena, long calls) {
        ClasspathImageAssets real = new ClasspathImageAssets();
        long heapBase = usedHeap();

        long start = System.nanoTime();
        ImageAssets assets = ImageAssetsFactory.create(mode, real);
        double constructMs = millisSince(start);
        long heapConstruct = usedHeap();
        long decodedConstruct = real.decodedCount();

        List<Object> retained = new ArrayList<>();
        List<String> lobby = new ArrayList<>(List.of("PATASIJUS"));
        CHARACTERS.forEach(name -> lobby.add(name + "_PORTRAIT"));
        start = System.nanoTime();
        touch(assets, lobby, retained);
        double lobbyMs = millisSince(start);
        long heapLobby = usedHeap();
        long decodedLobby = real.decodedCount();

        List<String> arenaKeys = new ArrayList<>(List.of("ARENA_" + arena.toUpperCase(Locale.ROOT), "SPEED_BOOST",
                "JUMP_BOOST", "SHIELD"));
        for (String name : CHARACTERS) {
            arenaKeys.addAll(List.of(name, name + "_PROJECTILE", name + "_MELEE"));
        }
        if (arena.equals("combat")) {
            arenaKeys.addAll(NPC_POSES);
        }
        start = System.nanoTime();
        touch(assets, arenaKeys, retained);
        double arenaMs = millisSince(start);
        long heapArena = usedHeap();
        long decodedArena = real.decodedCount();

        List<String> examinator = List.of(ExaminatorArt.KEYS);
        start = System.nanoTime();
        touch(assets, examinator, retained);
        double examinatorMs = millisSince(start);
        long heapExaminator = usedHeap();
        long decodedExaminator = real.decodedCount();

        for (int round = 0; round < HOSTILE_ROUNDS; round++) {
            HOSTILE_KEYS.forEach(assets::getImage);
        }
        start = System.nanoTime();
        int hostileNulls = 0;
        for (int round = 0; round < HOSTILE_ROUNDS; round++) {
            for (String key : HOSTILE_KEYS) {
                hostileNulls += assets.getImage(key) == null ? 1 : 0;
            }
        }
        double hostileNs = (System.nanoTime() - start) / ((double) HOSTILE_ROUNDS * HOSTILE_KEYS.size());

        List<String> hot = new ArrayList<>(lobby);
        hot.addAll(arenaKeys);
        hot.addAll(examinator);
        for (int i = 0; i < 100_000; i++) {
            assets.getImage(hot.get(i % hot.size()));
        }
        start = System.nanoTime();
        long checksum = 0;
        for (long i = 0; i < calls; i++) {
            checksum += assets.getImage(hot.get((int) (i % hot.size()))) == null ? 0 : 1;
        }
        double hotNs = (System.nanoTime() - start) / (double) calls;

        Runtime runtime = Runtime.getRuntime();
        List<Map.Entry<String, String>> columns = new ArrayList<>();
        add(columns, "timestamp", Instant.now().toString());
        add(columns, "implementation", mode);
        add(columns, "scenario", arena);
        add(columns, "jvm", System.getProperty("java.version"));
        add(columns, "cores", String.valueOf(runtime.availableProcessors()));
        add(columns, "max_heap_mb", String.valueOf(runtime.maxMemory() >> 20));
        add(columns, "catalog_keys", String.valueOf(ClasspathImageAssets.keys().size()));
        add(columns, "construct_ms", fixed(constructMs));
        add(columns, "lobby_ms", fixed(lobbyMs));
        add(columns, "arena_ms", fixed(arenaMs));
        add(columns, "examinator_ms", fixed(examinatorMs));
        add(columns, "decoded_after_construct", String.valueOf(decodedConstruct));
        add(columns, "decoded_after_lobby", String.valueOf(decodedLobby));
        add(columns, "decoded_after_arena", String.valueOf(decodedArena));
        add(columns, "decoded_after_examinator", String.valueOf(decodedExaminator));
        add(columns, "heap_after_construct_mb", mb(heapConstruct - heapBase));
        add(columns, "heap_after_lobby_mb", mb(heapLobby - heapBase));
        add(columns, "heap_after_arena_mb", mb(heapArena - heapBase));
        add(columns, "heap_after_examinator_mb", mb(heapExaminator - heapBase));
        add(columns, "hot_calls", String.valueOf(calls));
        add(columns, "hot_ns_per_call", fixed(hotNs));
        add(columns, "hostile_ns_per_call", fixed(hostileNs));
        add(columns, "hostile_rejected_pct", fixed(100.0 * hostileNulls / ((double) HOSTILE_ROUNDS * HOSTILE_KEYS.size())));
        add(columns, "checksum", String.valueOf(checksum + retained.size()));
        return columns;
    }

    private static void touch(ImageAssets assets, List<String> keys, List<Object> retained) {
        for (String key : keys) {
            retained.add(assets.getImage(key));
        }
    }

    private static void add(List<Map.Entry<String, String>> columns, String name, String value) {
        columns.add(Map.entry(name, value));
    }

    private static double millisSince(long start) {
        return (System.nanoTime() - start) / 1e6;
    }

    private static String fixed(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static String mb(long bytes) {
        return fixed(bytes / 1_048_576.0);
    }

    private static long usedHeap() {
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }
}
