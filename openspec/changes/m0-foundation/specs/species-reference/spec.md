# Spec Delta

## Purpose

Defines how the app resolves species identities for captures — cache-first, live when reachable, and degraded-but-functional offline — so that capture entry never depends on network availability.

## ADDED Requirements

### Requirement: Species lookup is cache-first
Species reference data SHALL live in the Room `pokemon` table (`AppDatabase`, D5) as a **version-scoped bulk partition** — populated on version selection (Version → VersionGroup → **all** Pokedexes (flatMap — a group may reference several) → `pokemonEntries` → `pokemonSpecies` → variety → `getPokemon`, source of name + front/back sprites; dedup by `pokemonId`) — not per-lookup. Lookups SHALL observe the partition reactively (`streamPokemonByVersion`); there is no synchronous read. A partition SHALL be re-fetched (cleared first) when empty, expired (24-hour TTL against the oldest row `timestamp`), or force-refreshed. The cache timestamp SHALL live only in the entity (`PokemonEntity.timestamp`) — the domain record carries none.

#### Scenario: Partition warm needs no network
- **WHEN** the run's version pokemon partition is populated and unexpired
- **THEN** lookups are served from the observed table without contacting the live provider

#### Scenario: Stale or empty partition re-fetchs
- **WHEN** the partition is empty, expired (24h TTL), or a force refresh is requested
- **THEN** it is cleared and repopulated via `saveAll` from the live provider, and a partition that fails to fetch degrades (empty/`Failure` emission), never crashes

### Requirement: First capture works offline
When the network is unavailable, capturing SHALL still be possible using the canonical species id from the run's version's cached pokemon partition (D5 pokemon family, PokeAPI-sourced, cached to the version-scoped `pokemon` table in `AppDatabase`) and manual name entry, with no requirement on the live provider.

#### Scenario: Offline capture at first launch
- **WHEN** the cache is empty and the network is unreachable
- **THEN** the user can still record a capture by choosing the species from the cached pokemon partition for the run's version

### Requirement: Lookups and sprites never crash the app
Any failure in species lookup, sprite resolution, or cache I/O SHALL degrade to a placeholder (missing sprite, name-only display) rather than an unhandled failure. A capture row's own species name snapshot SHALL remain readable regardless of cache or network state, so captured data never depends on provider availability.

#### Scenario: Sprite failure degrades to placeholder
- **WHEN** a sprite reference cannot be resolved
- **THEN** the UI shows a placeholder instead of failing

#### Scenario: Cache failure is invisible to captured data
- **WHEN** a cache read fails
- **THEN** the lookup falls through to the live provider, and capture rows already stored display their snapshot name regardless

### Requirement: Pokémon provider types are isolated in the data layer
Types from the external Pokémon data library SHALL be confined to the data-layer repository impls (`data/<family>/*RepositoryImpl.kt` — the only `app/src/main` files importing `co.pokeapi.pokekotlin`); `PokemonRepositoryImpl` implements the `PokemonRepository` contract. Domain models and UI SHALL express species using the app's own identity (canonical id + display name), which is the same identity space as the cached pokemon partition (D5).

#### Scenario: No provider types in domain or UI
- **WHEN** domain code or UI code references species
- **THEN** it uses the app's domain species type (id + name), never a type defined by the external library
