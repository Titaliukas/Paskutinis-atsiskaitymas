# Character animation Flyweight benchmark

The project’s second-part requirements (§4.3c, p. 3 of `D02_Reikalavimai-projektui-v2025-v05.2.pdf`) call for measurements of Flyweight speed and memory. This comparison measures the animation implementation at `0c9572cca8e75a520c3f19ac9e6edbce88977b17` (`feat: flyweight animations`) plus the benchmark hooks and test sources in this checkout. The exact source and replay SHA-256 values are recorded in [the raw runs](raw/runs.csv). Both modes were built from this same working tree.

## Findings

See [Ordinary Gameplay and Stress Scenario](animation-flyweight-results.xlsx) for both tables. Values are medians across six independently launched JVMs per mode and scenario. For frame percentiles, each JVM first computes its own nearest-rank p50 and p95 from the unrounded nanosecond samples. The table then takes the median of those six run values. Bytes in the workbook use 1 KiB = 1,024 bytes.

**Ordinary Gameplay.** Sharing reduced clip creation from 40 to 30 and frame descriptors from 124 to 93. Preparation allocations fell from 985.5 to 968.8 KiB. Median total frame time was 0.5963 ms without sharing and 0.5904 ms with sharing. The per-run median ranges overlap (0.5851–0.6141 ms and 0.5859–0.6055 ms, respectively), so this sample does not establish a frame-time benefit for four players. Preparation took 2.207 ms and 2.446 ms, with overlapping ranges. The ordinary retained-heap deltas fluctuate around zero at this measurement scale.

**Stress Scenario.** Sharing reduced clip creation from 16,384 to 32 and frame descriptors from 53,248 to 104. Median preparation time fell from 13.202 to 1.250 ms. Preparation allocations fell from 28.33 to 0.66 MiB (97.7%). Measured frame allocations fell by about 1%. The retained-heap delta was 12.95 MiB without sharing. With sharing it was within the sampling noise around zero, with a raw median of −0.96 MiB. A negative sample means the whole JVM retained less memory after collection than at baseline. It cannot represent a negative scenario footprint.

Median stress frame time fell from 2.9708 to 2.8610 ms and p95 from 3.3922 to 3.0301 ms. The two modes each had a median of 26 collections during the frame loop. Their median collection times were 574.5 and 4.0 ms under Serial GC. The cost of tracing the larger live object graph is a plausible contributor. The main observed savings were in prepared descriptors, heap, and preparation cost. The collector, offscreen renderer, and workload limit how far the frame and pause figures generalize.

## Environment

| Setting | Value |
|---|---|
| Host | MacBook Pro (Mac16,1), Apple M4 arm64, 4 performance cores and 6 efficiency cores, 16 GB RAM |
| OS | macOS 27.2.1 (26B131) |
| Java | Eclipse Temurin OpenJDK 25.0.4.1+1-LTS, 64-bit |
| JVM flags | `-Xms256m -Xmx256m -XX:+UseSerialGC -Djava.awt.headless=true -Dgame.assets.proxy=eager` |
| Renderer | Swing EDT, Java2D `BufferedImage.TYPE_INT_ARGB` at 960 × 540, nearest-neighbor body sprites |
| Clock | Fixed 16,666,666 ns animation step with no sleep or display synchronization in timed runs |
| Assets | Both modes use the eager `AssetManager` cache and the same decoded PNG strips and backing pixel data |

## Scenarios and controls

**Ordinary Gameplay.** `AnimationBenchmarkReplay` runs five seconds of scripted inputs through the authoritative Training simulation at 60 ticks/s and exports 150 snapshots at 30 Hz through `SnapshotMapper`. The client replays them at 60 frames/s of presentation time, with an intermediate presentation update between snapshots. Each lap repeats the same inputs and resets positions to the starting snapshot while ticks continue increasing. Attack UUIDs are normalized in the fixture so bytes can be reproduced without changing event identity. The replay uses the ordinary `GamePanel` path for interpolation, HUD, arena, particles, character factories, and attack effects. The four players start on the Training track.

| Slot | Player | Character |
|---|---|---|
| 1 | Asta | GOGIS |
| 2 | Jonas | GOGIS |
| 3 | Milda | PATASIJUS |
| 4 | Tomas | VACIJUS |

All four walk, jump, fall, land, go prone, rise, and perform melee and ranged attacks. The replay also visits idle. The scripted sequence has no Examinator casts and ends before the first timed item spawn. Particle randomness is seeded with 42.

**Stress Scenario.** A 64 × 32 grid holds 2,048 body renderers, 512 for each of the four characters. Every entity requests idle, walk, jump_up, fall, melee, ranged, examinator_cast, and prone_hold. Each clip selection lasts 36 presentation frames. Eight phase offsets stagger actions by column, and alternate columns face left. This uses the same `AnimationPlayer`, `AnimationClipFactory`, `CharacterPose`, and body renderers as the arena. The grid exercises animation and drawing without game simulation or a HUD.

**Clip ownership.** With Flyweight uses the production singleton and one playback cursor per entity. Without Flyweight assigns one instance of the same factory per entity, which keeps its own clips and frame descriptors for reuse when an action returns. Both factories create views over the same sprite pixels. The baseline avoids PNG redecoding, pixel copies, and reconstruction on each action change. The normal client always selects the singleton.

The preflight compared selected frame indices and all rendered pixels for one full cycle of each scenario (300 ordinary frames and 288 stress frames). It also checked clip and frame object identity for same-character entities. Both scenarios used **zero fallback clips** in both modes.

## Timing, memory, and run order

- Every measured process performs an unmeasured preparation and three warm-up cycles in its own mode. It then discards those objects. Warm-up uses a separate factory in shared mode so it does not fill the production singleton used for measurement. Run pairs alternate which mode executes first.
- Fresh preparation starts with cold clip caches and hot decoded assets. Ordinary preparation consumes the first 300 presentation frames without draws to touch the clips used in the replay. Stress preparation allocates the grid’s playback state and requests its eight clips per entity. Preparation time is the wall time of this step. Both are measured before the frame loop.
- The ordinary measured loop contains 1,500 frames after 900 warm-up frames. Stress measures 1,440 frames after 864 warm-up frames. Animation update measures clip selection and cursor advancement, including authoritative action selection in ordinary gameplay. Draw measures the complete Java2D paint for that scenario. Total frame includes all presentation work in the update and the draw. Throughput divides the measured frame count by wall time around the full loop.
- Allocated bytes are deltas from HotSpot’s allocation counter for the EDT. Preparation and measured-frame allocations use disjoint windows. The measurements include all work on that thread in the corresponding window, including non-animation rendering and presentation in Ordinary Gameplay.
- Retained heap is the prepared state’s used heap minus its pre-preparation baseline. Each sample follows three explicit full-GC requests under Serial GC, outside the timed sections. The replay data, canvas, sample buffers, preloaded assets, and empty scenario already exist at baseline. The post-GC sample keeps the prepared workload, playback cursors, and their factories reachable in both modes. This JVM-wide difference includes other state retained by preparation and has a noise floor, especially with four players. It measures a different quantity from allocated bytes.
- Descriptor counts come from the identity-distinct clips in the live caches and their frame sequences. The workload keeps the same roster throughout each JVM and does not evict clips, so the reachable counts account for all descriptors that preparation and measurement created. GC counts and collection time come from the collector MXBeans around the measured frame loop. Serial GC performs stop-the-world collections and the MXBeans report time at millisecond granularity.
- All speed measurements are offscreen. The screenshots are separate visible demonstrations. Visible-game FPS was not measured.

## Screenshots

![Four players and their HUD cards in the live Training client](screenshots/ordinary-gameplay.png)

**Ordinary Gameplay, With Flyweight.** Asta’s game window just after the four-player Training match started, with the replay roster on the track. Four regular clients connected to a local server. The unmodified Retina capture is 1,984 × 1,366 pixels and includes the native title bar.

![The visible 2,048-entity stress benchmark window](screenshots/stress-scenario.png)

**Stress Scenario, With Flyweight.** The running standalone stress grid contains 2,048 entities and uses the same body renderers and clips as the offscreen workload. The unmodified Retina capture is 1,920 × 1,136 pixels.

## Rerun

From the repository root with a standalone Java 25 JDK:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw -B -ntp clean verify
scripts/benchmark-animation-flyweight.sh /tmp/animation-flyweight-rerun.csv
```

The runner creates a new CSV. Omit the output argument to write to the report location when it does not already contain a campaign. The script runs the equivalence preflight before starting any measured processes.

To rebuild the workbook with the Codex Artifact Tool Node runtime:

```sh
artifact_modules="$HOME/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules"
report_build="$(mktemp -d)"
ln -s "$artifact_modules" "$report_build/node_modules"
cp scripts/report-animation-flyweight.mjs "$report_build/"
node "$report_build/report-animation-flyweight.mjs" \
  /tmp/animation-flyweight-rerun.csv /tmp/animation-flyweight-rerun.xlsx
```

To reproduce the ordinary screenshot, start the usual packaged server and four `game-client.jar` clients, create a Training lobby, confirm the roster above, then start the match. The stress demonstration uses the same grid as the timed run and closes automatically after the specified number of seconds.

```sh
java -Djava.awt.headless=false -Dgame.assets.proxy=eager -Xms256m -Xmx256m -XX:+UseSerialGC \
  -cp game-client/target/test-classes:game-client/target/game-client.jar \
  lt.ktu.paskutinisatsiskaitymas.client.AnimationFlyweightBenchmark show-stress 30
```

Final verification passed on Java 25 with 417 tests passing. The existing opt-in particle benchmark was skipped. The game clients and local server were closed after capture.
