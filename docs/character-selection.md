# Character selection and stat builds

The Memento pattern belongs to the client. `CharacterSelectionPanel` displays portrait cards and sliders and
reports user requests to `ConnectionWindow`, which delegates to `GameClientFacade`. Before each change the facade
asks `CharacterSelection` (originator) to `save()` a memento and pushes it onto `SelectionHistory` (caretaker).
The panel never calls history directly. Local undo is available in the room’s picker. The server receives the build on confirmation. `GameClientFacadeDemo` is the second facade client, with its own selection,
history and connection; see the [runnable demonstration](../README.md#facade-demonstration-without-a-game-window).

```mermaid
classDiagram
    namespace Client {
        class CharacterSelectionPanel {
            -cards : Map
            -sliders : Map
            ~setSelectionListener(listener)
            ~setStatChangeListener(listener)
            ~setSelectedCharacter(character)
            ~setStats(allocation)
            +setEnabled(enabled)
        }
        class ConnectionWindow
        class GameClientFacade
        class GameClientFacadeDemo
        class AssetManager
        class CharacterSelection {
            <<originator>>
            -selectedCharacter : String
            -stats : StatAllocation
            ~select(character)
            ~changeStat(stat, value)
            ~save() SelectionMemento
            ~restore(memento)
        }
        class SelectionMemento {
            <<interface>>
        }
        class Snapshot["CharacterSelection.Snapshot"] {
            <<private nested>>
            -owner : CharacterSelection
            -character : String
            -stats : StatAllocation
        }
        class SelectionHistory {
            <<caretaker>>
            -mementos : Deque~SelectionMemento~
            ~push(memento)
            ~pop() SelectionMemento
            ~canUndo() boolean
            ~clear()
        }
        class ClientConnection
    }
    namespace Protocol {
        class SelectCharacter {
            +character : String
            +stats : StatAllocation
        }
        class StatAllocation {
            +healthPercent : int
            +speedPercent : int
            +jumpHeightPercent : int
        }
        class PlayerSnapshot {
            +health : int
            +maxHealth : int
        }
    }
    namespace Server {
        class MessageRouter
        class ServerLobbyMediator
        class SnapshotMapper
    }
    namespace Application {
        class JoinPlayerCommand
        class MatchController
    }
    namespace Domain {
        class CharacterBuild {
            +healthPercent : int
            +speedPercent : int
            +jumpHeightPercent : int
        }
        class GameCharacter
        class GameSession
        class GameCharacterState {
            +health : int
            +maxHealth : int
        }
    }

    ConnectionWindow *-- CharacterSelectionPanel
    ConnectionWindow *-- GameClientFacade
    GameClientFacadeDemo ..> GameClientFacade
    GameClientFacade *-- CharacterSelection
    GameClientFacade *-- SelectionHistory
    GameClientFacade *-- ClientConnection
    CharacterSelectionPanel ..> ConnectionWindow : selection callbacks
    CharacterSelectionPanel ..> AssetManager : cached portraits
    CharacterSelection +-- Snapshot : private
    Snapshot ..|> SelectionMemento
    CharacterSelection ..> SelectionMemento : save and restore
    SelectionHistory o-- SelectionMemento : saved states in stack
    CharacterSelection --> StatAllocation
    GameClientFacade --> ClientConnection : final choice on confirmation
    ClientConnection ..> SelectCharacter : sends JSON
    SelectCharacter *-- StatAllocation
    MessageRouter ..> SelectCharacter : receives JSON
    MessageRouter --> ServerLobbyMediator : delegates admission
    ServerLobbyMediator ..> CharacterBuild : validates character confirmation
    ServerLobbyMediator ..> JoinPlayerCommand : queues roster when host starts
    JoinPlayerCommand --> CharacterBuild
    MatchController ..> JoinPlayerCommand : handles in game loop
    MatchController --> GameSession : applies join
    GameSession *-- GameCharacter
    GameCharacter *-- CharacterBuild : permanent build
    GameCharacter ..> GameCharacterState : detached state
    SnapshotMapper ..> GameSession : reads snapshots
    SnapshotMapper ..> GameCharacterState : maps
    SnapshotMapper ..> PlayerSnapshot : actual maximum health
```

## Undo and lifecycle

- A stat drag previews values, then saves one memento on release. Keyboard changes also save mementos.
  Unchanged values and repeated clicks on the selected character save none. A memento is pushed only after the
  change succeeds, so invalid input never enters history.
- Each memento holds the complete immutable state before the change. A character switch resets allocations to
  100/100/100; undo restores the previous character together with its customized values.
- Mementos are secure: `SelectionMemento` declares no operations, and the state lives in the private nested
  `CharacterSelection.Snapshot` with private fields. Only the originator can read it, and `restore()` rejects
  mementos created by another `CharacterSelection` or forged implementations.
- History restores mementos in reverse order. Empty undo does nothing; clearing history leaves selection intact.
  Programmatic card and slider synchronization emits no callbacks.
- After admission, players can edit until they confirm their build. Server acceptance clears undo history
  and keeps the build as the new baseline. Failure or cancellation preserves edits and undo history.
- Leaving or host departure returns to the browser. The host can start when everyone has confirmed.
  See [Mediator and lobbies](mediator-lobbies.md).

## Budget and server boundary

Each stat is 50–150% in steps of 5; their total cannot exceed 300. Lower a stat to free points for another;
unused points are permitted. The panel clamps increases and shows the remaining points.

`SELECT_CHARACTER.stats` requires `healthPercent`, `speedPercent`, and `jumpHeightPercent`.
The protocol checks the complete integer shape, while the domain owns budget and range validation. The server
rejects invalid builds with `INVALID_STATS` and lets the player retry in their reserved slot. The client cannot supply
absolute health, velocity, or positions.

The game loop applies the validated build. Maximum health and speed scale directly; jump velocity scales by
the square root of the jump-height percentage. Temporary decorators multiply these permanent settings.
Respawn retains the build, restores its full health, and clears temporary effects. All characters currently share
the same three base defaults; their attack loadouts remain separate.
