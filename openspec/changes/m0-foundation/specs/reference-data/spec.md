# Spec Delta

## Purpose

Defines the app's reference data as four endpoint families — **species, version, dex, location** — each an API-sourced, disk-cached, generation-agnostic family: a `domain/<family>` record, a never-throw `Flow<NetworkStatus<T>>` repository contract in `data/<family>/`, and a file cache under `noBackupFilesDir/<family>_cache` via the shared `Cache<T, K>` interface. Nothing is bundled or authored; PokeAPI is the sole authority. (Supersedes the bundled-asset and Gen-1-only reference designs.)

## ADDED Requirements

### Requirement: Shared cache interface with degrade-to-miss load semantics
Each family's cache SHALL implement the shared `Cache<T, K : Cache.Key<T>>` interface (`get`/`set` operators over suspend `load`/`save`; per-key `file()`), use the shared `Json` single from `serializationModule` (never constructing a new `Json`), and load with degrade-to-miss semantics: a missing file and a corrupt file SHALL be plain misses, never errors; keyed caches SHALL reject a record whose record id differs from the key id as a plain miss. Cache files SHALL be written atomically (temp+move in the same directory). No TTL, no eviction.

#### Scenario: Round-trip
- **WHEN** a value is saved under a key and then loaded
- **THEN** the same value is returned

#### Scenario: Corrupt file is a miss
- **WHEN** a cache file cannot be parsed
- **THEN** the load returns a miss and no exception escapes

#### Scenario: Key mismatch is a miss
- **WHEN** a keyed cache loads a record whose id differs from the key id
- **THEN** the load returns a miss (never an error)

### Requirement: Species family migrates to the Flow/NetworkStatus/Cache contract
The species family SHALL consist of the unchanged domain record `SpeciesRef(pokemonId, speciesId, name, sprites, cachedAt)`, the contract `SpeciesRepository.streamSpecies(speciesId: Int): Flow<NetworkStatus<SpeciesRef>>` (replacing the suspend `getSpecies`), a keyed cache `SpeciesCache : Cache<SpeciesRef, SpeciesCache.Key(speciesId: Int)>` (`species_cache/species-<speciesId>.json`), and a never-throwing impl with cache → live (`getPokemonVariety`) → degraded lookup order and write-back on live success only. The `speciesId > 0 → null` record guard in the cache load is preserved. Network/404/parse failures SHALL surface as `Failure` (the old `null` semantics surface through the contract).

#### Scenario: Cache hit is free
- **WHEN** `species_cache/species-<id>.json` exists
- **THEN** `streamSpecies` emits `Success` without touching the network

#### Scenario: Miss fetches and writes back
- **WHEN** the cache is absent
- **THEN** the impl fetches `getPokemonVariety(id)`, maps to `SpeciesRef`, writes the cache, and emits `Success`

#### Scenario: Failure is emitted, not thrown
- **WHEN** the live fetch throws
- **THEN** the flow emits `Failure` and completes

### Requirement: Version family is a version-keyed list
The version family SHALL be `VersionRef(id: Int, name: String, versionGroupId: Int)` (`@Serializable`; `name` = English display name, `names[en]` with slug fallback), with a single-list cache `VersionCache : Cache<List<VersionRef>, VersionCache.Key>` (`version_cache/versions.json`) and the contract `VersionRepository.streamVersions(): Flow<NetworkStatus<List<VersionRef>>>`. On a miss the impl SHALL paginate `getVersionList(0, 20)` until `next == null`, fetch each `getVersion(id)` under a bounded fan-out, and save the list. No per-version detail stream SHALL exist (the list file is the source; YAGNI). Game selection SHALL be keyed by **version** — there is no `GenerationRef`.

#### Scenario: Cold list is one-time
- **WHEN** `versions.json` is absent
- **THEN** the impl paginates the list endpoint, fetches all versions (bounded), saves the list, and emits `Success`

#### Scenario: Warm list is offline
- **WHEN** `versions.json` is present
- **THEN** `streamVersions` emits `Success` without touching the network

### Requirement: Dex family resolves version → group → pokedexes
The dex family SHALL be `DexEntry(pokedexId: Int, dexNumber: Int, speciesId: Int)` (`@Serializable`; `dexNumber` = the pokedex-local `entryNumber`; provenance rides in `pokedexId`), with a per-pokedex cache `DexCache : Cache<List<DexEntry>, DexCache.Key(pokedexId: Int)>` (`dex_cache/dex-<pokedexId>.json`; mismatch guard: every entry's `pokedexId` equals the key) and the contract `DexRepository.streamDexEntriesByVersion(versionId: Int): Flow<NetworkStatus<List<DexEntry>>>`. The impl SHALL resolve `getVersion(versionId).versionGroup.get()` and, per `group.pokedexes` handle (bounded fan-out; a version group may reference several pokedexes — handle N), serve or fetch+write the per-pokedex list, combining in pokedex-handle order then entry order. `group.pokedexes` is authoritative — no client-side filtering.

#### Scenario: Per-pokedex write-back
- **WHEN** `streamDexEntriesByVersion` misses for a pokedex
- **THEN** `getPokedex(id)` is fetched, entries mapped to `DexEntry(id, entryNumber, speciesId)`, `dex_cache/dex-<id>.json` is written, and the combined list is emitted as `Success`

#### Scenario: Repeat is free
- **WHEN** `streamDexEntriesByVersion` is called again for the same version
- **THEN** each pokedex list is served from its file without touching the network

### Requirement: Location family is per-location keyed cache with read-through all-list
The location family SHALL be `LocationRef(id, name)` (English display name, `names[en]` with slug fallback), with a keyed cache `LocationCache : Cache<LocationRef, LocationCache.Key(locationId: Int)>` (`location_cache/location-<locationId>.json`) and the contracts `streamAllLocationsByVersion(versionId: Int)` and `streamLocation(versionId: Int, locationId: Int)` (the `versionId` parameter is API symmetry; unused in the body). `streamAllLocationsByVersion` SHALL resolve version → group → regions → locations, keep locations whose `gameIndices` include the group's generation, and build each surviving `LocationRef` through the keyed cache (read-through: `cache[Key] ?: fetch.also { save }`); NO list-cache file SHALL exist for the all-list.

#### Scenario: Repeat selection is free
- **WHEN** `streamAllLocationsByVersion(versionId)` has run once and `streamLocation(versionId, locationId)` is then requested
- **THEN** the location is served from `location_cache/location-<locationId>.json` without touching the network

#### Scenario: Generation filter
- **WHEN** a location in the version's region has no `gameIndices` entry matching the version group's generation
- **THEN** the location is excluded from the all-list

### Requirement: Display names are English with slug fallback
The version and location families' `*Ref.name` SHALL be the English display name: the first `names[]` entry with `language.name == "en"`, slug (handle `name`) fallback when absent (any future family needing a display name SHALL follow the same rule). List endpoints carry slugs only, so a family needing a display name SHALL fetch the detail endpoint that carries `names[]` (version: `getVersion`; location: `getLocation`). The species family SHALL keep `SpeciesRef.name` as the API name verbatim (m0.12 behavior; no display-name resolution in M0), because `PokemonVariety` has no `names[]` field; the endpoint that does carry a species display name is `getPokemonSpecies` (`/pokemon-species`), out of M0 scope.

#### Scenario: Version display name
- **WHEN** version 1 is mapped
- **THEN** the resulting `VersionRef.name` is `"Red"` (not the slug `"red"`)

### Requirement: Parallel fan-out is capped
Every parallel `async` fan-out (version detail pages, dex pokedex handles, location region+location handles) SHALL be bounded by a `kotlinx.coroutines.sync.Semaphore(8)` created per flow collection. Unbounded fan-out is forbidden.

#### Scenario: Bounded concurrency
- **WHEN** a fan-out would issue more than 8 concurrent fetches
- **THEN** at most 8 proceed concurrently; the rest await the semaphore

### Requirement: Load timing — versions at startup, dex/locations at selection
The app SHALL warm the version list at startup (a one-shot collector of `streamVersions` owned by the app bootstrap). Dex entries and locations SHALL be resolved on version selection. Species SHALL be resolved at capture (unchanged). Cold start without network SHALL degrade to empty reference data / in-flight `Failure`, never a crash.

#### Scenario: Startup warms versions only
- **WHEN** the app starts
- **THEN** only `streamVersions` is collected; dex and location streams are not

### Requirement: One dataModule owns all four families
`di/DataModule.kt` (replacing `SpeciesModule.kt`) SHALL bind `single` for every family's repository (bound to its impl), impl, and cache, and the four base directories `noBackupFilesDir/{species_cache,version_cache,dex_cache,location_cache}`, with `includes(apiModule, serializationModule, dispatcherModule)`; the `PokeApi` single SHALL stay in `apiModule`. `NuzlinkApp` SHALL bootstrap `modules(databaseModule, dataModule, navigationModule)`.

#### Scenario: All four repositories resolve to the same singles
- **WHEN** each family's repository is resolved twice from the Koin graph
- **THEN** each pair is the same instance, of the impl type

### Requirement: JVM Kotest test strategy
All tests SHALL be JVM Kotest `StringSpec` in `src/test` with a mockk'd `PokeApi` (no Room; no instrumented tests). Per family: a cache spec (round-trip; missing-file miss; corrupt-file miss; key-mismatch miss where keyed) and a repository spec (cache hit → `Success` without network; miss → fetch+write-back+`Success`; fetch throws → `Failure` emitted, not thrown). Mapping SHALL be pinned against recorded live responses (version 1 ⇒ `VersionRef(1, "Red", 1)`; pokedex 2 ⇒ 151 entries, first `entryNumber 1`, last `151`). Handles (internal constructors) SHALL be mockk'd; public model data classes SHALL be constructed directly; `PokeApi` member-extension `handle.get()` calls SHALL be stubbed via mockk.

#### Scenario: Failure is observed, not thrown
- **WHEN** a mocked `PokeApi` fetch throws inside a repository spec
- **THEN** the flow emits `Failure` and the spec does not fail
