# Design

## Context

The repo is the Android Studio template: `MainActivity` renders the template screen; there is no `Application` class, no DI graph, no database, no navigation, no reference data. The build is already fully wired — `room3` plugin with `room3 { schemaDirectory("$projectDir/schemas") }` (export on by default), Koin compiler plugin, Nav3 + Koin + pokekotlin + kotlinx-serialization + Kotest in `gradle/libs.versions.toml`. Sources live in `app/src/main/java/` per repo convention.

Source of truth for all scope, schema, and decision rationale: `openspec/speculation.md` (rev 2, human-approved). This document formalizes its judgment calls into buildable contracts and makes the decisions it explicitly deferred to design.md (module style, domain-purity gate, DAO surface, seed event vocabulary, species-cache shape, shell internals).

Pinned stack (do not revisit): Room **3** = `androidx.room3:room3-*:3.0.3`, KSP-only, **all DAO functions `suspend`** unless reactive, `SQLiteDriver` required (catalog ships `androidx.sqlite:sqlite-async` 2.7.1), `runInTransaction` → `withWriteTransaction`, `@TypeConverter` → `@ColumnTypeConverter`, `exportSchema` true by default. Koin **4.2.2** (bom) + compiler plugin 1.2.1. Nav3 **1.2.0** + `adaptive-navigation3 1.4.0-alpha03`. pokekotlin **3.0.0-pre4** (pre-release — isolate). Kotest **6.2.6** on JUnit platform.

## Goals / Non-Goals

**Goals:**
- Freeze and implement the Room v1 schema exactly as reviewed (the milestone gate).
- Establish the dependency graph, package convention, and navigation skeleton that M1–M5 inherit.
- Make the journal invariants *behaviorally testable in M0* (on-device JUnit4 suite, D7), not just schema-shaped.
- Ship Kanto reference data (PokeAPI-sourced, disk-cached) + a working offline-first species reference path.

**Non-Goals:**
- No M1+ features: no run/capture UI screens (the shell renders a placeholder root), no rules engine, no timeline UI, no Soul Link propagation, no export/import.
- No sprite *display* (the cache stores sprite URLs only; the app-wide Coil `ImageLoader` is staged for M1, landed m0.12).
- No migrations beyond v1 (v1 is the first schema; the migration *mechanism* is proven, not exercised).
- No other regions beyond Kanto (Johto is M1).
- No cross-device sync, no multi-process, no file-based backup of the DB.

## Decisions

### D1 — Room v1 schema (FROZEN — the gate)

Seven tables, `AUTOINCREMENT` rowid PKs everywhere (spec Q1-A: single device, no id-merge need; M5 import re-ids). No composite PKs, no `WITHOUT ROWID`. All FKs `ON DELETE CASCADE` **except** `Event.correctsEventId` and `PartnerLink.createdEventId` (`NO ACTION` — events are never deleted; the write path forbids it, enforced in code + the on-device invariant suite (D7)).

```
Playthrough(id, name, region, generation, startedAt, finishedAt?, nextEventSeq=1)
Player(id, playthroughId*, name, displayOrder, gameTitle)          * FK→Playthrough CASCADE
Capture(id, playthroughId*, playerId*, speciesId, speciesName, level,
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
| `Capture` | (`playerId`, `speciesId`) | — | dupe-rule LIVING_ONLY counts (M2/M3) |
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
All DAO functions `suspend`. A single `AppDatabase` (`@Database(entities = [all 7], version = 1)`, `exportSchema` default-true; export lands in `app/schemas/` and is committed).

- `PlaythroughDao`: `insert`, `getById`, `listActive` (finishedAt IS NULL), `updateFinishedAt`, `updateNextEventSeq(playthroughId, next)` — the allocator update exists only to be called from inside the D8 transaction; never called directly by features (review-enforced convention — DAOs carry no `internal` visibility, landed m0.8).
- `PlayerDao`: `insert`, `delete`, `listByPlaythrough` (ordered by displayOrder), `countByPlaythrough`.
- `CaptureDao`: `insert`, `patchStatus(id, status, deathReason?, deathReasonDetail?)`, `getByPlaythroughAndStatus`, `getByPlayerAndSpecies` (dupe counts), `listByPlayer`, `listByLocation`, `getById`.
- `RuleDao`: `insert`, `listByPlaythrough` (ordered by displayOrder), `getByPlaythroughAndTemplate`.
- `EventDao`: `insert(seq, ...)`, `listByPlaythrough` (ordered by seq), `getById`, `updatePayloadInPlace(id, payloadJson)` (metadata corrections only), `renumberSeq(playthroughId, orderedIds)` — implemented two-phase in M0 (park rows at N+1..2N, then assign 1..N — a single-pass rewrite collides with UNIQUE(playthroughId, seq) on any non-identity ordering; allocator advance is the caller's step in the same outer write transaction); allocator updates stay in `PlaythroughDao.updateNextEventSeq`.
- `RouteSlotDao`: `upsertSlot` — `@Insert(onConflict = OnConflictStrategy.REPLACE)` on the natural key `playthroughId, route, playerSortOrder`: natural-key identity, last-write-wins, surrogate `id` deliberately unstable (callers pass `id = 0`; no incoming FKs in the frozen schema), landed m0.10, `listByPlaythrough` (ordered by order), `listByRoute`, `getByCaptureId`.
- `PartnerLinkDao`: `upsert` (on `playthroughId, route`), `listByPlaythrough` (ordered by order), `getByRoute`, `setCreatedEventId`.

**Implementation notes (landed state, m0.8–m0.10):**
- All DAOs are plain `interface`s with no `internal` members (single-module app — the `internal` approach above was dropped at m0.8). The choke-point rules ("no raw `EventDao.insert` outside the `JournalWriter` impl", "allocator update only inside the `JournalWriter` write transaction") are review-enforced conventions, not visibility.
- Package layout: entities in `data/db/entity/`, DAOs in `data/db/dao/`, `AppDatabase` + `Converters` at the `data/db/` root.
- `Flow<T>` query variants are added on demand beside their suspend twins (first batch lands with the M1 ViewModels), never bulk-added up front.
- `PartnerLinkDao.upsert` keeps `@Upsert` — deliberate M4 flag: Room 3's `@Upsert` generated code is a plain `INSERT` plus a primary-key-keyed `UPDATE` fallback, so a natural-key conflict with `id = 0` silently no-ops (the same trap m0.10 fixed on `RouteSlotDao` with `@Insert(onConflict = REPLACE)`).
- `JournalWriterImpl` lives at `data/db/` (not `dao/`); bound as the `JournalWriter` in `di/Database.kt` (Koin `single<JournalWriterImpl>()`, m0.9) alongside the 7 DAO `factory` bindings.

The journal choke point (D8) composes `EventDao` + `CaptureDao` + allocator updates inside `AppDatabase.withWriteTransaction { ... }` — one write lane, one transaction, no partial states.

### D2 — Koin module structure: classic DSL (decision, spec §3.1 recommendation formalized)

**Decision: DSL modules** (`module { ... }` in a few files), **no annotation-based modules.**
- detekt-koin4-rules (58 active, Error severity) is tuned for DSL idioms; annotation modules would trigger the `AnnotationProcessorNotConfigured` informational report on every `@Module`/`@Single` unless `skipCheck: true` is flipped in `detekt.yml` — one config change to dodge a config change, and the DSL keeps the module graph visible in a handful of files (spec RC-5).
- `MixingDslAndAnnotations` / `MissingModuleAnnotation` gate is satisfied by picking one style.

Module inventory (flat, small, acyclic `includes` — none needed; one bootstrap list):
- `di/Database.kt` → `databaseModule`: `AppDatabase` **eager** `single(createdAtStart)` (the DB is the one justified eager singleton — within the ≤10 `ExcessiveCreatedAtStart` budget), DAO `factory`/`single`s, `JournalWriter` (D8) impl, repository `factory`/`single`s.
- `di/Species.kt` → `speciesModule`: `PokeApi` `single` (kotlinx-serialization, ktor defaults), `SpeciesCache` `single`, `SpeciesRepository` `single`.
- `di/Reference.kt` → `referenceModule`: per-region reference `single`s — fetch+cache loaders (PokeAPI → `noBackupFilesDir`), eager fetch at startup (D5).
- `di/Navigation.kt` → `navigationModule`: route-key providers / navigation composition factories (kept trivial in M0; M1 grows it).

Bootstrap: `NuzlinkApp : Application` (new file, registered in `AndroidManifest` via `android:name`) owns `startKoin { androidContext(this); modules(databaseModule, speciesModule, referenceModule, navigationModule) }`. `AndroidContextNotFromKoin` is satisfied by design (context enters the graph only through `startKoin`).

Binding conventions (recorded so M1+ contributors don't trip the 58 gates):
- `by inject()` only inside allowed supertypes (Activity/ViewModel); everything else **constructor injection** (`NoInjectDelegate`).
- Types named `*UseCase` / `*Command` / `*Handler` / `*Mapper` are `factory`, never `single` (`SingleForNonSharedDependency`). M0 defines none, but the convention is set now.
- No `get()`/`KoinApplication` access outside module definitions (`NoGetOutsideModuleDefinition`, `NoGlobalContextAccess`).
- Any test that `startKoin` must `stopKoin` in teardown (`MissingKoinStopInTest`).

### D3 — Package layout + domain-purity gate (decision: enable)

```
com.kronos.nuzlink
+-- NuzlinkApp.kt            // Application; startKoin
+-- MainActivity.kt          // → ui/shell (template screen removed)
+-- di/                      // Database.kt, Species.kt, Reference.kt, Navigation.kt
+-- domain/
|  +-- model/                // Playthrough, Player, Capture, Rule, Event, RouteSlot, PartnerLink;
|  |                         //   enums CaptureStatus, DeathReason, RuleEnforcement
|  +-- event/                // EventType vocabulary (D8), EventWriter contract, JournalWriter contract
|  +-- species/              // SpeciesRef + SpeciesSprites — domain-boundary types for the SpeciesRepository contract (landed m0.11, m0.12)
+-- data/
   +-- db/                   // Room entities, DAOs, AppDatabase, JournalWriter impl
   +-- species/              // SpeciesRepositoryImpl (sole implementor of the domain SpeciesRepository), file cache store
   +-- reference/            // fetch+cache reference loaders (PokeAPI → disk cache → per-region in-memory)
+-- ui/
   +-- theme/                // (exists)
   +-- shell/                // Nav3 back stack, routes, entryProvider, scene strategies, scaffold
```

Dependency direction `ui → domain ← data`; domain has **zero** `android.*`/`androidx.*` imports.

**Decision: enable the detekt domain-purity gate (landed m0.3 as `ForbiddenImport`).** Spec §3.3 left this to design.md: enable an import-restriction rule in `detekt.yml`, scoped so it reports on `app/src/main/java/**/domain/**` importing `android.`/`androidx.`. Rationale: single-module app — a stray platform import in `domain/` is otherwise invisible until it bites; the gate is the cheap insurance and makes the convention checkable rather than cultural. Landed form: `ForbiddenImport` — `PlatformImportRestriction` does not exist in detekt 2.0.0-alpha.6, so the design-time build-time check resolved to the available rule id; the deliberately-bad-import probe fired before the gate was relied on. Known limitation (accepted m0.3): `kotlinx.coroutines` (and other JVM libraries) transitively import `android.*`, so the domain package still cannot take coroutines — the gate enforces platform-SDK purity, not total platform independence.

### D4 — Species reference: file-backed curated cache (decision at spec §2.6 fork)

Spec §2.1 says reference data is *not* in the relational DB; §2.6 Option A allows "a dedicated cache table **or file store**." **Decision: file store** — keeps the frozen schema at exactly 7 tables (no cache-eviction semantics entangled in the gate), and the cache is cache-shaped (keyed files), not record-shaped.

- Store: one JSON file per species under `noBackupFilesDir/species_cache/` (path per `speciesId`), curated kotlinx-serialized record `SpeciesRef { speciesId: Int, name: String, sprites: SpeciesSprites, cachedAt: Long }` — `sprites` is the typed `@Serializable SpeciesSprites { front: String? = null, back: String? = null }` (both in `domain/species/SpeciesRef.kt`): `front` = the API's `frontDefault`, `back` = `backDefault`, `null` = no image for that orientation — the few sprite URLs the UI will draw, no bitmaps, never the whole pokekotlin sprites model (RC-3 immunity to `-pre` model churn).
- Lookup order (binding): **cache file → live `PokeApi` → degraded**. Success on the live path writes the cache file back.
- Degradation (never a crash): missing sprite URL → placeholder; cache read failure → fall through to live; live unreachable → capture still succeeds via the cached Gen-1 dex list (id + manual name entry when the cache is cold), and every `Capture` row's `speciesName` snapshot keeps existing data readable offline.
- Isolation (RC-3): only `data/species/SpeciesRepositoryImpl` imports `co.pokeapi.pokekotlin`; it is the sole implementor of the domain `SpeciesRepository` interface, its live seam is an injected `PokeApi` (production binding: `PokeApi.Default`, lands with the Koin wiring in m0.13), and the PokeApi→`SpeciesRef` mapping is private inside the impl; pokekotlin `PokeApi`/`PokemonVariety` types never cross the boundary. `SpeciesRef` uses the canonical National Dex id — same identity space as the (cached) Gen-1 dex list and `Capture.speciesId` (no mapping table, ever).
- No sprite *display* in M0 (URLs only). Staged for M1 (landed m0.12): the app-wide Coil 3 `ImageLoader` via `SingletonImageLoader.Factory` in `NuzlinkApp` and the `INTERNET` permission.

### D5 — Reference data: API-sourced from PokeAPI, cached to disk (pivot: bundling dropped)

PokeAPI is the **sole authority** for both references; nothing is bundled or authored in the app. Both references are fetched at runtime and cached to disk as derived, re-fetchable data.

- **Species reference (Kanto in M0):** the Gen-1 dex — National Dex id + name — fetched from `GET /generation/1/pokemon-dex`. Canonical National Dex id space: ids == `Capture.speciesId`, no mapping table ever. Cached to disk.
- **Location reference (Kanto in M0):** the Kanto location **name set** — PokeAPI `GET /location` entries filtered to `region == kanto` with a `generation-i` game_index. **Names only** — no `order`, no `kind`, no `next`: all walkthrough curation is dropped with the bundled files. Cached to disk.
- **Caching tier:** both are re-fetchable derived data → `noBackupFilesDir` (same tier as the species-DETAIL cache `SpeciesCache`, D4/m0.12). **Eager fetch at startup** warms the cache. Accepted trade: cold start (no cache + no network) ⇒ empty reference data / empty autocomplete — never a crash.
- **Loaders** (`data/reference/`): fetch via the injected `PokeApi` on cache miss (and at startup), parse with kotlinx-serialization, cache to disk, serve in-memory. No format-version envelope, no unknown-major rejection — that mechanism existed only to serve bundling and is gone. **One instance per region** for process lifetime (per-region Koin `single` in `referenceModule` — a fetch+cache loader, eager, not lazy); adding a region = that region's fetch parameters + one `single`, no loader code change.
- **Kanto content in M0:** fetch the Gen-1 dex (151) + the Kanto location set from PokeAPI. **Not data authoring** — there is no authored list to review; the content is whatever PokeAPI serves for the Gen-1 Kanto scope.
- **Distinct from the species-DETAIL cache (D4):** this species **list** (flat id + name) is separate from `SpeciesCache`/`SpeciesRef` (per-species sprites/fields, m0.12); same for locations (a name set, not per-entity detail). Both tiers sit in `noBackupFilesDir` but are independent stores: the list powers identity/autocomplete, the detail cache powers sprite/field resolution.

### D6 — Nav3 shell: one file owns navigation (RC-2 bound)

`ui/shell/` contains **one file** owning: the `@Serializable` route key objects, `rememberNavBackStack` state, the `entryProvider { entry<X> { ... } }` table, and the adaptive `SceneStrategy` list fed to `NavDisplay`. `MainActivity` composes the shell; `MainActivity` hosts no screen content itself beyond the shell + theme.

- **M0 route set:** a single root key (e.g. `Home`) rendering a placeholder screen (app title + empty state) — M1 replaces the content and adds routes; the entryProvider shape is already in place so that's a content swap, not a navigation change.
- Screens receive navigation **via constructor** (a navigation provider type defined in `ui/shell`), never a controller; no screen mutates the back stack (RC-2: churn in the alpha adaptive artifact becomes a one-file fix).
- Route keys are app-owned `@Serializable` value objects → navigation state survives process death without per-screen serialization code.
- Predictive back is default-on in 1.x; with the alpha adaptive artifact, transition regressions surface as animation glitches — bounded debug surface by the single-file rule (spec §6.6).

### D7 — Test foundation (RC-7 fix)

- **Delete** `src/test/.../ExampleUnitTest.kt` (dead JUnit4 — silently skipped, the trap). `src/androidTest/.../ExampleInstrumentedTest.kt` is replaced in M0 (task 7.2) by the shell smoke test + schema assertion, since the shell lands in the same milestone.
- **Kotest-only idiom** in `src/test` (JUnit platform already configured) — JVM specs for domain models/events and the file-backed stores; database behavior is NOT covered here (see the on-device suite below). Mocks: `mockk` (testImplementation) — the species-lookup spec mocks `PokeApi` directly.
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
- **On-device (androidTest, `room3-testing` already in `androidTestImplementation`):** v1 schema assertion test — build the real DB, assert the 7 tables + exact index set exist (this is the executable version of the gate; migration tests follow the same fixture pattern per D1.4). Runs via `:app:connectedDebugAndroidTest`; headless shells cannot reliably launch the AVD, so the on-device leg is gated by the human IDE run on Pixel_9 (established m0.7).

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
- **[RC-2 Nav3 alpha churn]** → single-file shell (D6); route keys app-owned; screens constructor-injected.
- **[RC-3 pokekotlin `-pre` drift]** → `SpeciesRepositoryImpl` isolation (D4); curated cache record, not library models.
- **[RC-4 enum/taxonomy regret]** → event types TEXT + code vocabulary (D8); death reasons additive enum (D1); rule params versioned JSON (D1).
- **[RC-5 detekt lock-in]** → D2/D3/D9 decisions made now, explicitly.
- **[RC-6 two write paths, one transaction]** → `JournalWriter` choke point + on-device invariant suite (D8/D7); raw event DAO access is a review-enforced convention (no `internal` visibility, m0.8).
- **[RC-7 test harness mismatch]** → dead test deleted; Kotest-only idiom for JVM specs; on-device JUnit4 suite for all database behavior (D7).
- **[RC-8 reference-cache staleness]** (formerly bundled-data versioning — superseded with bundling, D5) → reference data is re-fetchable derived data in `noBackupFilesDir`, re-fetched at startup (eager) and on cache miss; staleness is bounded by fetch cadence, and every `Capture` row keeps its name snapshot, so a stale cache degrades autocomplete only — it can never corrupt journal data.
- **[JVM driver choice]** → resolved at m0.7: no JVM driver — Room tests run on-device (`BundledSQLiteDriver`); the JVM `sqlite-bundled` path is the Room KMP route and is rejected (D7).
- **[File cache vs cache-table fork]** → file store chosen (D4) to keep the frozen schema at exactly 7 tables; trade-off: cache has no transactional coupling with the journal (acceptable — cache is best-effort by design and lookup degrades, never crashes).
- **[`order` keyword risk]** → build-time KSP check (D1.1); rename only surfaces if the build forces it, and would be flagged before schema freeze is declared.
- **[No device for androidTest]** → headless AVD launches unreliable; the on-device leg is gated by the human IDE run on Pixel_9, and the JVM gates (schema export + unit suite) never regress alone (D7).

## Migration Plan

- **v1 deployment is fresh-DB**: `CREATE DATABASE` on first launch; nothing to migrate. The v1 export JSON is committed the moment KSP generates it.
- **Rollback**: none needed (no production users, no server).
- **Future (v1→v2+)**: AutoMigration preferred (Room 3 supports it; schema files make it mechanical); hand-written `suspend migrate(SQLiteConnection)` only when AutoMigration can't express it; **every** migration ships with a `room3-testing` test building from the real v1 fixture (D7 pattern). Post-freeze, additive-only changes are the only cheap path; anything else re-opens the schema gate.

## Open Questions

- **`Event.correctsEventId` index**: not in the frozen index set; M3's original→correction adjacency query may want it. Additive-only in v2 — left out of v1 to keep the gate exactly as reviewed. (Flagged for Oracle.)
- **Exact seed payload field names** for the four seed event types beyond the `"v"` + entity-ref convention — M2/M3 will document per-type shapes; M0 only needs the mechanism + one round-tripped example.
- **Kanto location list completeness bar**: resolved by the API-sourced design (D5) — the location set is exactly what PokeAPI returns for the Kanto Gen-1 filter; no authoring bar remains.
- **`ExampleInstrumentedTest` fate**: resolved — replaced in M0 (task 7.2) by the shell smoke test + schema assertion, since the shell lands in the same milestone.
