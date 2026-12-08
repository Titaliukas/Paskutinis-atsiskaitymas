# Paskutinis atsiskaitymas

A small platform game for up to four players, built for a university Object-Oriented Programming Patterns project.
The Java 25 server owns movement and collision state; Swing clients send keyboard/controller intent and render authoritative
JSON snapshots with Java2D sprites and primitive fallbacks.

Each room has a 960×540 arena selected by the host at creation: **Combat** (default, six surfaces, two student NPCs and a paired
side passage) or **Training** (stadium background, ground and two moving platforms, no NPCs or passage). Both support up to four players,
character/stat selection, combat, items, stress and respawn. Players create or join independent four-player
rooms from a browser or by code, then choose and confirm a character. The host starts the game; starting closes entry, including
reconnects. If the host leaves, the lobby closes for everyone. Combat runs recurring NPC waves and ends when at
most one active player remains. Combat shows the result for two simulation seconds, then opens match stats
and host-controlled rematches. Combat and Training rooms can run on the same server. See [Builder and arenas](docs/builder-arenas.md) for the
UML mapping, coordinates and verification.

## Stack and architecture

- Java 25 and Maven Wrapper
- Swing/Java2D desktop client
- Java-WebSocket server and the JDK WebSocket client
- Jackson JSON DTOs and JUnit 5
- Server-only Docker image

```text
game-client ──────────────────────────────> game-protocol
game-server ───> game-protocol
            ├──> game-application ───> game-domain
            └────────────────────────> game-domain
```

| Module             | Responsibility                                                                              |
| ------------------ | ------------------------------------------------------------------------------------------- |
| `game-domain`      | Arena, characters, items/events, NPC strategies/controllers, projectiles, effects, movement and collision |
| `game-application` | Commands, retained input, bounded queue, match controller, and fixed-step loop              |
| `game-protocol`    | Validated transport DTOs and JSON codec; no domain entities                                 |
| `game-server`      | Lobby mediator, connections, per-lobby slots and runtimes, command translation, and snapshots              |
| `game-client`      | KTU pixel UI, settings overlay, keyboard and controller input, asynchronous networking, Java2D rendering  |

The server and clients are separate programs because the headless server owns authoritative state while every
player needs an independent desktop UI. They remain in one repository so both processes use the same versioned
protocol and verification build. See [docs/architecture.md](docs/architecture.md) for threading and message flow.

## Prerequisites and Java 25 setup

Source builds and Swing clients require a standalone JDK 25, preferably Eclipse Temurin. Install the JDK variant
for the operating system and CPU architecture, reopen the terminal, and verify:

```sh
java --version
javac --version
```

Both commands must report version 25. On macOS/Linux, the Maven Wrapper also needs `unzip` and either `curl` or
`wget` on its first run. On Windows, use `mvnw.cmd` instead of `./mvnw`. A separate Maven installation is neither
needed nor supported.

In VS Code, install the recommended Microsoft Extension Pack for Java, run **Java: Configure Java Runtime**, and
select the standalone JDK 25 for this workspace. The Docker extension is optional. Shared tasks verify/package the
project and manage Compose; launch configurations start the server, Alice, Bob, or all three processes.

Docker server deployment requires Docker with Compose but does not require Java on the Docker host. Swing clients
always require Java 25 and a desktop environment.

## Fresh clone and build

```sh
git clone <REPOSITORY_URL>
cd <REPOSITORY_DIRECTORY>
java --version
javac --version
./mvnw -version
./mvnw -B -ntp clean verify
```

The build checks module/import boundaries, runs all physics, application, protocol, WebSocket, capacity,
lobby isolation, admission, and shutdown tests, then produces:

- `game-server/target/game-server.jar`
- `game-client/target/game-client.jar`

Client tests run in headless mode and render Swing/Java2D components offscreen; the packaged desktop client
still opens its normal window. The optional particle performance benchmark is enabled with
`-Dparticles.benchmark=true`; all other tests run in the standard build.

## Start a local game directly (macOS)

Install a standalone JDK 25 first. Replace `/path/to/Paskutinis-atsiskaitymas` below with your clone's root
directory (the folder containing `mvnw`, `pom.xml`, and all five modules). Run these steps in order.

Terminal 1 — select JDK 25, build the whole project, and check both runnable JARs:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
export PATH="$JAVA_HOME/bin:$PATH"
java --version
javac --version
cd /path/to/Paskutinis-atsiskaitymas
./mvnw -version
./mvnw -B -ntp clean verify
```

All Java version checks, including the Maven Wrapper's Java version, must report 25. Wait for the build to finish
with **BUILD SUCCESS** before continuing. From the same root, confirm that both files exist:

```sh
ls -lh game-server/target/game-server.jar game-client/target/game-client.jar
```

Both JARs include their runtime dependencies. A working server alone does not prove that the client was packaged:
the reactor builds the server before the client, and `clean` deletes previous build outputs. If the build fails,
fix the reported error and rerun the full command before launching. Test skipping is not required.

Terminal 1 — start the server and leave it running:

```sh
java -jar game-server/target/game-server.jar
```

Wait for `Listening on 0.0.0.0:8080/game`.

Terminal 2 — open a new terminal, select the same JDK, and enter the project root again before starting Alice:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
export PATH="$JAVA_HOME/bin:$PATH"
cd /path/to/Paskutinis-atsiskaitymas
java -jar game-client/target/game-client.jar ws://localhost:8080/game Alice
```

On Alice's client, enter the server address on the first screen if it differs and click **Connect** to open **Available rooms**, choose **Combat** or **Training** in the
**Arena** menu, then click **Create room**. The room list and room header display the arena.
The host can click **Copy code** beside the room code while choosing or in the waiting room.

Terminal 3 — an optional second player, **before Alice clicks Start game**:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
export PATH="$JAVA_HOME/bin:$PATH"
cd /path/to/Paskutinis-atsiskaitymas
java -jar game-client/target/game-client.jar ws://localhost:8080/game Bob
```

On Bob's client, click **Connect**, select Alice's room and click **Join selected**, or paste the room code
and click **Join by code**. Repeat in additional terminals with other nicknames for up to four players total.

After entering a room, choose a character, adjust its stats, and click **Confirm character**. The waiting
room shows confirmed portraits and marks members who are still choosing. The host can click **Start game**
when all current players have confirmed. Combat starts with two to four players. Training starts with one to four.
See [Mediator and lobbies](docs/mediator-lobbies.md).

### Demonstrate Combat with Alice and Bob

1. Create a **Combat** room as Alice, then join it as Bob. Select **Vacijus** in both clients, confirm both
   characters, and click **Start game** as Alice.
   Both clients show the two-second title, the **3 → 2 → 1** countdown, **FIGHT**, and the banner for wave 1.
2. Try moving or attacking during the countdown. Movement becomes active in wave 1, and attacks require a fresh
   press. With both players standing at their spawns, press **L** on each client when **FIGHT** appears. The two
   Examinators can clear the wave. Watch the five-second cooldown, two-second warning, then wave 2.
3. Either player becomes a spectator at 100% stress. If Bob leaves with only Alice still in the arena, Alice sees
   the victory banner with her nickname. After two seconds of simulation time, connected members see match stats.

### Reproduce a three-client Combat rematch

1. Run the server and the Alice and Bob clients as above. Open a third terminal with Java 25 and run
   `java -jar game-client/target/game-client.jar ws://localhost:8080/game Casey`.
2. Have Alice create a **Combat** room and Bob and Casey join it. Choose **Vacijus** for Alice and confirm all
   three builds. Alice clicks **Start game**.
3. When wave 1 begins, move Bob and Casey to Alice's left on the ground and have them stand still. Turn Alice
   left and tap **J** repeatedly, allowing time between shots, until both guests reach 100% stress. All three
   clients should see the result and then the stats card. Keep all clients in the room.
4. Have Bob click **Ready** and keep Casey unready. Alice should see **Ready guests · 1**. Alice clicks
   **Play Again**. Alice and Bob spawn with their original builds. Casey watches the round and receives the
   same snapshots, with a spectator badge and no character to control.
5. Finish that round. This time have Casey click **Ready** and keep Bob unready. Alice clicks **Play Again**,
   and Casey now spawns with the previously confirmed build. To close the room for all three clients, have
   Alice open **Settings** and leave the room.

In a running **Training** game, press `/` or click **/ Console** to open the console. Press Enter to run a
command and Esc to return to the game. Each player can change their own character.

| Command | Effect |
| --- | --- |
| `help` | Show the available game commands. |
| `clear` | Clear the console history and restore the opening prompt. |
| `stat health 237` | Set maximum health to 237% and refill health. |
| `stat speed 175` | Set base movement speed to 175%. |
| `stat jump random` | Pick a random base jump-height percentage. |
| `reset` | Return to spawn, restore the confirmed stats and full health, and clear stress and temporary effects. |

All three stats accept any whole percentage from 1 to 1000, or `random`. Training overrides survive normal
respawns until you use `reset` or leave the game.

Joining is closed once the game starts, even after a guest disconnects. **Leave room** returns to the browser.
If the host leaves or loses connection, guests return to the browser with a closure message. Each lobby runs
an independent world.
The highlighted card is marked **Selected**; Tab and Space also let you choose a card with the keyboard.
When the first game starts, the window is fitted to a 960×540 (16:9) GamePanel, reduced proportionally if needed
for the current monitor's usable work area. Frame decorations, form, margins and status are measured separately
in logical Swing units. Later snapshots, repeated status messages and reconnects retain your chosen window size;
manual resizing remains available, with letterboxing when you choose a different aspect ratio.
Character selection, the lobby, and the HUD share a cached portrait cropped from each character's idle animation.
Below the portraits, sliders adjust maximum health, movement speed,
and jump height from **50–150%** in steps of **5**. Each starts at **100%** and shares a **300-point budget**:
lower one stat to free points before increasing another. Unused points are allowed.
**Undo change** steps back through both character choices and stat adjustments; each slider drag is one step.
Switching characters resets all stats to 100%; undoing the switch restores the previous customized character.
Selection, sliders, and undo are disabled while connecting, waiting in a lobby, or playing.
A failed or cancelled selection retains undo history. Successful confirmation clears it and keeps the chosen
character and stats as the baseline for the next room. Each window has its own history.
Multiple players may choose
the same character. Players appear at four distinct spawn positions; each client marks its own world character
with a white outline and `(you)`. Every client shows the same four slot-based corner cards with each player's
chosen portrait, nickname and authoritative stress. The local card has a white border and `(you)`.
In the arena, all players use the same animation library. Movement, jump, landing, prone transitions, attacks,
and Examinator casting follow the server's snapshots.
Each character has a different attack role (J: ranged, K: melee):

| Character | Ranged | Melee |
| --- | --- | --- |
| PATASIJUS | 12 damage | 32 damage and strong knockback |
| VACIJUS | 30 damage | 12 damage |
| JURGELINIS | 16 damage and slows to 30% speed for 4 seconds | 16 damage and knockback |
| GOGIS | 20 damage and slows to 65% speed for 2 seconds | 22 damage and knockback |

Combat's two student NPCs show authoritative activity labels and switch among four poses; Training has no NPCs. Stop the direct server
with `Ctrl+C`. One to three clients also work; unused corners remain clear.

## Start the server with Docker Compose

```sh
docker compose up --build -d game-server
docker compose logs -f game-server
```

Press `Ctrl+C` to stop following logs, then start up to four Swing clients with the commands above. Compose uses
project `paskutinis-atsiskaitymas`, service `game-server`, and image
`paskutinis-atsiskaitymas-server:local`. The container runs headlessly as a non-root user and contains only the
server JAR and Java 25 runtime.

Stop and remove this project's server container and network with:

```sh
docker compose down
```

## Facade demonstration without a game window

`GameClientFacade` coordinates three private subsystems: `CharacterSelection`, `SelectionHistory`, and
`ClientConnection`. Its two clients are `ConnectionWindow` and `GameClientFacadeDemo`; each owns an independent
facade. The facade saves selection mementos for undo, sends the current build on confirmation, and delegates
input and observer registration to the connection. The window retains rendering and input-device/SDL lifecycle.

After `./mvnw -B -ntp clean verify` with Java 25, start the server in one terminal:

```sh
java -jar game-server/target/game-server.jar
```

In another terminal, run the second facade client:

```sh
java -Djava.awt.headless=true -cp game-client/target/game-client.jar \
  lt.ktu.paskutinisatsiskaitymas.client.GameClientFacadeDemo ws://localhost:8080/game FacadeDemo
```

Both arguments are optional (defaults: `ws://localhost:8080/game`, `FacadeDemo`). The demo prints character/stat
changes after creating a Training room, restores VACIJUS with 75/125/100 via undo, confirms, starts the game, receives a `WORLD_SNAPSHOT`, then disconnects
and closes its HTTP client. It uses the EDT for facade operations and waits on the main thread for at most 12
seconds; failure prints an error and exits unsuccessfully. Stop the server with Ctrl+C afterwards. The runnable
client JAR's main class remains `GameClientMain`.

## Controls

Character selection uses the Memento pattern in `game-client`: `CharacterSelection` is the originator,
`SelectionMemento` is the opaque memento interface, and `SelectionHistory` is the caretaker that stores mementos in
a stack. The saved character and stats live in the private nested `CharacterSelection.Snapshot`, so only the
originator can read or restore them. `GameClientFacade` saves mementos only for actual changes; restoring
cards and sliders during undo does not save another memento. See the [UML and build flow](docs/character-selection.md).
The picker stays visible but disabled while connecting, switches to the waiting room after admission, and shows
the arena after the host starts. Leaving, host departure, or a connection error returns to the picker.
The selected character and stat allocation are sent in `SELECT_CHARACTER` after joining a room. The server validates the build,
applies it in the game loop, and keeps it across respawns. Temporary boosts and slows still compose with the build.
All four characters currently share the same health, speed, and jump defaults; attack damage remains character-specific.

Press **Esc** (or click **Settings**) to open the settings overlay: **Nickname** (locked while in a room), **Display**
(**Windowed** or **Fullscreen**, also toggled with **F11**) and **Input**. Below the Input dropdown a guide lists the
buttons of the selected device. **Save** applies the changes, **Cancel** discards them, and **Leave room** (only shown
in a room) leaves it. The overlay can be opened at any time, also mid-game; gameplay input is paused while it is open.
Fullscreen is borderless on the current monitor and skips the first-join window sizing.

For **8BitDo controller**, the left stick moves, the bottom face button jumps, the left face button or right
shoulder performs a ranged attack, and the right face button or left shoulder performs a melee attack.
These are SDL-normalized positions; printed labels depend on the model and mode. This option matches reported
names containing `8bitdo` (case-insensitive) and requires SDL to detect and map the controller in its current mode.
A mapping for the Ultimate 2C Wireless over Bluetooth on macOS is bundled in `gamecontrollerdb.txt`.

| Action     | Keyboard                 | Xbox controller               | PlayStation controller           |
| ---------- | ------------------------ | ----------------------------- | -------------------------------- |
| Move left  | `A` or `Left`            | Left stick                    | Left stick                       |
| Move right | `D` or `Right`           | Left stick                    | Left stick                       |
| Jump       | `Space`, `W` or `Up`     | `A`                           | `Cross`                          |
| Ranged     | `J`                      | `X` or `RB`                   | `Square` or `R1`                 |
| Examinator | `L` (press) | `Y` | `Triangle` |
| Prone/dodge | Hold `S` or `Down` | Hold D-pad Down | Hold D-pad Down |
| Melee      | `K`                      | `B` or `LB`                   | `Circle` or `L1`                 |

Every character has an **Examinator** cyborg drone: one accepted press starts a 30-second cooldown and a
0.8-second entry from above the arena to its center, followed by 0.6 seconds of inspection. It then acquires targets one at a
time (0.2-second pause, 0.5-second aim, 0.2-second laser feedback), using that character's ranged effects. Holding
L/top face never repeats it. Hold S/Down (D-pad Down on all controllers, including 8BitDo) to go prone while
grounded; release to stand. Prone blocks voluntary movement/jump/new attacks and dodges Examinator only.
Ordinary combat and external impulses still work. Respawning or entering prone cancels any active sequence without
refunding cooldown. The drone is hidden while idle; status appears below Stress in each owner's HUD card.
Both clients show the same server-recorded shots and active drone positions. See
[Iterator and Examinator](docs/iterator-examinator.md) for GoF roles, the deterministic domain demonstration,
resource fallbacks, and a two-client verification scenario.

The client tracks both press and release, so movement does not depend on operating-system key repeat. Click the
game area if keys do not respond. Releasing every movement key stops the character. Holding both left and right
produces no horizontal movement.

Controllers are read through [Jamepad](https://github.com/libgdx/Jamepad) (SDL2), whose native libraries for Windows,
macOS and Linux are bundled in the client JAR. Plug the controller in before starting the client. The stick has a
dead zone, so a resting stick does not move the character, and unplugging the controller stops all input. If SDL
cannot load, the dropdown offers only the keyboard.

Combat v2 stationary surfaces are roof `(45,215,870)`, canopy `(333,344,294)`, service platform `(210,280,120)` and
ground `(0,421,960)` (X, top Y, width). Walk under the canopy, jump onto it, jump onto the service platform,
then onto the roof with the default build. The 129-unit canopy-to-roof gap needs the service platform; shared
jump/gravity constants are unchanged. The old side ledges were removed. Platforms catch downward movement and
allow upward passage. At ground level, paired concrete edge openings transfer players to the opposite edge;
the full body must fit inside Y=343–421. Training uses its v2 stadium background and one ground edge at Y=448.
Both arenas also contain one horizontal and one vertical moving platform, described below.
Both original v1 and v2 PNG files are preserved. Subtle platform rims and the service platform/openings are
painted from snapshot geometry. Small-window HUD cards scale down to leave the openings visible.

Enable thin geometry outlines on a client:

```sh
java -Dgame.debug.geometry=true -jar game-client/target/game-client.jar ws://localhost:8080/game Alice
```

## Platform Template Method

`Platform` is abstract. Its final update sequence remembers the previous position, calls
`calculateNextPosition(seconds)`, refreshes collision bounds, then carries assigned standing players and NPCs
by the platform displacement. `StationaryPlatform` returns its current position; `HorizontalPlatform` and
`VerticalPlatform` travel at constant speed and reverse at their endpoints, retaining overshoot.
The game loop assigns supports before moving any platform, then runs character and NPC physics.
Jumping detaches immediately without inheriting platform velocity; walking off and knockback also release support.

| Arena | Movement | Start → end (top-left) | Size | Speed (units/s) |
| --- | --- | --- | --- | ---: |
| Combat | Horizontal | `(360,130)` → `(540,130)` | 120×10 | 60 |
| Combat | Vertical | `(760,350)` → `(760,280)` | 120×10 | 40 |
| Training | Horizontal | `(160,350)` → `(400,350)` | 120×10 | 60 |
| Training | Vertical | `(640,360)` → `(640,250)` | 120×10 | 40 |

Existing surfaces use `StationaryPlatform`. Moving platforms reuse the `SERVICE` appearance and existing
snapshot geometry; clients render the server positions without simulating paths. The Prototype pattern is
preserved: `clone()` keeps subtype and motion phase with a fresh UUID, while `copyAt(Position)` translates
the entire path. Each session clones its platform recipes to own independent movement state.
Circular paths, endpoint pauses, crushing damage and inherited jump momentum are not implemented.

## Manual playable test

1. Start the server and four clients. Create a Combat lobby and join the other three by code.
2. Try a fifth client while waiting: it receives `LOBBY_FULL`. Have a guest leave, then reuse that slot.
   Start as host and check four distinct spawns and corner HUD cards. New joins now receive `LOBBY_STARTED`.
3. With default stats, walk under the canopy, jump onto it, then the service platform and roof. Repeat from the other side.
4. Walk outward into each ground-level opening. Check opposite-side arrival, continued movement, stable stress/health and no bouncing.
5. Try both edges outside the opening height and at roof height: they remain closed. Check combat, items and respawn.
6. Resize the window, including a non-16:9 size; compare debug outlines against the background.
7. Ride both moving platforms in Combat and check reversals, jumping off and walking off.
8. Create and start a Training lobby on the same server. Repeat the platform check and verify its ground surface,
   four spawns, closed edges and lack of NPCs. Check that each lobby receives only its own players and events.
9. Have the first host leave: its guests return to the room browser while the second lobby keeps playing.
10. Stop the server and verify clients disconnect without freezing.

Automated offscreen GamePanel previews from actual server snapshots can be reproduced after `clean verify`:

```sh
./scripts/render-arenas.sh
```

42 PNG and seven source JSON files cover ground, canopy, service platform, roof and both openings in
`game-client/target/arena-previews/`, at 960×540, 640×360 and letterboxed
640×400, with normal and debug variants. This verifies rendering without opening a desktop game window.

## Room browser Iterator demonstration

1. Start the server and four clients on the same address. Have Alice create a **Combat** room and Bob
   create a **Training** room. Have Carol join Bob by code. Keep both rooms waiting.
2. On Dana’s client, choose **Any arena** and **Any**, then click **Refresh**. Check that Combat shows
   **1/4** and Training shows **2/4**. The first room appears immediately, and the second follows.
   To make the stagger easier to see, create a few more waiting rooms with additional clients and refresh again.
3. Choose **Training** in the arena filter, then **2 free slots**. Bob’s room matches both. Switch
   to **Any arena** to check the slot filter on its own. Choose **Combat** while keeping **2 free slots**
   to see the empty result if the only Combat room is Alice’s.
4. Join Bob’s room with one more client and refresh Dana’s search for **Training** and **2 free slots**.
   Bob’s room now has one free slot and is omitted. Selecting **1 free slot** shows it again.

## Play over a LAN

The server binds to `0.0.0.0`. Local clients use `ws://localhost:8080/game`; a different computer must use:

```text
ws://<SERVER_LAN_IP>:8080/game
```

To set up LAN play:

1. Put the server and client computers on the same network.
2. Find the server host's active LAN address:
   - Windows: run `ipconfig` and locate the active adapter's IPv4 address.
   - macOS: check Network settings or run `ipconfig getifaddr en0` for a typical Wi-Fi interface.
   - Linux/Raspberry Pi OS: run `hostname -I` and use the address for the active LAN interface.
3. Allow inbound TCP port 8080 in the server host's firewall.
4. Start the server directly or with Compose.
5. On the other Java 25 desktop computer, run:

   ```sh
   java -jar game-client.jar ws://<SERVER_LAN_IP>:8080/game Bob
   ```

6. Connect both clients, create a room on the first, and join it from the second client’s browser or by code. Do not use `localhost` from the second computer because it refers to that computer itself.

The server image works on ARM64 Raspberry Pi OS and AMD64 Linux/cloud hosts without a hard-coded platform.
Raspberry Pi uses the ARM64 image variant; typical cloud hosts use AMD64. Direct JAR deployment needs Java 25 on
the host, while Docker deployment needs Docker but no host Java installation.

Public Internet deployment is not production-ready. TLS, authentication, restrictive firewall rules, and a
reverse proxy are required before exposing the server outside a trusted network.

For a course demo over the Internet, [Hosting the server on Azure](docs/azure-hosting.md) runs the server image on
an Azure for Students VM. Pushing a `v*` tag runs the [Release workflow](.github/workflows/release.yaml), which
publishes the server image to GHCR and a Windows client (`.exe` with bundled Java) to GitHub Releases.

## Configuration

| Setting                            | Applies to        | Default                    | Purpose                                 |
| ---------------------------------- | ----------------- | -------------------------- | --------------------------------------- |
| `-Dgame.debug.geometry=true`       | Client JVM        | `false`                    | Thin collision outlines                 |
| `-Dgame.assets.proxy=<modes>`      | Client JVM        | `eager`                    | Image asset Proxy: `eager`/`virtual`, `protection`, `logging` |
| `-Dgame.server.port=<PORT>`        | Direct server JVM | unset                      | Highest-precedence listening port       |
| `SERVER_PORT` environment variable | Direct server JVM | `8080`                     | Listening port without the JVM property |
| `SERVER_PORT` environment variable | Compose host      | `8080`                     | Host port mapped to container port 8080 |
| Client address/first argument      | Client            | `ws://localhost:8080/game` | Configurable WebSocket endpoint         |
| Nickname/second argument           | Client            | `Player`                   | Display label, 1–32 characters          |

For a direct server on port 9090:

```sh
SERVER_PORT=9090 java -jar game-server/target/game-server.jar
java -jar game-client/target/game-client.jar ws://localhost:9090/game Alice
```

Alternatively use `java -Dgame.server.port=9090 -jar game-server/target/game-server.jar`.

## Protocol summary

The `/game` endpoint accepts JSON text messages with explicit stable types:

- `LIST_LOBBIES` / `LOBBY_LIST` exchange a page of joinable rooms with host nicknames, arenas and player counts.
  The request accepts optional `arenaType` and exact `freeSlots` (1–3) filters. A null `afterCode` requests the first page.
- `CREATE_LOBBY`: reserve the host slot with a nickname and an optional `arenaType` (`combat` or `training`). An omitted or null arena selects Combat.
- `JOIN_LOBBY`: reserve a guest slot with a nickname and a six-character code.
- `WELCOME`: returns connection UUID, assigned player UUID, slot, and nickname.
- `SELECT_CHARACTER`: confirms the chosen character and integer health, speed, and jump percentages.
- `LOBBY_STATE` publishes code, arena, host ID, lobby phase, and roster. A null character means the member is
  still choosing. `readyGuests` lists the IDs of connected guests who are ready for a Combat rematch.
- `START_GAME`: locks admission and starts Combat with two to four confirmed players, or Training with one to four.
- `LEAVE_LOBBY` / `LOBBY_CLOSED`: leave or acknowledge closure and return to the browser over the same connection.
- `SET_REMATCH_READY` sets a guest's ready flag during Combat stats. `PLAY_AGAIN` requests a new round as host.
  Both name the completed round. The server requires at least one ready guest and clears readiness on acceptance.
- `INPUT` sends the round number and a monotonically sequenced complete left/right/jump/ranged/melee/examinator/prone
  state.
- `WORLD_SNAPSHOT`: broadcasts validated `arenaType` (`combat` or `training`), arena/platform geometry, players (including health, character choice, stress and `slowed`/`prone`), items,
  NPC geometry/activity/facing/attack sequences and `stunned`, player `attacks`, and NPC `projectiles`
  at 30 Hz. Each NPC projectile
  carries its UUID, source NPC ID, explicit `projectileType` (`BOOK` or `DIPLOMA`), center, radius,
  velocity and `returning` flag. Client and server must use this same snapshot format; older snapshots
  missing these fields are rejected.
- `WORLD_SNAPSHOT.examinators`: per-owner drone phase/position/emitter/aim/cooldown, simulation time, and individually sequenced 0.2-second pre-hit laser feedback. These are separate from ordinary RANGED/MELEE attacks.
- For each player, `WORLD_SNAPSHOT.players[].lastAttack` is null until a confirmed attack, then carries its UUID,
  `attackType` (`MELEE` or `RANGED`), and facing direction. The client uses the UUID to start each body animation
  once, including shots whose hitboxes disappear between broadcasts. The cue clears on respawn.
- `WORLD_SNAPSHOT.match` carries the round number, phase, remaining simulation seconds, wave number, upcoming
  warning spawns, and eliminated player IDs and nicknames. `FINISHED` and `POST_MATCH_STATS` carry the same
  `outcome` object, with `winner: null` for a no-winner result. Other phases have `outcome: null`. The
  snapshot tick increases across rounds in the same lobby.
- `PING`/`PONG`: application-level liveness round trip.
- `ERROR`: reports malformed input, wrong direction, missing handshake, capacity, or queue pressure.

Unknown JSON, duplicate fields, trailing values, invalid fields, oversized messages, binary frames, and URL paths
other than `/game` are rejected. A fifth waiting-room join receives `LOBBY_FULL`; started lobbies return `LOBBY_STARTED`.
The former `HELLO` handshake is rejected: update clients and server together. Nicknames are display labels rather than
authenticated identities.

## Troubleshooting

- **Unable to access jarfile:** Java cannot read the JAR at the supplied path. Run `pwd` to check that this terminal
  is in the project root, then `ls -lh game-server/target/game-server.jar game-client/target/game-client.jar`.
  If a file is missing, run `./mvnw -B -ntp clean verify` from that root and wait for **BUILD SUCCESS**. Check both
  files again before launching; compilation or successful server startup alone does not confirm client packaging.
- **Wrong Java:** ensure `java --version`, `javac --version`, and `./mvnw -version` all report Java 25. In VS Code,
  select the same JDK with **Java: Configure Java Runtime**.
- **Port occupied:** stop the other listener or configure another port. Use that same port in every client URL.
- **Connection refused:** confirm the server says it is listening, the URL includes `/game`, and `ws://` is used
  for this local prototype.
- **LAN connection fails:** use the server's LAN address, check both machines can reach each other, and allow the
  published TCP port through the server firewall.
- **Keys do nothing:** wait for the host to start, then click inside the game panel. After disconnecting, join a waiting lobby or create a new one.
- **A character keeps moving:** return focus to the game window and press/release that direction once. Normal
  focus loss sends a neutral input state automatically.
- **Fifth client rejected:** only four slots exist. Disconnect one active client and retry.
- **Docker problem:** run `docker compose ps` and `docker compose logs game-server`; rebuild with
  `docker compose build --no-cache game-server` if necessary.

## NPC projectiles

During CHASE, NPCs keep moving and throw alternating books and diplomas, starting with a book, immediately
when ready and then at most every 1.2 seconds. Shots aim at the player's position at release and travel
straight at 360 units/second without homing or gravity. A player hit reduces horizontal movement speed
by 5% for three seconds. Further hits refresh the timer without stacking. The slowdown multiplies speed
boosts independently and does not change jumping or stress. Shields absorb projectiles and block new slow
applications and refreshes; they do not remove an existing slow. The client displays `−5% speed` below slowed players.

The first left/right arena-wall hit replaces the shot with an independent Prototype clone with a new UUID,
aimed at the thrower's position at that instant. Cyan outlines identify returning shots. These shots pass
through players and other NPCs; hitting the thrower stuns it for one second, with further hits refreshing
the stun. `STUNNED` replaces its displayed activity label while horizontal movement, melee and throwing
are paused. Behavior timers pause too; gravity and attack/throw cooldowns continue, and the same activity
resumes after the stun. Platforms, ground, ceiling and a second side-wall hit absorb shots. Each shot has
an eight-unit collision radius and six seconds total lifetime, including its return. Swept collision checks
resolve the earliest contact and remaining travel after a wall return inside the server tick.

At most eight projectiles are active. A throw skipped at capacity consumes its 1.2-second cooldown but
does not advance the book/diploma alternation. Removing a source NPC or disconnecting the shot's targeted
player removes its associated projectiles. All flight, effects and collision rules run on the authoritative
game-loop thread; clients render snapshots without deciding hits.

## Deterministic Strategy demonstration

After building with Java 25, run from the repository root:

```sh
java -cp game-domain/target/game-domain.jar lt.ktu.paskutinisatsiskaitymas.domain.NPCStrategyDemo
```

This drives the production session/controller with an explicit flat demonstration arena, without networking or sleeps. It prints PATROL, CHASE, the
ATTACK attempt resolved within a tick, FLEE, actual player stress, and the return to PATROL on the same NPC.
A successful ATTACK can be shorter than a snapshot interval; the client latches its image for 180 ms using the
monotonic attempt sequence while keeping the server activity label truthful.

Current limitations: direct snapshot rendering may look less smooth on slow networks; there is no prediction,
interpolation, multi-frame animation, sound, menu, or Internet security layer.

## Builder demonstration

```sh
java -cp game-domain/target/game-domain.jar lt.ktu.paskutinisatsiskaitymas.domain.BuilderDemo
```

Uses the real Director with Combat, Training and Combat again, showing that reusing a builder does not accumulate
surfaces or NPC recipes. See [docs/builder-arenas.md](docs/builder-arenas.md) for responsibilities and UML additions.

## Particles (client-only visual effects)

`game-client` renders chunky pixel-art particles for ranged shots, projectile hits, powerup pickups, active speed and jump boosts, item spawn sparkle and idle shimmer, jump puffs, landing dust scaled by fall height, moving-platform dust
and footsteps. They are presentation only: `ParticleTriggers` derives each burst by comparing two consecutive
authoritative `WorldSnapshot`s on the EDT, so the protocol, server and domain are unchanged.

Particles use the **Flyweight** pattern. `ParticleType` is the flyweight: the immutable, shared state of one
`ParticleKind` (colour, size, lifetime, physics constants, the pre-rendered sprite and the fade composites).
`ParticleTypeFactory` hands out exactly one `ParticleType` per kind. Each `Particle` keeps only its extrinsic state
(position, velocity, age) plus a reference to its type, and passes that state to `ParticleType.draw`. The earlier
version gave every particle its own copy and sprite; its measurements were recorded with
`implementation=naive`, the current ones with `implementation=flyweight`. A quick headless check of heap per
particle and median frame time:

```bash
./mvnw -B -ntp -pl game-client -am test -Dtest=ParticleBenchmarkTest -Dparticles.benchmark=true -Dsurefire.failIfNoSpecifiedTests=false
```

Results are written to `game-client/target/particle-benchmark.txt`.

### Particle measurements (Flyweight benchmarks)

Two ways to measure the particle system's speed and memory. Both write a console table and append one row to
`particle-stats.csv` (override the path with `-Dparticles.stats.csv=<file>`), so runs before and after the Flyweight
refactor can be compared row by row. The `implementation` column (`ParticleStats.IMPLEMENTATION`) says which build
produced a row (`naive` before the Flyweight refactor, `flyweight` after).

1. **Gameplay stats** - play normally. The client prints the table and appends a CSV row when the connection ends
   (stop the server, press Disconnect) or the client window is closed. One row per play session, `scenario=gameplay`.
2. **Heavy benchmark** - a visible window with many spawners that floods particles and stops by itself:

```bash
./mvnw -B -ntp -pl game-client -am package -DskipTests
```

```bash
java -cp game-client/target/game-client.jar lt.ktu.paskutinisatsiskaitymas.client.ParticleStressBenchmark --duration=20 --warmup=3 --spawners=40 --rate=1000 --cap=200000
```

`--rate` is particles per second per spawner. The warm-up is not measured. Row has `scenario=stress` and also
`retained_bytes_per_particle`: heap held per live particle, measured after the run with forced GCs.

Recorded columns: run info (timestamp, implementation, scenario, duration, JVM, cores, max heap, spawners, rate, cap);
volume (spawned total, per second and per kind, expired, evicted by the cap, peak and average live); speed (update,
draw and frame time as avg/p50/p95/p99/max in ms, frames, effective FPS, emit ns per particle); memory (bytes
allocated by particle code in total, per spawned particle and split into emit/update/draw, sprites created and their
bytes, heap start/peak/end, GC count and pause time, retained bytes per particle).

## Image assets (Proxy)

`AssetManager` serves every client image through the `ImageAssets` interface. The **Proxy** pattern lets the
implementation be replaced at client startup with `-Dgame.assets.proxy=<comma list>`: `virtual` (delayed creation:
decode each PNG on first use), `protection` (security: only well-formed catalog keys reach the loader) and `logging`
(added functionality: per-key request counts and timings printed at exit). The default `eager` mode decodes the whole
catalog at start, as before. Speed and memory results come from `scripts/benchmark-asset-proxy.sh`
(`asset-proxy-stats.csv`). See [Proxy and image assets](docs/proxy-assets.md) for roles, switching examples and the
results table, and [the class diagram](docs/uml/asset-proxy-classes.html).
