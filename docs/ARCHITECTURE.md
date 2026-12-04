# Architecture decisions

## 1. Keep combat independent of JavaFX and SQLite

The Maven reactor defines four build modules. The domain uses the Java standard library alone. The application depends on the domain and declares interfaces for creature and route catalogs and saved progress. Infrastructure implements the interfaces. JavaFX constructs the adapters and calls the application. Maven build boundaries and ordinary Java packages support the ports-and-adapters design.

## 2. Compose moves and encapsulate team state

`Battle` owns the phase, active slot, and mutable combatant state. Commands enforce their legal phases. A combatant combines a creature with encounter HP and temporary shield and boost values. Immutable `DiscHealth` snapshots carry HP between stages. A knockout sends in the first standing reserve; when none remain the battle ends. Quick Battle uses the same rules with a team of one.

Move effects are explicit catalog values. A combatant consumes a boost when attacking, consumes a shield when hit, and limits healing to its maximum HP. An interrupt cancels a pending charge when it deals damage. Shield breaking removes protection before the hit. A creature with a charged move telegraphs it once when it first survives at or below half HP. It then fires on the following attack resolution if the boss survives and the charge is still active.

## 3. Put expedition progression in the application layer

`Expedition` tracks the current route and stage, captures, and the terminal result. A captured or escaped wild creature counts as a cleared stage. The route ends when the team falls or clears the final stage. `Game` validates starting teams and route unlocks, then starts each battle with the team's carried HP. The first interlude chooses the regular pool with a partial team heal or a separate detour pool. The application evaluates the collection challenges against the terminal team snapshot. Borrowed discs are selected through the expedition roster and only captures add to ownership.

## 4. Commit a stage result and any terminal run atomically

SQLite stores profiles, inventory, an encounter ledger, expedition results, and challenge titles. After a cleared nonfinal stage it stores a checkpoint with the team order, HP, active slot, stage cursor and capture count. The checkpoint, encounter and inventory changes share a transaction. The terminal stage deletes the checkpoint and commits the final result and any earned titles. Encounter UUIDs make save retries idempotent. A checkpoint can be replaced only by a result for the matching run and stage, protecting the save from a stale second session. The battle in progress lives in memory and resumes from the previous saved stage boundary.

Startup adds checkpoint, checkpoint-disc and challenge tables to older saves. The field guide reads distinct wild creatures from the encounter ledger, including earlier versions' records. The highest capture count among successful runs determines a route's best medal and clearing the preceding route unlocks the next one.

## 5. Keep encounter data reviewable and tests deterministic

Pipe-delimited catalogs define creature stats, move effect parameters and route encounter pools. The adapter validates IDs, route shape, and existing creature references when loading. The route order gives the unlock sequence. Drafting a team, state transitions, chance calculations, and rewards live in Java code.

The JavaFX timeline highlights roulette slots and passes the selected result to the application. The domain computes damage and capture outcomes. Both catalogs and combat receive a standard `RandomGenerator`, so tests can supply exact draws without a UI or real clock.

## 6. Play the resolved turn as ordered visual actions

The battle view includes immutable action data for attacks, status changes, boss charges, reserve swaps, and captures. The JavaFX canvas draws original creatures and animates that sequence using the damage and effects resolved by the domain. The animation adapter temporarily replaces battle inputs with a skip control and renders the next phase once playback ends or is skipped. A finished battle is saved before the result animation begins.
