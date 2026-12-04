# UML diagrams

## Battle state machine

```mermaid
stateDiagram-v2
    [*] --> CHOOSE_MOVE
    CHOOSE_MOVE --> CHOOSE_MOVE: switchDisc
    CHOOSE_MOVE --> ATTACK_ROULETTE: chooseMove
    ATTACK_ROULETTE --> CHOOSE_MOVE: strike / wild and at least one team disc survive
    ATTACK_ROULETTE --> CAPTURE_ROULETTE: strike / wild reaches zero HP
    ATTACK_ROULETTE --> FINISHED: strike / no team discs remain
    CAPTURE_ROULETTE --> FINISHED: capture / caught or escaped
    FINISHED --> [*]
```

## Expedition state machine

```mermaid
stateDiagram-v2
    [*] --> Loadout
    Loadout --> StageActive: start with three discs
    StageActive --> Interlude: save checkpoint before final stage
    Interlude --> Suspended: suspend or close game
    Suspended --> Interlude: resume saved checkpoint
    Interlude --> StageActive: choose rest or detour after stage one
    Interlude --> StageActive: continue to finale after stage two
    StageActive --> Cleared: save victory at final stage
    StageActive --> Defeated: save team defeat at any stage
    Cleared --> [*]
    Defeated --> [*]
```

## Class relationships

```mermaid
classDiagram
    class Game {
        +start(disc)
        +startExpedition(route, discs)
        +nextStage()
        +saveResult()
    }
    class Battle {
        -Phase phase
        -int active
        +switchDisc(index)
        +view()
    }
    class Expedition {
        -Route route
        -int stage
        -int captures
        +view()
    }
    class Catalog {
        <<interface>>
        +creatures()
        +routes()
        +encounter(random)
    }
    class ProgressStore {
        <<interface>>
        +open(player, starter)
        +record(player, encounter, outcome, wild, run)
    }
    ArcadeApp --> Game : calls
    Game *-- Battle : active encounter
    Game *-- Expedition : optional active run
    Game --> Catalog : loads content
    Game --> ProgressStore : stores results
    Catalog <|.. FileCatalog
    ProgressStore <|.. SqliteProgress
    Battle *-- Combatant : team and wild
    Combatant --> Creature
    Creature *-- Move
    Move --> Element
    Move --> Effect
```
