# Proxy and image assets

The client reads every sprite, arena background and portrait through `AssetManager`. Behind it sits the **Proxy**
pattern: callers see only the `ImageAssets` interface, and the implementation behind it can be replaced at client
startup without touching any caller (`GamePanel`, `LobbyPanel`, `PlayerCardElement`, `ExaminatorArt`, attack
renderers). Class diagram: [asset-proxy-classes.html](uml/asset-proxy-classes.html) (Mermaid, opens in a browser).

## Pattern participants

| GoF role | Class | Purpose |
| --- | --- | --- |
| Subject | `ImageAssets` | `Image getImage(String key)`; null means unknown, so rendering uses its fallback. |
| RealSubject | `ClasspathImageAssets` | Owns the key to PNG catalog (including Examinator sprites that exist) and portrait crops; decodes on every request. |
| Baseline | `EagerImageAssets` | The previous behavior: decode the whole catalog at construction. Default mode, no proxy. |
| Virtual proxy (delayed creation) | `VirtualImageAssetsProxy` | Decodes an image on its first request, then returns the same instance. Portrait crops share their source decode. |
| Protection proxy (security) | `ProtectionImageAssetsProxy` | Asset keys are partly built from server text (`member.character() + "_PORTRAIT"`, item types, NPC styles). Only well-formed catalog keys (`[A-Z0-9_]{1,40}`) reach the delegate; everything else returns null, is counted and logged once per key. |
| Logging proxy (added functionality) | `LoggingImageAssetsProxy` | Counts requests and misses per key and measures delegate time; logs the first request of each key and prints a table when the client exits. |
| Client | `AssetManager` | Keeps its singleton API; asks `ImageAssetsFactory` for the chain. |

`ImageAssetsFactory` builds the chain: base `eager` (default) or `virtual`, then `protection`, with `logging` outermost
so it also times rejected requests. Invalid, duplicate or conflicting modes (`eager,virtual`) fail client startup.

## Switching the implementation

Pass `-Dgame.assets.proxy=<modes>` to the **client** JVM:

```sh
java -jar game-client/target/game-client.jar ws://localhost:8080/game Alice                       # eager, no proxy
java -Dgame.assets.proxy=virtual -jar game-client/target/game-client.jar ...                       # delayed creation
java -Dgame.assets.proxy=eager,protection -jar game-client/target/game-client.jar ...              # security
java -Dgame.assets.proxy=eager,logging -jar game-client/target/game-client.jar ...                 # added functionality
java -Dgame.assets.proxy=virtual,protection,logging -jar game-client/target/game-client.jar ...    # all three
```

With `logging`, each first request is logged and the per-key table is printed to stderr at exit. With `protection`,
`WARNING Rejected asset key: ...` appears when a key is refused.

## Measurements

```sh
./mvnw -B -ntp clean verify
./scripts/benchmark-asset-proxy.sh            # optional argument: hot-path calls, default 1000000
```

The script starts a fresh headless JVM (`-Xmx1g`) per mode and arena and appends one row each to
`asset-proxy-stats.csv` (override with `-Dassets.stats.csv=<file>`). A single run:

```sh
java -Djava.awt.headless=true -cp game-client/target/game-client.jar \
  lt.ktu.paskutinisatsiskaitymas.client.AssetProxyBenchmark --mode=virtual --arena=training --calls=2000000
```

Each run replays a client's life, forcing GCs between phases: construct, lobby (window icon and four portraits),
arena (background, items, characters, attacks, and NPC poses in Combat only), Examinator (17 sprites), then a hot
path of `--calls` lookups of loaded keys and a series of hostile keys (`../../etc/passwd`, lowercase, 100 characters, ...).
Heap columns are used heap minus the start of the run; `decoded_*` counts PNG files decoded.

Results (JDK 25.0.4.1, 12 cores, `-Xmx1g`, 2,000,000 hot calls, one run per row, so treat small differences as noise):

| Mode | Arena | Construct ms | Lobby ms | Arena ms | Examinator ms | PNGs decoded at start / after Examinator | Heap after construct MB | Heap after Examinator MB | Hot ns/call | Hostile ns/call |
| --- | --- | ---: | ---: | ---: | ---: | --- | ---: | ---: | ---: | ---: |
| eager | combat | 592.2 | 0.01 | 0.03 | 0.03 | 38 / 38 | 53.4 | 53.4 | 11.0 | 37.6 |
| virtual | combat | 0.8 | 124.7 | 350.6 | 60.1 | 0 / 37 | 0.0 | 48.4 | 18.3 | 56.5 |
| eager,protection | combat | 603.6 | 0.13 | 0.24 | 0.18 | 38 / 38 | 53.5 | 53.5 | 75.6 | 137.0 |
| eager,logging | combat | 582.6 | 30.3 | 5.3 | 3.6 | 38 / 38 | 53.4 | 54.1 | 71.8 | 92.6 |
| virtual,protection,logging | combat | 2.5 | 146.9 | 338.0 | 58.3 | 0 / 37 | 0.0 | 49.1 | 154.2 | 161.7 |
| eager | training | 569.1 | 0.01 | 0.01 | 0.03 | 38 / 38 | 53.4 | 53.4 | 12.3 | 38.1 |
| virtual | training | 0.8 | 126.6 | 155.4 | 74.7 | 0 / 33 | 0.0 | 21.4 | 17.6 | 69.4 |
| eager,protection | training | 692.6 | 0.12 | 0.11 | 0.18 | 38 / 38 | 53.5 | 53.5 | 101.4 | 85.0 |
| eager,logging | training | 579.8 | 25.5 | 4.2 | 4.2 | 38 / 38 | 53.4 | 54.1 | 71.2 | 96.7 |
| virtual,protection,logging | training | 2.5 | 144.8 | 125.3 | 57.2 | 0 / 33 | 0.0 | 22.1 | 159.9 | 149.9 |

How to read it:

- **Delayed creation** removes the roughly 0.6 second startup cost and, in a Training room that never draws NPC poses
  or the Combat background, cuts retained image heap from 53 MB to 21 MB. The cost moves to the first use of each
  image (about 125 ms in the lobby, 155 to 350 ms when the arena first draws) and adds a small hash lookup per call.
- **Security** adds a regex and set check to every lookup, about 60 to 90 ns more per call. Per-frame drawing performs
  tens of lookups, so this is negligible at 60 FPS, and every hostile key is rejected without reaching the loader.
- **Added functionality** costs about 60 ns per call (two `nanoTime` reads and counters) and about 0.7 MB of heap, and
  gives the per-key table. Calls in the logging rows also include the first-access log lines.
- Heap is measured after forced GCs and includes only retained images. Decoding peaks are not captured.

## Verification

`ImageAssetsProxyTest` covers the real catalog, one decode per key for the virtual proxy, shared portrait source,
hostile-key rejection without delegate calls, logging counts, and factory chain order and invalid modes. Existing
`AssetManagerTest` and Examinator/HUD tests pass unchanged on the default eager mode.
