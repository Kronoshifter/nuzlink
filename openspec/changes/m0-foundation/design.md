# Design

## Context

The repo is the Android Studio template: `MainActivity` renders the template screen; there is no `Application` class, no DI graph, no database, no navigation, no reference data. The build is already fully wired — `room3` plugin with `room3 { schemaDirectory("$projectDir/schemas") }` (export on by default), Koin compiler plugin, Nav3 + Koin + pokekotlin + kotlinx-serialization + Kotest in `gradle/libs.versions.toml`. Sources live in `app/src/main/java/` per repo convention.

Source of truth for all scope, schema, and decision rationale: `openspec/speculation.md` (rev 2, human-approved). This document formalizes its judgment calls into buildable contracts and makes the decisions it explicitly deferred to design.md (module style, domain-purity gate, DAO surface, seed event vocabulary, pokemon-cache shape, shell internals).

Pinned stack (do not revisit): Room **3** = `androidx.room3:room3-*:3.0.3`, KSP-only, **all DAO functions `suspend`** unless reactive, `SQLiteDriver` required (catalog ships `androidx.sqlite:sqlite-async` 2.7.1), `runInTransaction` → `withWriteTransaction`, `@TypeConverter` → `@ColumnTypeConverter`, `exportSchema` true by default. Koin **4.2.2** (bom) + compiler plugin 1.2.1. Nav3 **1.2.0** + `adaptive-navigation3 1.4.0-alpha03`. pokekotlin **3.0.0-pre4** (pre-release — isolate). Kotest **6.2.6** on JUnit platform.

## Goals / Non-Goals

**Goals:**
- Freeze and implement the Room v1 schema exactly as reviewed (the milestone gate).
- Establish the dependency graph, package convention, and navigation skeleton that M1–M5 inherit.
- Make the journal invariants *behaviorally testable in M0* (on-device JUnit4 suite, D7), not just schema-shaped.
- Ship three reference endpoint families (PokeAPI-sourced, Room-cached — one table per family in `AppDatabase`, D4/D5) + a working offline-first species reference path.

**Non-Goals:**
- No M1+ features: no run/capture UI screens (the shell renders a placeholder root), no rules engine, no timeline UI, no Soul Link propagation, no export/import.
- No sprite *display* (the cache stores sprite URLs only; the app-wide Coil `ImageLoader` is staged for M1, landed m0.12).
- No migrations beyond v1 (v1 is the first schema; the migration *mechanism* is proven, not exercised).
- No M1 usage of the three families: pokemon-partition-driven capture validity, region-scoped autocomplete UI — M1 builds on the D5 contracts.
- No cross-device sync, no multi-process, no file-based backup of the DB.

## Decisions

### D1 — Room v1 schema (FROZEN — the gate)

Seven **playthrough** tables, `AUTOINCREMENT` rowid PKs (spec Q1-A: single device, no id-merge need; M5 import re-ids); the three reference-cache tables (`version`, `location`, `pokemon`) ride alongside — `version` PK = the bare API id; `location` / `pokemon` PK = **composite** `(id, versionId)` / `(pokemonId, versionId)` (the same bare id is legitimately served under multiple `versionId`s — D4/D5). The v1 schema gate = 7 playthrough + 3 reference-cache tables. No `WITHOUT ROWID`. All FKs `ON DELETE CASCADE` **except** `Event.correctsEventId` and `PartnerLink.createdEventId` (`NO ACTION` — events are never deleted; the write path forbids it, enforced in code + the on-device invariant suite (D7)).

```
Playthrough(id, name, region, generation, startedAt, finishedAt?, nextEventSeq=1)
Player(id, playthroughId*, name, displayOrder, gameTitle)          * FK→Playthrough CASCADE
Capture(id, playthroughId*, playerId*, pokemonId, speciesName, level,
        location, status, deathReason?, deathReasonDetail?, recordedAt)
        * playthroughId FK→Playthrough CASCADE; playerId FK→Player CASCADE
Rule(id, playthroughId*, templateId, name, paramsJson, enforcement, displayOrder)
        * playthroughId FK→Playthrough CASCADE
Event(id, playthroughId*, seq, type, payloadJson, correctsEventId?, createdAt)
        * playthroughId FK→Playthrough CASCADE
        * correctsEventId FK→Event.id NO ACTION (NULL for originals)
RouteSlot(id, playthroughId*, route, order, playerSortOrder, captureId?)
        * playthroughId FK→Playthrough CASCADE
        * captureId FK→Capture.id CASCADE (NULL = that player missed at this route)
PartnerLink(id, playthroughId*, route, order, createdEventId?)
        * playthroughId FK→Playthrough CASCADE
        * createdEventId FK→Event.id NO ACTION (NULL until M4 sets it)
```

Column notes (types are SQLite storage types):
- `Playthrough.nextEventSeq` INTEGER NOT NULL DEFAULT 1 — per-run sequence allocator (D1.2).
- `Playthrough.finishedAt` — set when a run completes (M1); drives active-run queries.
- `Capture.status` TEXT, values `ALIVE | BOXED | DEAD` (Kotlin enum `CaptureStatus`; adding values later is code-only, no migration).
- `Capture.deathReason` TEXT NULL, Kotlin enum `DeathReason { BATTLE, LINK_FORCED, RELEASED, RULE_VIOLATION }`; NULL unless status is `DEAD`. Terminal state: no later event returns a dead capture to alive/boxed (behavioral, Kotest-enforced).
- `Capture.location` TEXT NOT NULL — free text; region-scoped autocomplete is M1 (from the cached location name set, D5).
- `Rule.paramsJson` — kotlinx-serialized document carrying a `"v"` field (v1 shape documented in the M2 proposal); `enforcement` TEXT, enum `RuleEnforcement { ENFORCE, ADVISE }`.
- `Event.type` TEXT — **domain-validated vocabulary, not a DB constraint** (spec Q3-A: journal stays forward-readable for M5 import). `Event.payloadJson` — per-type kotlinx-serialized document; carries entity refs (`captureId`, `playerId`, before/after values).
- `RouteSlot.playerSortOrder` — matches `Player.displayOrder`; deliberately no FK (a slot references a *position*, which survives the fixed-roster rule).
- `RouteSlot.order` / `PartnerLink.order` — position of the route within the run; same value across all slot rows at a route; denormalized onto the link for list queries.

**Index set (exact):**

| Table | Index | Uniqueness | Why |
|---|---|---|---|
| `Player` | (`playthroughId`, `displayOrder`) | UNIQUE | one player per slot |
| `Capture` | (`playthroughId`, `status`) | — | party/boxed/dead lists per run |
| `Capture` | (`playerId`, `pokemonId`) | — | dupe-rule LIVING_ONLY counts (M2/M3) |
| `Capture` | (`location`) | — | declared future query; cheap now |
| `Event` | (`playthroughId`, `seq`) | UNIQUE | the ordering invariant, enforced by SQLite |
| `Rule` | (`playthroughId`, `templateId`) | UNIQUE | one instance of a template per run |
| `RouteSlot` | (`playthroughId`, `route`, `playerSortOrder`) | UNIQUE | one slot per player per route |
| `RouteSlot` | (`captureId`) | — | capture → its slot row |
| `PartnerLink` | (`playthroughId`, `route`) | UNIQUE | one link per encountered route per run |

Deliberate omissions (flagged for Oracle sanity-check, not in the frozen set): no index on `Event.correctsEventId` (M3 original→correction adjacency; additive-only in v2 if needed), no FK from `Capture` to its creating `Event` (spec Q6-A), no `soulLink` column (rev 2), no `PartnerLinkMember` join table (membership derived from `RouteSlot`).

**Derived state (not columns):**
- `isSoulLink(playthroughId) = (SELECT COUNT(*) FROM Player WHERE playthroughId = ?) >= 2`.
- Partner-link membership at `(playthroughId, route)` = non-null `RouteSlot.captureId` values at that key.
- Player count is immutable after run creation — enforced in the domain layer, so the derived status can never flip mid-life. v1 UI caps 1–2 players; schema tolerates 4.

#### D1.1 Build-time check: `order` as a column name
`ORDER` is a SQLite keyword. SQLite's parser is permissive and Room emits column names unquoted in generated DDL, but this must be **verified by the KSP build** in the schema bead: if `order` fails to compile into DDL, the fallback is `@ColumnInfo(name = "\"order\"")`-style quoting or a rename to `ord` — a schema-visible decision, so it must surface at build time, not later.

#### D1.2 Sequence strategy (spec Q2-A, §2.4)
Allocator column `Playthrough.nextEventSeq`, advanced in the same write transaction as the event insert. Room 3 funnels writes through the sqlite-async single write lane, so write concurrency is a non-issue as long as every journal write goes through the single choke point (D8). Renumbering (M3 reorder) is a bulk `seq` rewrite + `nextEventSeq = max+1` in one transaction — supported by the schema now; the DAO shape (D1.3) exists for M3 to fill in.

#### D1.3 DAO surface (v1 projection — the schema is the contract, this is its projection)
All DAO functions `suspend`. A single `AppDatabase` (`@Database(entities = [7 playthrough + 3 reference-cache], version = 1)` — the reference-cache entities/DAOs register beside the playthrough ones (D4); `exportSchema` default-true; export lands in `app/schemas/` and is committed).

- `PlaythroughDao`: `insert`, `getById`, `listActive` (finishedAt IS NULL), `updateFinishedAt`, `updateNextEventSeq(playthroughId, next)` — the allocator update exists only to be called from inside the D8 transaction; never called directly by features (review-enforced convention — DAOs carry no `internal` visibility, landed m0.8).
- `PlayerDao`: `insert`, `delete`, `listByPlaythrough` (ordered by displayOrder), `countByPlaythrough`.
- `CaptureDao`: `insert`, `patchStatus(id, status, deathReason?, deathReasonDetail?)`, `getByPlaythroughAndStatus`, `getByPlayerAndPokemon` (dupe counts), `listByPlayer`, `listByLocation`, `getById`.
- `RuleDao`: `insert`, `listByPlaythrough` (ordered by displayOrder), `getByPlaythroughAndTemplate`.
- `EventDao`: `insert(seq, ...)`, `listByPlaythrough` (ordered by seq), `getById`, `updatePayloadInPlace(id, payloadJson)` (metadata corrections only), `renumberSeq(playthroughId, orderedIds)` — implemented two-phase in M0 (park rows at N+1..2N, then assign 1..N — a single-pass rewrite collides with UNIQUE(playthroughId, seq) on any non-identity ordering; allocator advance is the caller's step in the same outer write transaction); allocator updates stay in `PlaythroughDao.updateNextEventSeq`.
- `RouteSlotDao`: `upsertSlot` — `@Insert(onConflict = OnConflictStrategy.REPLACE)` on the natural key `playthroughId, route, playerSortOrder`: natural-key identity, last-write-wins, surrogate `id` deliberately unstable (callers pass `id = 0`; no incoming FKs in the frozen schema), landed m0.10, `listByPlaythrough` (ordered by order), `listByRoute`, `getByCaptureId`.
- `PartnerLinkDao`: `upsert` (on `playthroughId, route`), `listByPlaythrough` (ordered by order), `getByRoute`, `setCreatedEventId`.

**Implementation notes (landed state, m0.8–m0.10):**
- All DAOs are plain `interface`s with no `internal` members (single-module app — the `internal` approach above was dropped at m0.8). The choke-point rules ("no raw `EventDao.insert` outside the `JournalWriter` impl", "allocator update only inside the `JournalWriter` write transaction") are review-enforced conventions, not visibility.
- Package layout: entities in `data/db/entity/`, DAOs in `data/db/dao/`, `AppDatabase` + `Converters` at the `data/db/` root.
- `Flow<T>` query variants are added on demand beside their suspend twins (first batch lands with the M1 ViewModels), never bulk-added up front.
- `PartnerLinkDao.upsert` keeps `@Upsert` — deliberate M4 flag: Room 3's `@Upsert` generated code is a plain `INSERT` plus a primary-key-keyed `UPDATE` fallback, so a natural-key conflict with `id = 0` silently no-ops (the same trap m0.10 fixed on `RouteSlotDao` with `@Insert(onConflict = REPLACE)`).
- `JournalWriterImpl` lives at `data/db/` (not `dao/`); bound as the `JournalWriter` in `di/DatabaseModule.kt` (Koin `single<JournalWriterImpl>()`, m0.9) alongside the 7 DAO `factory` bindings.

The journal choke point (D8) composes `EventDao` + `CaptureDao` + allocator updates inside `AppDatabase.withWriteTransaction { ... }` — one write lane, one transaction, no partial states.

### D2 — Koin module structure: classic DSL (decision, spec §3.1 recommendation formalized)

**Decision: DSL modules** (`module { ... }` in a few files), **no annotation-based modules.**
- detekt-koin4-rules (58 active, Error severity) is tuned for DSL idioms; annotation modules would trigger the `AnnotationProcessorNotConfigured` informational report on every `@Module`/`@Single` unless `skipCheck: true` is flipped in `detekt.yml` — one config change to dodge a config change, and the DSL keeps the module graph visible in a handful of files (spec RC-5).
- `MixingDslAndAnnotations` / `MissingModuleAnnotation` gate is satisfied by picking one style.

Module inventory (flat, small, acyclic; `includes` for cohesion; one bootstrap list):
- `di/DatabaseModule.kt` → `databaseModule`: `AppDatabase` **eager** `single(createdAtStart)` (the DB is the one justified eager singleton — within the ≤10 `ExcessiveCreatedAtStart` budget), DAO `factory`/`single`s, `JournalWriter` (D8) impl, repository `factory`/`single`s; `includes(dispatcherModule)`.
- `di/ApiModule.kt` → `apiModule`: the `PokeApi` `single` (`PokeApi.Default`) — the sole networked client, shared process-wide.
- `di/DispatcherModule.kt` → `dispatcherModule`: the four `CoroutineDispatcher` qualifiers (`@MainDispatcher`, `@IoDispatcher`, `@DefaultDispatcher`, `@UnconfinedDispatcher`).
- `di/DataModule.kt` → `dataModule`: all three reference families (D5) — each family's cache `single` (built on `AppDatabase`'s cache DAOs — no filesystem paths) and repository `single` (bound to its impl); `includes(databaseModule, apiModule, dispatcherModule)`.
- `di/NavigationModule.kt` → `navigationModule`: **empty `module {}` seed** — binds nothing in M0; route-key providers and navigation composition land when navigation is modularized (a later milestone, explicitly NOT M0 — its KDoc says so).

Bootstrap: `NuzlinkApp : Application` (registered in `AndroidManifest` via `android:name`) owns `startKoin { androidContext(this); modules(databaseModule, dataModule, navigationModule) }`. `AndroidContextNotFromKoin` is satisfied by design (context enters the graph only through `startKoin`).

Binding conventions (recorded so M1+ contributors don't trip the 58 gates):
- `by inject()` only inside allowed supertypes (Activity/ViewModel); everything else **constructor injection** (`NoInjectDelegate`).
- Types named `*UseCase` / `*Command` / `*Handler` / `*Mapper` are `factory`, never `single` (`SingleForNonSharedDependency`). M0 defines none, but the convention is set now.
- No `get()`/`KoinApplication` access outside module definitions (`NoGetOutsideModuleDefinition`, `NoGlobalContextAccess`).
- Any test that `startKoin` must `stopKoin` in teardown (`MissingKoinStopInTest`).

### D3 — Package layout + domain-purity gate (decision: enable)

```
com.kronos.nuzlink
+-- NuzlinkApp.kt            // Application; startKoin
+-- MainActivity.kt          // → navigation.NuzlinkNavigation (template screen removed)
+-- di/                      // ApiModule.kt, DispatcherModule.kt, DatabaseModule.kt,
   // DataModule.kt, NavigationModule.kt
+-- domain/
|  +-- model/                // Playthrough, Player, Capture, Rule, Event, RouteSlot, PartnerLink;
|  |                         //   enums CaptureStatus, DeathReason, RuleEnforcement
|  +-- event/                // EventType vocabulary (D8), EventWriter contract, JournalWriter contract
|  +-- species/              // PokemonRef(pokemonId, versionId, speciesId, name, sprites) + PokemonSprites — domain-boundary types for the PokemonRepository contract (D4; `cachedAt` dropped — the timestamp lives in the entity)
|  +-- version/              // VersionRef (D5)
|  +-- location/             // LocationRef (D5)
+-- data/
   +-- DatabaseCache.kt      // shared DatabaseCache<Domain, Entity> contract — 24h TTL, observe-based reads, no synchronous get (D5)
   +-- AbstractRepository.kt // AbstractRepository<Domain, Entity, Cache : DatabaseCache<Domain, Entity>> mixin — secondary supertype of the three repository impls (primary supertype stays the repository interface); holds `cache`, `pokeApi`, `dispatcher` (D5)
   +-- db/                   // Room entities, DAOs, AppDatabase (7 playthrough + reference-cache tables), JournalWriter impl
|  +-- cache/{entity,dao}// version, location, pokemon cache entities + DAOs (D5)
   +-- species/              // PokemonRepository, PokemonRepositoryImpl, PokemonCache (D4/D5)
   +-- version/              // VersionRepository, VersionRepositoryImpl, VersionCache (D5)
   +-- location/             // LocationRepository, LocationRepositoryImpl, LocationCache (D5)
+-- navigation/               // Nav3 shell (D6): Route.kt, NuzlinkNavigation.kt, HomeScreen.kt
+-- network/
   +-- NetworkStatus.kt      // Loading / Success<T> / Failure (D5)
+-- ui/
   +-- theme/                // (exists)
```

Dependency direction `ui → domain ← data`; domain has **zero** `android.*`/`androidx.*` imports.

**Decision: enable the detekt domain-purity gate (landed m0.3 as `ForbiddenImport`).** Spec §3.3 left this to design.md: enable an import-restriction rule in `detekt.yml`, scoped so it reports on `app/src/main/java/**/domain/**` importing `android.`/`androidx.`. Rationale: single-module app — a stray platform import in `domain/` is otherwise invisible until it bites; the gate is the cheap insurance and makes the convention checkable rather than cultural. Landed form: `ForbiddenImport` — `PlatformImportRestriction` does not exist in detekt 2.0.0-alpha.6, so the design-time build-time check resolved to the available rule id; the deliberately-bad-import probe fired before the gate was relied on. Known limitation (accepted m0.3): `kotlinx.coroutines` (and other JVM libraries) transitively import `android.*`, so the domain package still cannot take coroutines — the gate enforces platform-SDK purity, not total platform independence.

### D4 — Species reference: Room-backed curated cache, version-scoped BULK (revised 2026-11-07; the file-era fork is superseded)

Spec §2.1 says reference data is *not* in the relational playthrough DB; §2.6 Option A allowed "a dedicated cache table **or file store**." **Decision (user-directed pivot, 2026-11-07): Room-backed `DatabaseCache`** — a `pokemon` table in `AppDatabase` (registered beside the playthrough entities; additive-only, D1), 24-hour TTL, observe-based reactive reads. The file-era "frozen at exactly 7 tables" argument is superseded by D1's re-stated gate (7 playthrough + reference-cache tables). The data remains *curated derived data* (PokeAPI-sourced) — a cleared or stale table only re-fetches.

- Entity `data/db/cache/entity/PokemonEntity.kt`: `@Entity(tableName = "pokemon")` data class — composite `primaryKeys = ["pokemonId", "versionId"]` (the same id is legitimately served under multiple `versionId`s), `speciesId: Int`, `name: String`, `front: String?`, `back: String?`, `timestamp: Long`.
- DAO `data/db/cache/dao/PokemonDao.kt` (the Location-family template, bulk-only — single-row upsert and single-row lookups are gone): `upsertPokemon(List<PokemonEntity>)` (bulk upsert — renamed from `upsertPokemons`), `getPokemonCount()`, `getOldestTimestamp(): Long?`, `clearAllPokemon()`, plus the version-partitioned quartet — `observePokemonByVersion(versionId)`, `getPokemonCountByVersion(versionId)`, `getOldestTimestampByVersion(versionId)`, `clearPokemonByVersion(versionId)`.
- Cache `PokemonCache : DatabaseCache<PokemonRef, PokemonEntity>`: `saveAll(items)` (upsert, `timestamp = now`), `streamByVersion(versionId)` observe flow — **no synchronous `get(key)` exists** (no single-row save/stream either) — plus `isEmpty()` / `isEmptyByVersion(versionId)`, `isExpiredByVersion(versionId)` (24h TTL vs `getOldestTimestampByVersion`), `clear()` / `clearByVersion(versionId)`; `toEntity()` / `toDomain()` mappings.
- `PokemonRef(pokemonId, speciesId, name, sprites)`: `cachedAt` is **dropped** from the domain record (user-confirmed — the timestamp lives only in the entity's `timestamp` column); `sprites` stays the typed `@Serializable PokemonSprites { front: String? = null, back: String? = null }` in `domain/species/PokemonRef.kt` — `front` = the API's `frontDefault`, `back` = `backDefault`, `null` = no image for that orientation — the few sprite URLs the UI will draw, no bitmaps, never the whole pokekotlin sprites model (RC-3 immunity to `-pre` model churn).
- Shape: a **version-scoped BULK** cache, two-member stream/sync, mirroring the Location family (user-confirmed). A separate "pokemon detail" family (moves/abilities) is **deferred, NOT built**.
- Read path (binding): **reactive `Flow` from the table (observe) → live `PokeApi` on sync miss/stale → degraded**. Sync success writes rows via `saveAll`; a stale cache ⇒ `clear()` + re-fetch.
- Degradation (never a crash): missing sprite URL → placeholder; empty/stale cache ⇒ re-fetch; live unreachable ⇒ capture still succeeds via the cached pokemon partition (D5; id + manual name entry when the cache is cold), and every `Capture` row's `speciesName` snapshot keeps existing data readable offline.
- Isolation (RC-3): only data-layer repo impls (`data/<family>/*RepositoryImpl`) import `co.pokeapi.pokekotlin`; `PokemonRepositoryImpl` is the sole implementor of the `PokemonRepository` contract, its live seam is an injected `PokeApi` (production binding: `PokeApi.Default`), and the PokeApi→`PokemonRef` mapping is private inside the impl; pokekotlin types never cross the boundary. `PokemonRef` uses the canonical National Dex id — same identity space as the (cached) pokemon partition and `Capture.pokemonId` (no mapping table, ever).
- No sprite *display* in M0 (URLs only). Staged for M1 (landed m0.12): the app-wide Coil 3 `ImageLoader` via `SingletonImageLoader.Factory` in `NuzlinkApp` and the `INTERNET` permission.

### D5 — Reference data: three endpoint families (pokemon, version, location) — API-sourced, Room-backed (pivot: bundling dropped; file era superseded 2026-11-07)

The pokemon family's packages remain `domain/species` / `data/species` (package rename deferred); all other identifiers — types, vals, methods, tables, module — use the pokemon name.

PokeAPI is the **sole authority** for all reference data; nothing is bundled or authored in the app. Three **endpoint families** each own a domain record, a repository contract, and a Room-backed `DatabaseCache` (one table per family in `AppDatabase`), co-located per family under `data/<family>/`, cached in the DB as derived, re-fetchable data. Scope widened from "Gen-1-only reference fetch" to generation-agnostic families: selection is keyed by **version** (VersionGroup is derived from Version), so the same families serve any generation.

**Family table (the contract):**

| Family | Domain record (`domain/<family>/`) | Contract (`data/<family>/<Family>Repository.kt`) | Cache (`data/<family>/<Family>Cache.kt`) | Table (`data.db.cache`) |
|---|---|---|---|---|
| pokemon | `PokemonRef(pokemonId, versionId, speciesId, name, sprites)` | `streamPokemonByVersion(versionId: Int): Flow<NetworkStatus<List<PokemonRef>>>` + `suspend syncPokemonByVersion(versionId: Int, forceRefresh: Boolean)` | `DatabaseCache<PokemonRef, PokemonEntity>` | `pokemon` (composite PK `pokemonId` + `versionId`) |
| version | `VersionRef(id: Int, name: String, versionGroupId: Int, generationId: Int)` | `streamVersions(): Flow<NetworkStatus<List<VersionRef>>>` + `suspend syncVersions(forceRefresh: Boolean)` | `DatabaseCache<VersionRef, VersionEntity>` | `version` (PK `id`) |
| location | `LocationRef(id: Int, versionId: Int, name: String)` | `streamAllLocationsByVersion(versionId: Int): Flow<NetworkStatus<List<LocationRef>>>` + `suspend syncLocationsByVersion(versionId: Int, forceRefresh: Boolean)` | `DatabaseCache<LocationRef, LocationEntity>` | `location` (composite PK `id` + `versionId`) |

All domain records are `@Serializable` data classes. All repository interfaces are **bare** (minimal doc; live in `data/<family>/`, NOT `domain/`) and **never throw**: impls are built as `flow { emit(NetworkStatus.Loading); …; emit(NetworkStatus.Success(v)) }.flowOn(dispatcher).catch { emit(NetworkStatus.Failure(it)) }`. **Two-member pattern per family:** `streamX…() = combine(cache.streamX…(), syncState)` — the reactive read is the observed cache flow (there is **no synchronous `get(key)`**; observe flows only) — and `syncX…(forceRefresh)` = `isEmpty()` / `isExpired()` check → `clear()` if stale → `Semaphore(8)` fan-out fetch → `saveAll` → emit `Success` / `Failure` to the family `syncState`. Cache write-back happens only on live success — never a tombstone. Caches implement `DatabaseCache<Domain, Entity>` (`data/DatabaseCache.kt`) — the interface members are exactly `isEmpty()` / `isNotEmpty() = !isEmpty()`, `clear()`, the mapping pair `toEntity()` / `toDomain()` (upsert writes `timestamp = now` on the entity), and the companion `CACHE_TIMEOUT_MILLIS` = `24.hours.inWholeMilliseconds`; each concrete cache **adds** its upsert + observe surface (`saveAll` + `streamAll()` for version, `saveAll` + `streamByVersion(versionId)` for location/pokemon) plus its TTL member (`isExpired()` for version — the 24h check vs `getOldestTimestamp()`; `isExpiredByVersion(versionId)` for location/pokemon — vs `getOldestTimestampByVersion`). Version-partitioned families (location, pokemon) additionally carry `isEmptyByVersion` and `clearByVersion`. All entities carry `timestamp: Long`; PKs: `VersionEntity` is `@PrimaryKey id: Int` (the bare API id); `LocationEntity` and `PokemonEntity` are composite — `primaryKeys = ["id", "versionId"]` / `["pokemonId", "versionId"]` (the same id is legitimately served under multiple `versionId`s, e.g. Kanto locations shared across games). **24-hour TTL, no eviction** — expiry clears the partition and re-fetchs. The file era is gone: `data/Cache.kt` (legacy file `Cache<T, K>` + `Path.readFileIfItExists` / `saveToFile` helpers) is **deleted** (the pokemon family — its last consumer — is off it); the `serializationModule` file is **deleted** — `di/SerializationModule.kt` was removed in the m0.15e DI consolidation and no shared `Json` single remains in the graph (`PokeApi.Default` builds its own `Json`).

**Display-name rule:** the version and location families' `*Ref.name` is the **English display name** — `names.firstOrNull { it.language.name == "en" }?.name`, slug (handle `name`) fallback (any future family that needs a display name follows the same rule). List endpoints carry slugs only, so wherever a display name is needed the family fetches the detail endpoint that carries `names[]` (versions use `getVersion`; locations use `getLocation`). The pokemon family is the exception: `PokemonRef.name` remains the API name **verbatim** (m0.12 behavior, kept verbatim by the ratified task 6.1 migration — no display-name resolution in M0), because `PokemonVariety` has no `names[]` field; the endpoint that DOES carry a species display name is `getPokemonSpecies` (`/pokemon-species`), out of M0 scope.

**Resolution chains** (pokekotlin `PokeApi.Default`, pinned `3.0.0-pre4` in libs.versions.toml — do NOT bump):
- **version:** `syncVersions` = paginate `getVersionList(0, 20)` (advance offset; until `next == null`, also stop if a page returns zero results) → bounded `getVersion(id)` per handle → `VersionRef(id, name = names[en] ?: slug, versionGroupId = versionGroup.id, generationId = versionGroup.generation.id)` → `saveAll` → `Success`. Cold cost ≈ 3 list pages + ~53 detail calls per 24h TTL cycle — accepted. No `streamVersion(id)` — the table is the source (YAGNI).
- **location:** `syncLocationsByVersion(versionId)` = `getVersion(versionId).versionGroup.get()` → bounded region handles → bounded location handles → keep locations with `gameIndices.any { it.generation.id == versionGroup.generation.id }` → map each survivor to `LocationRef` → `saveAll` (version-partitioned; `clearByVersion` first when stale). `streamAllLocationsByVersion(versionId)` observes the partition — membership is cache-resident, so repeat selections are free.
- **pokemon:** `syncPokemonByVersion(versionId)` = Version → VersionGroup → **all Pokedexes** (flatMap — a group can reference several) → `pokemonEntries` → `pokemonSpecies` → variety → `getPokemon(id)` (the Pokémon endpoint is the source of name + front/back sprites), deduped by `pokemonId` → `saveAll` — a version-scoped **bulk** fetch mirroring the Location family (replaces the file-era per-id capture-time fetch; National-dex id addressing, name verbatim, `PokemonSprites(front = frontDefault, back = backDefault)`). `streamPokemonByVersion(versionId)` observes the partition. Network/404/parse failure ⇒ `Failure` emitted to `syncState`, never thrown.

**Cache table layout** (all in `AppDatabase`, `data.db.cache.{entity,dao}`): `version` (single list — one table, no partition), `location` / `pokemon` (version-partitioned — composite PK with `versionId`, per-partition TTL + clear). Entities: `timestamp: Long` on every row; PKs are `@PrimaryKey id` (version), composite `primaryKeys = ["id", "versionId"]` (location), composite `primaryKeys = ["pokemonId", "versionId"]` (pokemon); `speciesId` (pokemon) rides as an ordinary column. Legacy file artifacts (`noBackupFilesDir/*_cache/`, the older `species_cache/`) become orphans on device — harmless, no cleanup code, no migration (v1 only).

**Fan-out cap:** every parallel `async` fan-out is bounded by a **`kotlinx.coroutines.sync.Semaphore(8)`** created per flow collection (one instance shared by the region AND location fan-outs inside `syncLocationsByVersion`; one each in the version and pokemon flows). Unbounded `async`/`awaitAll` is not allowed.

**Load timing:** the **version list is warmed at app startup** (a one-shot collector of `syncVersions` owned by the app bootstrap; mechanism is the implementor's minimum that passes the detekt-koin gates). **Locations + pokemon are resolved on version selection** (version-scoped bulk syncs — the pokemon partition replaces the file-era per-id capture-time fetch). Cold start without network ⇒ empty/stale partitions / `Failure` on in-flight collectors — never a crash.

**Decisions recorded (2026-10-29, user-ratified):**
- **Location list-caching = partition bulk fetch.** `streamAllLocationsByVersion` observes the version-partitioned `location` table; `syncLocationsByVersion` resolves the version→group→regions→locations chain from the API and writes the partition. Repeat selections are free — membership is cache-resident in the partition (no second keyed layer; the file-era keyed records carried no generation data and are gone).
- **Fan-out cap = `Semaphore(8)`**, per collection, at the `async` sites (see above).
- **No `GenerationRef`.** The version family is `VersionRef` only; game selection is keyed by **version** (VersionGroup derived from Version; some data filters more easily by version).
- **Pokemon migrates** to the new contract: `suspend getSpecies(speciesId): SpeciesRef?` is replaced by the version-scoped **bulk** pair — `fun streamPokemonByVersion(versionId: Int): Flow<NetworkStatus<List<PokemonRef>>>` + `suspend fun syncPokemonByVersion(versionId: Int, forceRefresh: Boolean)` (two-member, mirroring the Location family; the file-era per-id `streamPokemon(pokemonId)` and the `cachedAt` field are gone), failure surfaces as `Failure` emitted to `syncState` instead of `null`, stale KDoc stripped (bare interface, minimal doc).

**DI (one `dataModule`):** `di/DataModule.kt` (replacing `PokemonModule.kt`) binds — `single` — every family's cache (constructed from `AppDatabase`'s cache DAOs — **no filesystem base-dir parameter; the file era's four `noBackupFilesDir/*_cache` directories are gone**) and repository (bound to its impl); `includes(databaseModule, apiModule, dispatcherModule)` — `databaseModule` is included so the Room-backed caches resolve `AppDatabase` from the same Koin scope. The `PokeApi` single stays in `apiModule`; the `serializationModule` shared `Json` single is **deleted** — `di/SerializationModule.kt` was removed by the m0.15e DI consolidation and no shared `Json` single remains (D5 records the removal); `navigationModule` untouched. `NuzlinkApp`'s bootstrap list swaps `pokemonModule` → `dataModule`.

**Test strategy (Room-backed ⇒ DAO behavior is ON-DEVICE; JVM is mockk):** the file-era "ALL JVM Kotest, no Room, no instrumented tests" posture **inverts** — per project rule, Room-backed DAO behavior runs on-device in `src/androidTest` (`AppDatabaseRule` fixture: JUnit4 + `AndroidJUnit4` + `Room.inMemoryDatabaseBuilder` + `BundledSQLiteDriver`, run via `:app:connectedDebugAndroidTest`; the user launches the Pixel_9 emulator — the agent cannot). Per family: (a) **on-device DAO/cache tests** — upsert/observe round-trip, `observeX` / `observeXByVersion` reactivity, counts, `getOldestTimestamp`, TTL expiry math, partition clear; (b) **JVM mockk specs in `src/test`** — the cache class and repository logic with mockk DAO / `PokeApi` (cache hit ⇒ `Success` without touching the network; miss/stale ⇒ `clear` + fetch + `saveAll` + `Success`; fetch throws ⇒ `Failure` emitted, not thrown; `isExpired` TTL boundaries). Mapping pinned against recorded live responses (version 1 ⇒ `VersionRef(1, "Red", 1, 1)`). Handles are mockk'd (internal constructors); public model data classes are constructed directly; `PokeApi` member-extension `handle.get()` calls are stubbed via mockk. The six family specs (version + location + pokemon × cache + repository) are JVM mockk specs on the Room contract; `di/DataModuleSpec.kt` resolves each of the three repositories from the graph, same-instance, with `stopKoin` in teardown (landed with the DI consolidation, `nuzlink-m0.15e`).

### D6 — Nav3 shell: top-level `navigation` package, single-pane, screens receive nothing (re-landed 2026-11-12 — user override, final for M0)

**First landing (void):** a single `ui/shell` file (`NuzlinkShell` composable over a `NuzlinkNavKey` route-key hierarchy) owned the route keys, `rememberNavBackStack`, the `entryProvider` table, and an adaptive `SceneStrategy` list; screens took a constructor-injected navigation provider (route-key provider + composition factory bound in `navigationModule`), adaptive list-detail strategy as fallback. The user rejected that landing on **2026-11-12** and re-landed the same day under the decisions below — **the single-file rule and the RC-2 "one-file fix" rationale are void**, and no `@ExperimentalMaterial3AdaptiveApi` opt-in exists anywhere in the code.

**Landed shape (final for M0):**
- **Top-level package `com.kronos.nuzlink.navigation`, three files:** `Route.kt`, `NuzlinkNavigation.kt`, `HomeScreen.kt` (was one file in `ui/shell`).
- **Route naming:** `@Serializable sealed interface Route : NavKey` with the root key **nested**: `@Serializable data object Home : Route`.
- **No navigation provider of any kind** — M0 screens receive nothing by constructor; the constructor-injection seam is retracted. No screen mutates the back stack.
- **`NuzlinkNavigation` composable** owns `rememberNavBackStack(Route.Home)`, the scene strategy, and the entry table. **Single-pane strategy:** `SinglePaneSceneStrategy<NavKey>()` from `androidx.navigation3.scene` (navigation3-ui, plain no-arg class) — NOT the adaptive `rememberListDetailSceneStrategy`.
- **Entry table:** `entryProvider { entry<Route.Home> { HomeScreen() } }` — the explicit `Route.Home` type is **load-bearing** (bare `entry {}` infers the `NavKey` upper bound and misses at lookup).
- **M0 route set:** `Route.Home` only — a placeholder screen (app title "Nuzlink" + "No runs yet."); M1 replaces the content and adds routes — a content swap, not a navigation change, since the entryProvider shape is in place.
- **`di/NavigationModule.kt` is an empty `module {}` seed** — no route-key provider, no composition factory, no Koin navigation bindings; its KDoc records that route-key providers and navigation composition land when navigation is modularized — a later milestone, explicitly **NOT M0**.
- `MainActivity` composes `NuzlinkNavigation()` inside `NuzlinkTheme`; hosts no screen content itself beyond that.
- Route keys are app-owned `@Serializable` values → navigation state survives process death without per-screen serialization code.
- **Dependency note:** the adaptive catalog dependency (`androidx.compose.material3.adaptive:adaptive-navigation3`, catalog key `nav3-material3-adaptive`) is **still in `libs.versions.toml`/the build** (the bead forbade build changes) but **nothing consumes it** now that the shell uses navigation3-ui's single-pane strategy; its removal is deferred, not an M0 task.

### D7 — Test foundation (RC-7 fix)

- **Delete** `src/test/.../ExampleUnitTest.kt` (dead JUnit4 — silently skipped, the trap). `src/androidTest/.../ExampleInstrumentedTest.kt` is replaced in M0 (task 7.2) by the shell smoke test + schema assertion, since the shell lands in the same milestone.
- **Kotest-only idiom** in `src/test` (JUnit platform already configured) — JVM specs for domain models/events and the cache/repo logic (cache classes + repository impls against mockk DAO / `PokeApi`); Room-backed **DAO behavior is NOT covered here — it lives in the on-device suite** below (project rule). Mocks: `mockk` (testImplementation).
- **On-device database tests (landed m0.7):** Room tests run on-device in `src/androidTest` per official Room testing guidance — this project uses non-KMP Room 3, so the JVM `sqlite-bundled` path (the Room KMP route) is rejected. Canonical fixture shape (`AppDatabaseFixtureTest`, `AppDatabaseRule`): JUnit4 + `AndroidJUnit4` + `runTest`, per-test `Room.inMemoryDatabaseBuilder<AppDatabase>(context).setDriver(BundledSQLiteDriver())`, closed in `@After`; runs via `:app:connectedDebugAndroidTest`.
- **On-device journal-invariant suite** (the behavioral half of the schema gate; JUnit4 `JournalInvariantTest` beside the D7 fixture, `JournalWriterImpl` constructed directly — no Koin; landed m0.10; each invariant is a spec — spec §6 edge cases):
  1. Gapless, unique `(playthroughId, seq)` after sequential appends.
  2. Append = one transaction: event row + `nextEventSeq` advance commit together (no partial state observable).
  3. Status-affecting correction appends a `correctsEventId`-linked row **and** patches `Capture.currentStatus` + dupe-count derivation; original row untouched.
  4. Metadata correction edits the original in place; no new row.
  5. Journal rows are never deleted by any write path (assert count monotonic across a correction scenario).
  6. Solo run invariant: a 1-player run yields zero `RouteSlot`/zero `PartnerLink` rows; `isSoulLink ⇔ count(Player) ≥ 2` holds trivially (no column to drift).
  7. `RouteSlot` uniqueness: second slot for the same `(pt, route, playerSortOrder)` is rejected; membership derivation returns exactly the non-null `captureId`s.
  8. Renumber round-trip (M3-shaped): reorder ⇒ `seq` values exactly 1..N, `nextEventSeq = N+1` (schema support proven in M0).
- **On-device (androidTest, `room3-testing` already in `androidTestImplementation`):** v1 schema assertion test — build the real DB, assert the **7 playthrough + reference-cache tables** (10 at M0 done: + `version`, `location`, `pokemon`) + exact index set exist (this is the executable version of the gate; migration tests follow the same fixture pattern per D1.4). **This suite also hosts the on-device Room cache tests** — per-family DAO behavior (`AppDatabaseRule`: upsert/observe round-trip, version-partition observe, counts, `getOldestTimestamp`, TTL expiry, partition clear). Runs via `:app:connectedDebugAndroidTest`; headless shells cannot reliably launch the AVD, so the on-device leg is gated by the human IDE run on Pixel_9 (established m0.7).

### D8 — EventWriter: the single journal choke point (RC-6)

Domain contract in `domain/event/`:
- `EventType` — the seed vocabulary (spec §7 defers the exact list; seed is binding for M0): `capture.created`, `status.changed`, `correction.metadata`, `correction.status`. A typed set with a `String` key (write-path validated; column stays plain TEXT).
- `JournalWriter` interface (the write-side choke point; every capture-row + event pair flows through it):
  - `append(Playthrough, type: EventType, payload: Json, correctsEventId: Long? = null)` — transaction: read allocator → insert event(seq) → advance allocator. The v1 signature carries no entity parameters — payloads reference existing rows, so the design-time "insert entity row(s) if any" step is a documented no-op; M1 composes `CaptureDao` writes around `append`.
  - `patchCurrentState(captureId, newStatus, ...)` — the capture-row patch target, only ever called from a correction flow in the same transaction as the correction event.
  - `updateMetadata(eventId, newPayload: Json)` — in-place, `correction.metadata` only.
- Implementation `JournalWriterImpl` in `data/db/` over `AppDatabase.withWriteTransaction` + DAOs (D1.3), bound in `di/Database.kt` (m0.9). No raw `EventDao.insert` calls outside the `JournalWriter` impl, and `updateNextEventSeq` only inside its write transaction — review-enforced conventions (m0.8 dropped `internal` visibility), not visibility.
- Payload discipline: every `payloadJson` is a kotlinx-serialized document carrying a `"v": 1` field + the entity refs it acts on; deserialization failure degrades to "payload unreadable, show raw" — never a crash (same posture as sprites).

### D9 — Detekt / formatting gates (convention lock-in, RC-5)

- `ktfmt` (Google, 140, trailing commas) + `detekt` on `src/main` only remain as configured; M0's first real code is the convention-setter, so the checks above (D2 conventions, D3 purity gate) are deliberately front-loaded.
- No `TODO:`/`FIXME:`/`STOPSHIP:` comments (ForbiddenComment) — file a bead instead.
- `ForbiddenComment` + `ForbiddenImport` (D3) are the only detekt.yml edits in M0.

## Risks / Trade-offs

- **[RC-1 schema drift after v1 freeze]** → additive-only policy (spec §2.7); every migration ships with a `room3-testing` fixture test; the export-diff in CI-less local gate is the visible cost.
- **[RC-2 Nav3 alpha churn]** → re-landed 2026-11-12 (D6, user override): the shell avoids the alpha adaptive artifact — stable navigation3-ui `SinglePaneSceneStrategy` (single-pane), no screen-level injection; route keys app-owned (`Route`). The orphaned adaptive catalog dependency stays in the build (bead forbade build changes); removal deferred, not M0.
- **[RC-3 pokekotlin `-pre` drift]** → `PokemonRepositoryImpl` isolation (D4); curated cache record, not library models.
- **[RC-4 enum/taxonomy regret]** → event types TEXT + code vocabulary (D8); death reasons additive enum (D1); rule params versioned JSON (D1).
- **[RC-5 detekt lock-in]** → D2/D3/D9 decisions made now, explicitly.
- **[RC-6 two write paths, one transaction]** → `JournalWriter` choke point + on-device invariant suite (D8/D7); raw event DAO access is a review-enforced convention (no `internal` visibility, m0.8).
- **[RC-7 test harness mismatch]** → dead test deleted; Kotest-only idiom for JVM specs; on-device JUnit4 suite for all database behavior (D7).
- **[RC-8 reference-cache staleness]** (formerly bundled-data versioning — superseded with bundling, D5) → reference data is re-fetchable derived data in the `AppDatabase` reference-cache tables, re-fetched at startup (version list, D5) and on partition expiry/miss; staleness is bounded by fetch cadence, and every `Capture` row keeps its name snapshot, so a stale cache degrades autocomplete only — it can never corrupt journal data.
- **[JVM driver choice]** → resolved at m0.7: no JVM driver — Room tests run on-device (`BundledSQLiteDriver`); the JVM `sqlite-bundled` path is the Room KMP route and is rejected (D7).
- **[File cache vs cache-table fork]** → **revised 2026-11-07: Room-backed** (D4) — the file store was chosen to keep the schema at exactly 7 tables, but the gate is now re-stated as "7 playthrough + reference-cache tables" (10 at M0 done), so the tables ride in `AppDatabase` with 24h TTL + observe-based reads; trade-off: cache has no transactional coupling with the journal (acceptable — cache is best-effort by design and lookup degrades, never crashes).
- **[`order` keyword risk]** → build-time KSP check (D1.1); rename only surfaces if the build forces it, and would be flagged before schema freeze is declared.
- **[No device for androidTest]** → headless AVD launches unreliable; the on-device leg is gated by the human IDE run on Pixel_9, and the JVM gates (schema export + unit suite) never regress alone (D7).

## Migration Plan

- **v1 deployment is fresh-DB**: `CREATE DATABASE` on first launch; nothing to migrate. The v1 export JSON is committed the moment KSP generates it.
- **Rollback**: none needed (no production users, no server).
- **Future (v1→v2+)**: AutoMigration preferred (Room 3 supports it; schema files make it mechanical); hand-written `suspend migrate(SQLiteConnection)` only when AutoMigration can't express it; **every** migration ships with a `room3-testing` test building from the real v1 fixture (D7 pattern). Post-freeze, additive-only changes are the only cheap path; anything else re-opens the schema gate.

## Open Questions

- **`Event.correctsEventId` index**: not in the frozen index set; M3's original→correction adjacency query may want it. Additive-only in v2 — left out of v1 to keep the gate exactly as reviewed. (Flagged for Oracle.)
- **Exact seed payload field names** for the four seed event types beyond the `"v"` + entity-ref convention — M2/M3 will document per-type shapes; M0 only needs the mechanism + one round-tripped example.
- **Location set completeness bar**: resolved under the three-family design (D5) — the location set for a version is exactly the locations that version's region references (generation-filtered); no authoring bar remains.
- **`ExampleInstrumentedTest` fate**: resolved — replaced in M0 (task 7.2) by the shell smoke test + schema assertion, since the shell lands in the same milestone.
