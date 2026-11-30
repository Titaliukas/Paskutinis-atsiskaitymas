# Mediator and multiplayer lobbies

Players connect to browse waiting rooms with space, create a room, or join by code. Each room holds one host
and up to three guests. The host chooses Combat or Training at creation. The browser and room header show the
arena. Players choose their builds after admission. The host can copy the room code during
selection or while waiting, and can start once every member has confirmed. The waiting room shows portraits,
nicknames, Host/You indicators, and which members are still choosing.

## Pattern participants

| Role | Implementation | Responsibility |
| --- | --- | --- |
| Mediator | `LobbyMediator` | Create, join, start, input, departure and shutdown contract |
| Concrete mediator | `ServerLobbyMediator` | Registry, membership, host permissions, admission state and scoped delivery |
| Colleague | `ConnectionSession` | One participant's transport identity and outbound message sink; no peer references |
| Transport adapter | `MessageRouter` | Converts decoded requests into mediator operations for the sending participant |
| Game owner | `GameRuntime` | Per-lobby bounded command queue, single-owner world and snapshot cadence |

```mermaid
classDiagram
    class LobbyMediator {
        <<interface>>
        +create(participant, request)
        +join(participant, request)
        +list(participant, request)
        +select(participant, request)
        +leave(participant)
        +start(participant)
        +input(participant, input)
        +disconnected(participant)
        +close()
    }
    class ServerLobbyMediator
    class ConnectionSession {
        +send(message)
    }
    class MessageRouter
    class GameWebSocketServer
    class GameRuntime
    class GameClientFacade
    class ConnectionWindow
    class LobbyPanel
    LobbyMediator <|.. ServerLobbyMediator
    GameWebSocketServer *-- ServerLobbyMediator
    GameWebSocketServer *-- ConnectionSession : connections
    MessageRouter --> LobbyMediator : submits participant requests
    MessageRouter ..> ConnectionSession : identifies sender
    ServerLobbyMediator o-- ConnectionSession : coordinates members
    ServerLobbyMediator *-- GameRuntime : one per started lobby
    ConnectionWindow *-- GameClientFacade
    ConnectionWindow *-- LobbyPanel
    GameClientFacade ..> MessageRouter : JSON over WebSocket
```

Participants never call other participants. For example, a guest's join is decoded by `MessageRouter` and
submitted to the mediator. The mediator validates membership, reserves a lobby slot, sends `WELCOME` to the
new colleague, and distributes `LOBBY_STATE` to that lobby's colleagues. Host start and departure use the same
coordination point. This server mediator complements the existing client Facade and event Observer patterns.

## Lifecycle and wire flow

1. `LIST_LOBBIES {afterCode, arenaType, freeSlots}` returns up to 24 waiting rooms with space.
   `arenaType` and `freeSlots` are optional, and `freeSlots` matches an exact count from 1 to 3.
   A null cursor starts at the first page. The last returned room code is the exclusive cursor for the next page.
2. `CREATE_LOBBY {nickname, arenaType}` selects the room's arena and reserves the host slot.
   `JOIN_LOBBY {code, nickname}` reserves a guest slot in that room. The server sends `WELCOME` followed by
   `LOBBY_STATE`, including the arena. The member's character is null until confirmed.
3. `SELECT_CHARACTER {character, stats}` validates and records the build. The next `LOBBY_STATE` with the
   member's character acknowledges confirmation and clears the client's undo history.
4. `START_GAME` checks host identity and confirmation for every current member. Combat requires at least two
   confirmed players. Training can start with one. The mediator locks admission,
   queues the joins, publishes `RUNNING`, and starts the room's game loop.
5. Gameplay commands, snapshots, and events stay within the room's runtime. Each runtime uses its own world,
   built from the arena selected when the room was created.
6. `LEAVE_LOBBY` frees a guest slot and acknowledges departure with `LOBBY_CLOSED`. The host leaving
   or disconnecting closes the room for all. Connected clients return to the browser on the same socket.

`JoinableLobbyIterator` walks the mediator's code-ordered rooms while the list request holds the monitor.
It caches the next matching room and looks ahead after a full page to set `hasMore`. The server sends the
complete page in one response. The Swing browser reveals its rows on the EDT and uses the full page for navigation.

A shared mediator monitor orders admission, start, departure, and broadcast decisions. No world entity is mutated
in WebSocket callbacks. Game initialization also occurs on the runtime's owner thread. Cleanup runs on a separate
worker outside the mediator monitor, avoiding joins against a loop that may be publishing. Server shutdown closes
all lobbies and waits for cleanup completion. Each runtime retains the existing bounded 512-command queue,
128-command tick budget, 60 Hz simulation, and 20 Hz snapshots.

Admission errors include `LOBBY_NOT_FOUND`, `LOBBY_FULL`, `LOBBY_STARTED`, and `ALREADY_CONNECTED`.
Unauthorized start returns `HOST_REQUIRED`, and an unfinished roster returns `CHARACTERS_PENDING`.
Starting solo Combat returns `COMBAT_REQUIRES_TWO_PLAYERS`.
Invalid builds return `INVALID_STATS`. Early input returns `GAME_NOT_STARTED`. Players stay connected
when the server rejects a room request. Deploy the updated client and server together because the room
protocol changed. Nicknames and lobby codes are display and routing identifiers.

## Verification

Run `./mvnw -B -ntp clean verify` (Windows: `.\mvnw.cmd -B -ntp clean verify`) on standalone Java 25.
Tests cover concurrent admission and start/join races, capacity and waiting-slot reuse, malformed DTOs, host-only
start, pre-start input, host departure in both phases, independent worlds/events, client EDT delivery and waiting
states, and worker shutdown. Existing movement/combat/build tests enter through explicit lobbies.

For a desktop check, connect two clients to one server. Create a room as the host, copy its code, and
join from the guest's room list. Confirm the host first and verify that Start stays disabled until the
guest confirms. Start the game, then leave as the host and verify both clients return to the browser.
