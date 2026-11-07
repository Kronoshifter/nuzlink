# Spec Delta

## Purpose

Defines the app's relational store contract: the frozen v1 schema for playthroughs, players, captures, rules, the append-only event journal, and soul-link anchor tables — including every invariant that later milestones (rules, timeline, soul link, sharing) build on.

## ADDED Requirements

### Requirement: v1 schema is frozen as specified
The database v1 SHALL contain exactly the **playthrough** tables `Playthrough`, `Player`, `Capture`, `Rule`, `Event`, `RouteSlot`, `PartnerLink` with the column names, types, and nullability of the frozen M0 schema, the index set defined in the design, and the foreign-key actions defined in the design (the four reference-cache tables — `version`, `location`, `pokemon`, `dex`, D5 — are registered in the same v1 database; this spec governs only the playthrough tables, so v1 is 7 playthrough + 4 reference-cache = 11 tables). The v1 schema export SHALL be committed to version control. There SHALL be no `soulLink` column on `Playthrough` and no fixed player-slot columns on any table.

#### Scenario: Schema export matches the frozen v1
- **WHEN** the database is built at version 1
- **THEN** the exported schema JSON for the database exists and its tables, columns, indexes, and foreign keys match the frozen M0 schema definition

#### Scenario: Additive-only evolution after freeze
- **WHEN** a later milestone needs a schema change
- **AND** the change is additive (new table, nullable column, new index, or new value in a text-stored enum)
- **THEN** it ships as a versioned auto-migration with a migration test, without altering existing columns' meaning

### Requirement: Soul-link status is derived from player count
A run's soul-link status SHALL be derived as "linked iff the run has at least two `Player` rows" and SHALL NOT be stored as a boolean column. The player count of a run SHALL be immutable after run creation in v1; the v1 interface SHALL cap runs at one or two players while the schema SHALL tolerate four.

#### Scenario: Solo run is not linked
- **WHEN** a run has exactly one player row
- **THEN** its derived soul-link status is "not linked"

#### Scenario: Two-player run is linked
- **WHEN** a run has two player rows
- **THEN** its derived soul-link status is "linked"

#### Scenario: No drift between stored state and derived status
- **WHEN** any read of a run's soul-link status occurs
- **THEN** the result equals the current player row count for that run, because the count itself is the status

### Requirement: Capture lifecycle has exactly three statuses
A capture's status SHALL be one of `ALIVE`, `BOXED`, `DEAD`, stored as text so new values need no migration. `DEAD` SHALL be terminal and SHALL carry a recorded death reason from a fixed enum set (plus optional free-form detail). Fainting SHALL be represented as a journal event that transitions a capture to `DEAD`, not as a status. Re-entry of a boxed capture into the party SHALL be expressible as a rule variant, not a default state-machine transition.

#### Scenario: Death is terminal with a reason
- **WHEN** a capture's status becomes `DEAD`
- **THEN** a death reason is recorded on the capture and no later event returns the capture to `ALIVE` or `BOXED`

#### Scenario: Faint recorded as event, not status
- **WHEN** a capture faints in battle
- **THEN** a journal event of the appropriate type is appended and the capture's stored status becomes `DEAD`

### Requirement: The event journal is append-only with first-class corrections
The journal SHALL be the system of record for history; current-state rows are the patch target. Original events SHALL never be deleted or rewritten when the correction affects status. A status-affecting correction SHALL be appended as a new journal entry referencing the event it corrects, and the current-state row (and any derived state) SHALL be patched in the same operation. Metadata corrections MAY edit the original event's payload in place because they drive no downstream state. No operation SHALL delete a journal row.

#### Scenario: Status correction appends and patches
- **WHEN** a recorded status change is corrected
- **THEN** a new journal entry is appended that references the original entry, and the capture's current status and any derived counts are updated accordingly

#### Scenario: Metadata correction edits in place
- **WHEN** a non-status metadata detail of an event is corrected
- **THEN** the original event row is updated in place and no new journal entry is required

#### Scenario: Journal rows are never deleted
- **WHEN** any correction or cleanup operation runs
- **THEN** no previously existing journal row is removed from the database

### Requirement: Journal sequence is gapless and unique per run
Each journal entry SHALL carry a sequence number that is unique per run and gapless over the run's history, allocated from the run's own sequence counter within the same write transaction as the insert. Reordering a run's entries SHALL renumber the run's sequence values and re-advance the run's counter in one atomic operation. Wall-clock timestamps SHALL be stored but SHALL NOT be the ordering key.

#### Scenario: Concurrent appends produce a gapless sequence
- **WHEN** journal entries are appended to a run
- **THEN** the run's entries occupy exactly the sequence range 1..N with no gaps, regardless of append order in time

#### Scenario: Reorder preserves the invariant
- **WHEN** entries of a run are reordered
- **THEN** after the operation, the run's entries are again exactly 1..N with no gaps and the counter equals N+1

### Requirement: Solo runs never touch soul-link tables
A run with one player SHALL produce no `RouteSlot` or `PartnerLink` rows; these tables SHALL be reachable only for runs with two or more players. Link membership SHALL be derived: the members of a link at a run and route are the non-null capture references of that run's slot rows at that route. A run SHALL have at most one slot row per (route, player position) and at most one link per route.

#### Scenario: Solo run graph has no link rows
- **WHEN** a run has exactly one player
- **THEN** zero slot and link rows exist for that run

#### Scenario: Link membership is derived
- **WHEN** two players both hold a capture at the same route of a linked run
- **THEN** the link for that run and route is derived as the group of those two captures without any stored membership column

### Requirement: Database schema export and migration tests are mandatory
The database SHALL export its schema on every build, and every migration from v1 onward SHALL ship with a test that applies the migration to a v1 database fixture and asserts schema and data survival.

#### Scenario: v1 export is present
- **WHEN** the project is built
- **THEN** a schema export file for database version 1 exists in the schema directory

#### Scenario: Migration test applies against the real v1
- **WHEN** a future migration is introduced
- **THEN** its test builds from the committed v1 schema export, applies the migration, and asserts both the new schema and the survival of pre-existing data
