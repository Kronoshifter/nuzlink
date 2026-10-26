# Proposal

## Why

The app is still the Android Studio template — no database, no dependency graph, no navigation, no Pokémon data — so nothing downstream (M1 run tracking, M2 rules, M3 timeline, M4 Soul Link) can be built. This change creates the entire foundation in one milestone, gated on the **Room v1 schema**, which the epic declares the roadmap's critical gate: a column added later costs a migration + fixture, while a column that is never read costs a byte, so v1 is designed generously and frozen after this review.

## What Changes

- **Room v1 relational database** (`androidx.room3` 3.0.3, KSP, sqlite-async driver): 7 tables — `Playthrough`, `Player`, `Capture`, `Rule`, `Event`, `RouteSlot`, `PartnerLink` — with the exact column set, index set, and FK-action set from the reviewed M0 speculation (rev 2), schema JSON exported to `app/schemas/`.
  - Soul-link status is **derived, not stored**: `isSoulLink ⇔ COUNT(Player) ≥ 2`; there is no `soulLink` column.
  - 4-player-ready shape: `RouteSlot` is one row per `(playthroughId, route, playerSortOrder)`; `PartnerLink` is a group link keyed `UNIQUE(playthroughId, route)` whose membership is **derived** from non-null `RouteSlot.captureId` values. No fixed slot columns anywhere.
  - Append-only `Event` journal: gapless per-playthrough `seq` from a `Playthrough.nextEventSeq` allocator, `correctsEventId` correction pointer (`NO ACTION`), and a `nextEventSeq`/reorder renumbering invariant (all inside SQLite write transactions).
  - Exactly 3 capture statuses (`ALIVE` / `BOXED` / `DEAD`); death is terminal with a recorded reason; fainting is an event, not a status.
- **Koin 4 bootstrap**: new `Application` subclass owning `startKoin`; flat DSL modules (db, species, reference, navigation); package layout convention `ui → domain ← data` established.
- **Nav3 app shell**: single `ui/shell` file owning back stack + `entryProvider` + adaptive scene strategies; `@Serializable` route key objects; `MainActivity` switched from the template screen to the shell.
- **Species reference** (offline-capable): cache-first lookup (file-backed curated cache → live `PokeApi` via pokekotlin → degraded name-only, never a crash); pokekotlin types confined to the data-layer `SpeciesRepositoryImpl` — the only `app/src/main` file importing `co.pokeapi.pokekotlin` — behind the domain `SpeciesRepository` interface.
- **API-sourced + cached reference data**: Kanto Gen-1 dex list (id + name, `GET /generation/1/pokemon-dex`) + Kanto location name set (`GET /location`, filtered to Kanto Gen-1), fetched from PokeAPI at runtime and cached to `noBackupFilesDir` (single `National Dex` id identity space), eagerly fetched at startup, held as per-region Koin `single`s; no bundled or authored data.
- **Test foundation**: dead JUnit4 `ExampleUnitTest` removed; Kotest-only idiom in `src/test`; a Kotest journal-invariant suite proving the append-only/correction/sequence/solo-run invariants; v1 schema verified by an on-device `room3-testing` test (androidTest).
- **Detekt convention gates**: `ForbiddenImport` enabled for `domain/` purity (landed m0.3 — `PlatformImportRestriction` does not exist in detekt 2.0.0-alpha.6); DSL-module decision recorded (no annotation modules → no `AnnotationProcessorNotConfigured` churn).

## Capabilities

### New Capabilities

- `persistence`: Room v1 schema contract (7 tables, columns, indexes, FK actions), journal sequence + correction invariants, derived soul-link status, solo-run invariant, schema export + migration policy.
- `app-shell`: Koin 4 bootstrap via `Application`, Koin module layout, `ui → domain ← data` package convention, Nav3 shell with serializable routes and single-file navigation ownership.
- `species-reference`: cache-first species lookup with offline degradation; pokekotlin isolation; curated cache record; never-crash sprite/lookup posture.
- `reference-data`: per-region dex lists (id+name) and location name sets fetched from PokeAPI and cached to `noBackupFilesDir`; fetch+cache loader contract (eager startup fetch, Koin `single` per region); id-identity rule (National Dex id shared with `Capture.speciesId`).

### Modified Capabilities

(None — no prior specs exist; `openspec/specs/` is empty.)

## Impact

- **New**: `NuzlinkApp` (Application), `domain/{model,event}`, `data/{db,species,reference}`, `di/`, `ui/shell/`; `app/schemas/com.kronos.nuzlink.db.AppDatabase/1.json`. (No bundled asset files — reference data is fetched + cached at runtime under `noBackupFilesDir`.)
- **Modified**: `app/build.gradle.kts` / `gradle/libs.versions.toml` (test-only JVM SQLite driver deps for the Kotest suite; `pokekotlin` + `kotlinx-serialization` already present), `AndroidManifest.xml` (Application class), `MainActivity.kt` (template screen → shell), `detekt.yml` (domain-purity gate), deletion of `src/test/.../ExampleUnitTest.kt`.
- **Unproven surfaces (carried from speculation)**: `adaptive-navigation3 1.4.0-alpha03` (RC-2 — bounded by single-file shell) and pokekotlin `3.0.0-pre4` model churn (RC-3 — bounded by `SpeciesRepositoryImpl` isolation). Reference data (dex list + location name set) is likewise runtime-fetched and cached (D5); every live path goes through the injected `PokeApi`.
