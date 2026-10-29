# Spec Delta

## Purpose

Defines how the app resolves species identities for captures — cache-first, live when reachable, and degraded-but-functional offline — so that capture entry never depends on network availability.

## ADDED Requirements

### Requirement: Species lookup is cache-first
Species reference lookup SHALL check the local curated cache first, then a live provider, and only then degrade. Cache records SHALL store at minimum the canonical species id, a display name, sprite references, and a cache timestamp. Cache misses SHALL be written back on successful live resolution.

#### Scenario: Cached species needs no network
- **WHEN** a species is already in the cache
- **THEN** its reference is returned without contacting the live provider

#### Scenario: Live result is cached for next time
- **WHEN** a live resolution succeeds for an uncached species
- **THEN** a cache record is written so the same lookup never needs the network again

### Requirement: First capture works offline
When the network is unavailable, capturing SHALL still be possible using the canonical species id from the run's version's cached dex list (D5 dex family, PokeAPI-sourced, cached to `noBackupFilesDir`) and manual name entry, with no requirement on the live provider.

#### Scenario: Offline capture at first launch
- **WHEN** the cache is empty and the network is unreachable
- **THEN** the user can still record a capture by choosing the species from the cached dex list for the run's version

### Requirement: Lookups and sprites never crash the app
Any failure in species lookup, sprite resolution, or cache I/O SHALL degrade to a placeholder (missing sprite, name-only display) rather than an unhandled failure. A capture row's own species name snapshot SHALL remain readable regardless of cache or network state, so captured data never depends on provider availability.

#### Scenario: Sprite failure degrades to placeholder
- **WHEN** a sprite reference cannot be resolved
- **THEN** the UI shows a placeholder instead of failing

#### Scenario: Cache failure is invisible to captured data
- **WHEN** a cache read fails
- **THEN** the lookup falls through to the live provider, and capture rows already stored display their snapshot name regardless

### Requirement: Pokémon provider types are isolated in the data layer
Types from the external Pokémon data library SHALL be confined to the data-layer repository impls (`data/<family>/*RepositoryImpl.kt` — the only `app/src/main` files importing `co.pokeapi.pokekotlin`); `SpeciesRepositoryImpl` implements the `SpeciesRepository` contract. Domain models and UI SHALL express species using the app's own identity (canonical id + display name), which is the same identity space as the cached dex lists (D5).

#### Scenario: No provider types in domain or UI
- **WHEN** domain code or UI code references species
- **THEN** it uses the app's domain species type (id + name), never a type defined by the external library
