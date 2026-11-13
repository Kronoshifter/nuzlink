# Proposal

## Why

The app is still the Android Studio template — no database, no dependency graph, no navigation, no Pokémon data — so nothing downstream (M1 run tracking, M2 rules, M3 timeline, M4 Soul Link) can be built. This change creates the entire foundation in one milestone, gated on the **Room v1 schema**, which the epic declares the roadmap's critical gate: a column added later costs a migration + fixture, while a column that is never read costs a byte, so v1 is designed generously and frozen after this review.

## What Changes

- **Room v1 relational database** (`androidx.room3` 3.0.3, KSP, sqlite-async driver): 7 playthrough tables — `Playthrough`, `Player`, `Capture`, `Rule`, `Event`, `RouteSlot`, `PartnerLink` — with the exact column set, index set, and FK-action set from the reviewed M0 speculation (rev 2), plus the 3 reference-cache tables (`version`, `location`, `pokemon`, D5) = 10 tables at M0 done, schema JSON exported to `app/schemas/`.
  - Soul-link status is **derived, not stored**: `isSoulLink ⇔ COUNT(Player) ≥ 2`; there is no `soulLink` column.
  - 4-player-ready shape: `RouteSlot` is one row per `(playthroughId, route, playerSortOrder)`; `PartnerLink` is a group link keyed `UNIQUE(playthroughId, route)` whose membership is **derived** from non-null `RouteSlot.captureId` values. No fixed slot columns anywhere.
  - Append-only `Event` journal: gapless per-playthrough `seq` from a `Playthrough.nextEventSeq` allocator, `correctsEventId` correction pointer (`NO ACTION`), and a `nextEventSeq`/reorder renumbering invariant (all inside SQLite write transactions).
  - Exactly 3 capture statuses (`ALIVE` / `BOXED` / `DEAD`); death is terminal with a recorded reason; fainting is an event, not a status.
- **Koin 4 bootstrap**: new `Application` subclass owning `startKoin`; flat DSL modules (the D2 set: `databaseModule`, `apiModule`, `dispatcherModule`, `dataModule`, `navigationModule`); package layout convention `ui → domain ← data` established.
- **Nav3 app shell**: top-level `navigation` package — `Route.kt` (`@Serializable sealed interface Route : NavKey` with the nested `Home` root), `NuzlinkNavigation.kt` (composable owning `rememberNavBackStack(Route.Home)`, the single-pane scene strategy, and the `entryProvider` table), `HomeScreen.kt` (placeholder root); M0 screens receive nothing by constructor; `MainActivity` switched from the template screen to the shell. (Re-landed 2026-11-12 — user override of the first, single-file `ui/shell` landing; modularization is NOT M0.)
- **Species reference** (offline-capable): cache-first lookup (Room-backed curated `DatabaseCache` partition, 24-hour TTL → live `PokeApi` via pokekotlin → degraded name-only, never a crash); pokekotlin types confined to the data-layer repo impls and the shared `ext/` pokekotlin helpers (`data/<family>/*RepositoryImpl` + `ext/`) — the only `app/src/main` files importing `co.pokeapi.pokekotlin` (per D5) — the pokemon path behind the `PokemonRepository` interface in `data/species`.
- **API-sourced + cached reference data — three endpoint families** (scope widened from Gen-1-only to generation-agnostic): `pokemon`, `version`, `location` — each with a `domain/<family>` record, a never-throw `Flow<NetworkStatus<T>>` repository contract in `data/<family>/`, and a Room table in `AppDatabase` (`data.db.cache`, 24-hour TTL, observe-based reactive reads) (D5). Version list warmed at startup; locations + pokemon resolved on version selection (the pokemon bulk partition — which consumes the version group's pokedex entries inline — replaces the file-era per-id capture-time fetch). Display names are English (`names[en]`, slug fallback); fan-out capped (`Semaphore(8)`); one `dataModule`; no bundled or authored data.
- **Test foundation**: dead JUnit4 `ExampleUnitTest` removed; Kotest-only idiom in `src/test`; a Kotest journal-invariant suite proving the append-only/correction/sequence/solo-run invariants; v1 schema verified by an on-device `room3-testing` test (androidTest).
- **Detekt convention gates**: `ForbiddenImport` enabled for `domain/` purity (landed m0.3 — `PlatformImportRestriction` does not exist in detekt 2.0.0-alpha.6); DSL-module decision recorded (no annotation modules → no `AnnotationProcessorNotConfigured` churn).

## Capabilities

### New Capabilities

- `persistence`: Room v1 schema contract (7 playthrough tables + 3 reference-cache tables = 10, columns, indexes, FK actions), journal sequence + correction invariants, derived soul-link status, solo-run invariant, schema export + migration policy.
- `app-shell`: Koin 4 bootstrap via `Application`, Koin module layout, `ui → domain ← data` package convention, Nav3 shell — top-level `navigation` package, serializable `Route` keys, single-pane scene strategy, all navigation state owned by `NuzlinkNavigation` (screens receive nothing in M0).
- `species-reference`: cache-first species lookup with offline degradation; pokekotlin isolation; curated cache record; never-crash sprite/lookup posture.
- `reference-data`: three endpoint families (pokemon / version / location), each PokeAPI-sourced and Room-cached in `AppDatabase` (one table per family, D5); shared `DatabaseCache<Domain, Entity>` contract (24-hour TTL, observe-based reads — no synchronous `get`), never-throw `Flow<NetworkStatus<T>>` contracts, English display-name rule, `Semaphore(8)` fan-out cap, startup-vs-selection load timing; id-identity rule (National Dex id shared with `Capture.pokemonId`).

### Modified Capabilities

(None — no prior specs exist; `openspec/specs/` is empty.)

## Impact

- **New**: `NuzlinkApp` (Application), `domain/{model,event,species,version,location}`, `data/{AbstractRepository.kt,DatabaseCache.kt,db,species,version,location}` (the `data/db/cache/{entity,dao}` reference-cache tables — `version`, `location`, `pokemon` — register in `AppDatabase` alongside the 7 playthrough tables), `network/NetworkStatus.kt`, `di/{ApiModule,DispatcherModule,DatabaseModule,DataModule,NavigationModule}.kt`, `navigation/` (top-level package: `Route.kt`, `NuzlinkNavigation.kt`, `HomeScreen.kt`); `app/schemas/com.kronos.nuzlink.db.AppDatabase/1.json`. (No bundled asset files — reference data is fetched + cached at runtime in the `AppDatabase` reference tables.)
- **Modified**: `app/build.gradle.kts` / `gradle/libs.versions.toml` (`pokekotlin` + `kotlinx-serialization` already present; no JVM SQLite driver — Room behavior is on-device, D7), `AndroidManifest.xml` (Application class), `MainActivity.kt` (template screen → shell), `detekt.yml` (domain-purity gate), deletion of `src/test/.../ExampleUnitTest.kt`.
- **Unproven surfaces (carried from speculation)**: pokekotlin `3.0.0-pre4` model churn (RC-3 — bounded by `PokemonRepositoryImpl` isolation). The RC-2 `adaptive-navigation3 1.4.0-alpha03` (catalog `nav3-material3-adaptive`) is no longer an app surface — the re-landed shell (2026-11-12) uses navigation3-ui's `SinglePaneSceneStrategy` and nothing consumes the adaptive artifact; the orphaned catalog dependency stays in the build (the bead forbade build changes) and its removal is deferred, not an M0 task. Reference data (pokemon partition + location name set) is likewise runtime-fetched and cached (D5); every live path goes through the injected `PokeApi`.
