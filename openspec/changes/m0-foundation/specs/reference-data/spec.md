# Spec Delta

## Purpose

Defines the app's reference data as three endpoint families — **pokemon, version, location** — each an API-sourced, Room-cached, generation-agnostic family: a `domain/<family>` record, a never-throw reactive `Flow<NetworkStatus<T>>` repository contract in `data/<family>/` (the two-member stream/sync pattern), and a Room table in `AppDatabase` (`data.db.cache`) via the shared `DatabaseCache<Domain, Entity>` contract (24-hour TTL, observe-based reads). Nothing is bundled or authored; PokeAPI is the sole authority. (Supersedes the bundled-asset and Gen-1-only reference designs, and the earlier file-backed `Cache<T,K>` design.)

## ADDED Requirements

### Requirement: Shared Room-backed cache contract with 24-hour TTL
Each family's cache SHALL implement the shared `data/DatabaseCache.kt` interface `DatabaseCache<Domain, Entity>` — the interface members are exactly `suspend isEmpty()`, `suspend isNotEmpty() = !isEmpty()`, `suspend clear()`, the mapping pair `Domain.toEntity(): Entity` / `Entity.toDomain(): Domain` (upsert writes `timestamp = now` on the entity), and the companion `CACHE_TIMEOUT_MILLIS` (24 hours) — with **no synchronous `get(key)`**: reads are observe-based (`Flow`) only. Each concrete cache SHALL add its own upsert + observe members (version: `saveAll` + `streamAll()`; location/pokemon: `saveAll` + `streamByVersion(versionId)`); single-row upsert and single-row lookup are retired. Cache entities (`data.db.cache.entity`) SHALL be `@Entity` data classes with `timestamp: Long` set on `toEntity()`; primary keys SHALL be `@PrimaryKey id: Int` for `VersionEntity` (the bare API id) and composite for the version-scoped tables — `primaryKeys = ["id", "versionId"]` for `LocationEntity`, `primaryKeys = ["pokemonId", "versionId"]` for `PokemonEntity` (the same id is legitimately served under multiple `versionId`s, e.g. Kanto locations shared across games). Cache DAOs (`data.db.cache.dao`) SHALL be bulk-only: `VersionDao` = `observeAllVersions`, `upsertVersions`, `getVersionCount`, `getOldestTimestamp`, `clearAllVersions`; `LocationDao` = `observeAllLocations`, `observeLocationsByVersion`, `upsertLocations`, `getLocationCount`, `getLocationCountByVersion`, `getOldestTimestampByVersion`, `clearAllLocations`, `clearLocationsByVersion`; `PokemonDao` = `observePokemonByVersion`, `upsertPokemon` (bulk list upsert), `getPokemonCount`, `getPokemonCountByVersion`, `getOldestTimestamp`, `getOldestTimestampByVersion`, `clearAllPokemon`, `clearPokemonByVersion`. The TTL SHALL be 24 hours (`DatabaseCache.CACHE_TIMEOUT_MILLIS`), checked per partition against the oldest row timestamp (`getOldestTimestamp()` / `getOldestTimestampByVersion()`); an empty, expired, or force-refreshed partition SHALL be cleared and re-fetched. No eviction applies to playthrough tables.

#### Scenario: Round-trip
- **WHEN** a partition is upserted with rows
- **THEN** the partition's observe stream emits the same rows

#### Scenario: Empty partition is a miss
- **WHEN** a partition has no rows
- **THEN** `isEmpty()` is true and the observe stream emits empty — a plain miss, never an error

#### Scenario: Expired partition is cleared and re-fetched
- **WHEN** the oldest row timestamp is older than 24 hours, or a force refresh runs
- **THEN** the partition is cleared and re-fetched from the provider

### Requirement: Pokemon family is a version-scoped bulk Room cache
The pokemon family SHALL be the domain record `PokemonRef(pokemonId, versionId, speciesId, name, sprites: PokemonSprites(front?, back?))` — the file-era `cachedAt` field is dropped; the timestamp lives only on the entity row — the contract `PokemonRepository` declaring both members (the two-member pattern): `streamPokemonByVersion(versionId: Int): Flow<NetworkStatus<List<PokemonRef>>>` + `suspend syncPokemonByVersion(versionId: Int, forceRefresh: Boolean)`, and the cache `PokemonCache : DatabaseCache<PokemonRef, PokemonEntity>` on the version-scoped `pokemon` table (composite `primaryKeys = ["pokemonId", "versionId"]`, `speciesId`, `name`, `front: String?`, `back: String?`, `timestamp: Long`). The impl SHALL mirror the Location family: `stream… = combine(cache.streamByVersion(versionId), syncState)` (a reactive `Flow<NetworkStatus<…>>`), and `sync…` = `isEmptyByVersion` / `isExpiredByVersion` → `clearByVersion` if stale → bounded fan-out fetch → `saveAll` → emit `Success` / `Failure` to `syncState`. The fetch chain, run on version selection, SHALL be Version → VersionGroup → **all Pokedexes** (flatMap — a group can reference several) → `pokemonEntries` → `pokemonSpecies` → variety → pokemon detail (source of `name` + `front`/`back` sprite URLs), deduped by `pokemonId`. The separate "pokemon detail" family (moves/abilities) is **deferred — NOT built in M0**.

#### Scenario: Warm partition is offline
- **WHEN** the version's `pokemon` partition has rows
- **THEN** `streamPokemonByVersion` emits `Success` without touching the network

#### Scenario: Cold partition fetches and writes
- **WHEN** the partition is empty, expired, or force-refreshed
- **THEN** the impl walks the fetch chain, maps to `PokemonRef`, `saveAll`s the partition, and emits `Success`

#### Scenario: Failure degrades to the cached partition
- **WHEN** the live fetch throws
- **THEN** `syncState` emits `Failure`, and a warm partition keeps serving `Success` (degrade to stale)

### Requirement: Version family is a global Room cache
The version family SHALL be `VersionRef(id: Int, name: String, versionGroupId: Int, generationId: Int)` (`@Serializable`; `name` = English display name, `names[en]` with slug fallback), the cache `VersionCache : DatabaseCache<VersionRef, VersionEntity>` on the `version` table (`@PrimaryKey id`), and the contract `VersionRepository` with `streamVersions(): Flow<NetworkStatus<List<VersionRef>>>` and `suspend syncVersions(forceRefresh: Boolean)`. On a miss, expiry, or force refresh the impl SHALL paginate `getVersionList(0, 20)` until `next == null`, fetch each `getVersion(id)` under a bounded fan-out, and `saveAll`. No per-version detail stream SHALL exist (the table is the source; YAGNI). Game selection SHALL be keyed by **version** — there is no `GenerationRef`.

#### Scenario: Cold list is one-time
- **WHEN** the `version` partition is empty
- **THEN** the impl paginates the list endpoint, fetches all versions (bounded), `saveAll`s, and emits `Success`

#### Scenario: Warm list is offline
- **WHEN** the `version` partition has rows
- **THEN** `streamVersions` emits `Success` without touching the network

### Requirement: Pokedex entries are consumed inline, not cached
No dex family exists: no `DexEntry`/`DexCache`/`DexRepository`, no `DexEntity`/`DexDao`, no `dex` table (the family was deleted 2026-11-10 — bead `nuzlink-m0.15d` removed; the former `DexEntity` composite-`@PrimaryKey`(pokedexId, dexNumber) design is retired). Pokedex entries SHALL NOT be cached separately: they are consumed **inline** by the pokemon family's `syncPokemonByVersion` fan-out, which resolves `getVersion(versionId).versionGroup.get()` and flat-maps **every** pokedex the group references (a group may reference several), consuming each `pokemonEntries` list; `group.pokedexes` is authoritative — no client-side filtering.

#### Scenario: Pokedexes are walked inside the pokemon sync
- **WHEN** the pokemon family's sync resolves a version group referencing one or more pokedexes
- **THEN** the sync flat-maps every pokedex handle, consumes `pokemonEntries` inline (deduped by `pokemonId`), and writes only the version-scoped `pokemon` partition

### Requirement: Location family is a version-scoped bulk Room cache
The location family SHALL be `LocationRef(id, versionId, name)` (English display name, `names[en]` with slug fallback), the cache `LocationCache : DatabaseCache<LocationRef, LocationEntity>` on the version-scoped `location` table (composite `primaryKeys = ["id", "versionId"]`), and the contract `LocationRepository.streamAllLocationsByVersion(versionId: Int): Flow<NetworkStatus<List<LocationRef>>>`. The impl SHALL mirror the two-member pattern: `streamAll… = combine(cache.streamByVersion(versionId), syncState)`, and the sibling contract member `syncLocationsByVersion(versionId, forceRefresh)` resolves version → group → regions → locations, keeps locations whose `gameIndices` include the group's generation, and `saveAll`s the surviving `LocationRef`s into the version partition. The file-era per-location `streamLocation` read-through member is retired — reads are observe-based off the partition.

#### Scenario: Repeat selection is free
- **WHEN** `streamAllLocationsByVersion(versionId)` has synced once
- **THEN** the location stream is served from the `location` partition without touching the network

#### Scenario: Generation filter
- **WHEN** a location in the version's region has no `gameIndices` entry matching the version group's generation
- **THEN** the location is excluded from the partition

### Requirement: Display names are English with slug fallback
The version and location families' `*Ref.name` SHALL be the English display name: the first `names[]` entry with `language.name == "en"`, slug (handle `name`) fallback when absent (any future family needing a display name SHALL follow the same rule). List endpoints carry slugs only, so a family needing a display name SHALL fetch the detail endpoint that carries `names[]` (version: `getVersion`; location: `getLocation`). The pokemon family SHALL keep `PokemonRef.name` as the API name verbatim from the `pokemon` endpoint (the `pokemon-species` endpoint is fetched in the chain for variety resolution, not for display name).

#### Scenario: Version display name
- **WHEN** version 1 is mapped
- **THEN** the resulting `VersionRef.name` is `"Red"` (not the slug `"red"`)

### Requirement: Parallel fan-out is capped
Every parallel `async` fan-out (version detail pages, location region+location handles, pokemon pokedex/entry/variety/pokemon handles) SHALL be bounded by a `kotlinx.coroutines.sync.Semaphore(8)` created per sync. Unbounded fan-out is forbidden.

#### Scenario: Bounded concurrency
- **WHEN** a fan-out would issue more than 8 concurrent fetches
- **THEN** at most 8 proceed concurrently; the rest await the semaphore

### Requirement: Load timing — versions at startup, bulk families at selection
The app SHALL warm the version list at startup (a one-shot collector of `streamVersions` owned by the app bootstrap). Locations and the pokemon bulk partition SHALL be resolved on version selection (the file-era per-id capture-time fetch is retired — capture reads the cached partition). Cold start without network SHALL degrade to empty reference data / in-flight `Failure`, never a crash.

#### Scenario: Startup warms versions only
- **WHEN** the app starts
- **THEN** only `streamVersions` is collected; location and pokemon streams are not

### Requirement: One dataModule owns all three families
`di/DataModule.kt` (replacing `PokemonModule.kt`) SHALL bind `single` for every family's repository (bound to its impl), impl, and cache, constructed from `AppDatabase`'s DAO accessors (no `noBackupFilesDir` base directories), with `includes(apiModule, databaseModule, serializationModule, dispatcherModule)`; the `PokeApi` single SHALL stay in `apiModule`; the `serializationModule` shared `Json` single is currently **orphaned** — zero main-code consumers (`PokeApi.Default` builds its own `Json`) — and its removal is scoped to the DI consolidation task (m0.15e). `NuzlinkApp` SHALL bootstrap `modules(databaseModule, dataModule, navigationModule)`.

#### Scenario: All three repositories resolve to the same singles
- **WHEN** each family's repository is resolved twice from the Koin graph
- **THEN** each pair is the same instance, of the impl type

### Requirement: Test strategy — JVM mockk for logic, on-device for DAO behavior
JVM Kotest `StringSpec` in `src/test` SHALL cover the cache and repository logic with mockk'd DAOs/caches/`PokeApi` (no Room in the JVM source set). DAO behavior tests SHALL run on-device (`AppDatabaseRule` / `connectedDebugAndroidTest`) per project rule, because the caches are Room-backed. Per family: a cache spec (upsert round-trip; empty partition is a miss; TTL/expiry partition semantics; version-partition `*ByVersion` members) and a repository spec (warm partition → `Success` without network; cold → fetch + `saveAll` + `Success`; fetch throws → `Failure` emitted, not thrown; stale partition → clear + re-fetch). Mapping SHALL be pinned against recorded live responses (version 1 ⇒ `VersionRef(1, "Red", 1, 1)`). Handles (internal constructors) SHALL be mockk'd; public model data classes SHALL be constructed directly; `PokeApi` member-extension `handle.get()` calls SHALL be stubbed via mockk.

#### Scenario: Failure is observed, not thrown
- **WHEN** a mocked `PokeApi` fetch throws inside a repository spec
- **THEN** the flow emits `Failure` and the spec does not fail
