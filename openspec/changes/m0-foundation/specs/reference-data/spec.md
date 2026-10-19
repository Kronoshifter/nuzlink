# Spec Delta

## Purpose

Defines the app's bundled per-region reference data — the dex list and the ordered location list that ship inside the app bundle — and the loader contract that makes that data safe to evolve per version.

## ADDED Requirements

### Requirement: Kanto reference data ships in the bundle
The app SHALL bundle, as asset files (not fetched at runtime), a Kanto dex list and an ordered Kanto location list, each carrying a format version and the region's generation. These files SHALL be the offline identity source for species and the data source for future region-scoped autocomplete.

#### Scenario: Kanto data is present without network
- **WHEN** the app runs with the network disabled
- **THEN** the Kanto dex list and ordered location list are loadable from the bundle

### Requirement: Dex ids share one identity space with captures
Entries in a dex list SHALL use the canonical National Dex numeric id as the species identity, identical to the id used on capture rows and by the live Pokémon provider, so no mapping table is ever needed between bundled data, captures, and provider lookups.

#### Scenario: Dex list id equals capture species id
- **WHEN** a capture records a species chosen from the Kanto dex list
- **THEN** the recorded species id is exactly the dex list entry's id

### Requirement: Location lists are flat, ordered, and name-keyed
A location list SHALL be a flat list with a gap-free total order, where the location name is the only identifier (free-text capture locations and route names match list names by string), an optional small kind vocabulary for display grouping, and an optional `next` set holding location names (not indices) so the format tolerates connectivity hints without rework.

#### Scenario: Autocomplete source is the ordered list
- **WHEN** region-scoped location suggestions are requested for Kanto
- **THEN** the candidates are the location list names in their ordered positions

#### Scenario: Next pointers survive list edits
- **WHEN** a location entry is inserted or renamed in the list
- **THEN** `next` sets that reference it by name remain valid without index renumbering

### Requirement: Loaders are versioned and per-region
Loaders SHALL reject unknown major format versions explicitly rather than mis-parse, load lazily on first use, and expose one loaded instance per region held for the lifetime of the process. Adding a region SHALL require no code change beyond authoring its data files.

#### Scenario: Unknown version is rejected
- **WHEN** a bundled file carries a major version the app does not understand
- **THEN** the loader fails explicitly with a version error instead of returning partially parsed data

#### Scenario: Per-region single instance
- **WHEN** two features request the same region's reference data
- **THEN** both receive the same loaded instance
