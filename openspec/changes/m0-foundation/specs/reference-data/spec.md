# Spec Delta

## Purpose

Defines the app's per-region reference data — the species dex list and the location name set — as API-sourced, cached data: fetched from PokeAPI at runtime, cached to disk, never bundled or authored (the earlier bundled/versioned-asset design is retired; PokeAPI is the sole authority).

## ADDED Requirements

### Requirement: Kanto reference data is fetched from PokeAPI and cached to disk
The app SHALL fetch the Kanto reference data from PokeAPI — the Gen-1 dex list (National Dex id + name, from `GET /generation/1/pokemon-dex`) and the Kanto location name set (from `GET /location`, filtered to `region == kanto` with a `generation-i` game_index) — and cache it to disk under `noBackupFilesDir`. No reference data SHALL be bundled or authored in the app. The cached data SHALL be the offline identity source for species and the data source for future region-scoped autocomplete.

#### Scenario: Cache is warmed at startup
- **WHEN** the app starts
- **THEN** the loaders eagerly fetch the Gen-1 dex list and the Kanto location name set from PokeAPI and write them to the cache under `noBackupFilesDir`

#### Scenario: Cache hit serves offline
- **WHEN** the cache is present and the network is unavailable
- **THEN** the loaders serve the cached reference data

#### Scenario: Cold start without network
- **WHEN** the cache is absent and the network is unavailable
- **THEN** reference data is empty (empty autocomplete) and the app does not crash

### Requirement: Dex ids share one identity space with captures
Entries in the dex list SHALL use the canonical National Dex numeric id as the species identity, identical to the id used on capture rows and by the live Pokémon provider, so no mapping table is ever needed between the cached dex, captures, and provider lookups.

#### Scenario: Dex list id equals capture species id
- **WHEN** a capture records a species chosen from the Kanto dex list
- **THEN** the recorded species id is exactly the dex list entry's id

### Requirement: Location reference is a name set
The Kanto location reference SHALL be a set of location names — no `order`, no `kind`, no `next`, no walkthrough curation — where the location name is the only identifier (free-text capture locations and route names match set names by string).

#### Scenario: Autocomplete source is the name set
- **WHEN** region-scoped location suggestions are requested for Kanto
- **THEN** the candidates are the names in the cached Kanto location name set

### Requirement: Loaders are fetch+cache per-region Koin singles
Loaders SHALL live in `data/reference/` + `referenceModule`, fetch via the injected `PokeApi`, cache to `noBackupFilesDir` (same tier as the species-DETAIL cache), perform an eager fetch at startup, and expose one loaded instance per region (Koin `single`) held for the lifetime of the process. Adding a region SHALL require only that region's fetch parameters plus one Koin `single`.

#### Scenario: Same-region-same-instance
- **WHEN** two features resolve the same region's reference loader from the Koin graph
- **THEN** both receive the same instance

#### Scenario: Cache miss re-fetches
- **WHEN** the cache for a region is absent or unreadable
- **THEN** the loader fetches from PokeAPI and writes the cache back
