package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Image;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/** Logging proxy (added functionality): counts and times every lookup per key and reports first accesses. */
public final class LoggingImageAssetsProxy implements ImageAssets {
    private static final System.Logger LOG = System.getLogger(LoggingImageAssetsProxy.class.getName());
    private static final int MAX_TRACKED_KEYS = 512;
    private static final String OVERFLOW = "(other keys)";

    private static final class KeyStats {
        final LongAdder requests = new LongAdder();
        final LongAdder misses = new LongAdder();
        final LongAdder totalNanos = new LongAdder();
        final AtomicLong maxNanos = new AtomicLong();
        volatile long firstNanos = -1;
    }

    private final ImageAssets delegate;
    private final Map<String, KeyStats> stats = new ConcurrentHashMap<>();

    public LoggingImageAssetsProxy(ImageAssets delegate) {
        this.delegate = delegate;
    }

    @Override
    public Image getImage(String key) {
        long start = System.nanoTime();
        Image image = delegate.getImage(key);
        long elapsed = System.nanoTime() - start;
        KeyStats entry = stats.computeIfAbsent(trackedName(key), name -> new KeyStats());
        boolean first = entry.requests.sum() == 0;
        entry.requests.increment();
        entry.totalNanos.add(elapsed);
        entry.maxNanos.accumulateAndGet(elapsed, Math::max);
        if (image == null) {
            entry.misses.increment();
        }
        if (first) {
            entry.firstNanos = elapsed;
            LOG.log(System.Logger.Level.INFO, "First request for {0}: {1} us{2}", trackedName(key),
                    elapsed / 1_000, image == null ? " (no image)" : "");
        }
        return image;
    }

    private String trackedName(String key) {
        String name = String.valueOf(key);
        return stats.containsKey(name) || stats.size() < MAX_TRACKED_KEYS ? name : OVERFLOW;
    }

    public long totalRequests() {
        return stats.values().stream().mapToLong(entry -> entry.requests.sum()).sum();
    }

    /** One line per key: requests, misses, first/average/max delegate time in microseconds. */
    public String report() {
        StringBuilder text = new StringBuilder("=== Image asset requests ===\n");
        text.append(String.format("  %-28s %9s %7s %10s %10s %10s%n", "key", "requests", "misses", "first us", "avg us",
                "max us"));
        for (Map.Entry<String, KeyStats> entry : new TreeMap<>(stats).entrySet()) {
            KeyStats value = entry.getValue();
            long requests = Math.max(1, value.requests.sum());
            text.append(String.format("  %-28s %9d %7d %10.1f %10.2f %10.1f%n", entry.getKey(), value.requests.sum(),
                    value.misses.sum(), value.firstNanos / 1e3, value.totalNanos.sum() / (double) requests / 1e3,
                    value.maxNanos.get() / 1e3));
        }
        return text.toString();
    }
}
