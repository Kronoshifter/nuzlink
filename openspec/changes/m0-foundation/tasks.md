# Tasks

## 1. Bootstrap & conventions

- [x] 1.1 Create `NuzlinkApp : Application` with `startKoin { androidContext(this); modules(databaseModule, speciesModule, referenceModule, navigationModule) }`, register it in `AndroidManifest` (`android:name`), and create the four `di/` module files seeded per design D2 (filled by later tasks) — verify: `./gradlew :app:assembleDebug` passes and the app launches the template screen with Koin bootstrapped
- [x] 1.2 Delete the dead JUnit4 `ExampleUnitTest.kt` (silently skipped by the JUnit-platform harness) and add a minimal Kotest spec proving the platform executes Kotest specs — verify: `./gradlew :app:testDebugUnitTest` reports the new spec as executed, not skipped
- [x] 1.3 Enable the detekt domain-purity gate (design D3): configure `ForbiddenImport` in `detekt.yml` for `app/src/main/java/**/domain/**` importing `android.`/`androidx.` — verify: a temporary (uncommitted) domain file with an `androidx` import fails `:app:detekt`, and removing it passes (Known limitation accepted at m0.3: kotlinx.coroutines transitively imports android.* and stays excluded from domain/.)

## 2. Domain models (pure Kotlin, no platform imports)

- [x] 2.1 Create `domain/model/` with the seven entities (`Playthrough`, `Player`, `Capture`, `Rule`, `Event`, `RouteSlot`, `PartnerLink`) and enums `CaptureStatus { ALIVE, BOXED, DEAD }`, `DeathReason { BATTLE, LINK_FORCED, RELEASED, RULE_VIOLATION }`, `RuleEnforcement { ENFORCE, ADVISE }` mirroring design D1 field-for-field, plus the pure derivation helper `isSoulLink(playerCount) = playerCount >= 2` — verify: compiles clean and a Kotest spec pins the enum value sets, `DEAD`-terminal flagging, and the soul-link derivation (1→false, 2→true, 4→true)
- [x] 2.2 Create `domain/event/` with the seed `EventType` vocabulary (`capture.created`, `status.changed`, `correction.metadata`, `correction.status`) as a typed set over `String` keys, the `JournalWriter` contract (design D8), and the payload `"v": 1` versioning helper — verify: compiles clean and a Kotest spec round-trips a payload document and pins the four seed keys

## 3. Room v1 schema (the gate)

- [x] 3.1 Implement the seven Room entities + `AppDatabase(version = 1)` in `data/db/` with the exact D1 columns, FK actions, and index set — verify: KSP build passes (also proves the `order` column-name check, D1.1), the schema export lands in `app/schemas/` and is committed, and the exported JSON matches D1 table-for-table/column-for-column/index-for-index
- [x] 3.2 On-device Room test fixture: JUnit4 `AppDatabaseFixtureTest` + reusable `AppDatabaseRule` in `src/androidTest` (per-test `Room.inMemoryDatabaseBuilder<AppDatabase>(context).setDriver(BundledSQLiteDriver())`, closed in `@After`) per official Room testing guidance for non-KMP Room — the JVM `sqlite-bundled` path is the Room KMP route and is rejected — verify: `./gradlew :app:assembleDebugAndroidTest` compiles and `./gradlew :app:connectedDebugAndroidTest` passes on-device (human IDE run, Pixel_9)
- [x] 3.3 Implement the DAO layer per design D1.3 (all `suspend`; plain `interface`s, no `internal` — choke-point rules review-enforced) — verify: build passes and a fixture-based on-device JUnit4 round-trip spec (`DaoRoundTripTest`) exercises an insert+read on every table

## 4. Journal choke point & invariants

- [x] 4.1 Implement `JournalWriter` over `AppDatabase.withWriteTransaction` (design D8): `append` (allocate seq → insert rows → insert event → advance allocator, one transaction), `patchCurrentState`, `updateMetadata` — verify: build passes and an on-device JUnit4 spec proves atomicity (event row + `nextEventSeq` advance commit together; no partial state observable)
- [x] 4.2 Write the on-device JUnit4 journal-invariant suite (`JournalInvariantTest`) covering all eight design D7 invariants (gapless unique seq; single-transaction append; status correction appends+patches; metadata correction in-place; journal rows never deleted; solo-run link-table isolation; slot uniqueness + derived membership; renumber round-trip) — verify: all eight tests pass under `./gradlew :app:connectedDebugAndroidTest` on-device

## 5. Species reference (offline-first)

- [x] 5.1 Implement the file-backed `SpeciesCache` (`noBackupFilesDir/species_cache/`, curated `SpeciesRef { speciesId, name, sprites, cachedAt }`, per-species JSON files) — verify: Kotest spec (temp dir) proves hit/miss/write-back and that a corrupt cache file degrades to a miss without throwing
- [x] 5.2 Implement the `SpeciesRepository` impl (`SpeciesRepositoryImpl` in `data/species`, the only file importing `co.pokeapi.pokekotlin`) using the injected `PokeApi` directly (PokeApi→`SpeciesRef` mapping private inside the impl; `SpeciesRef`/`SpeciesSprites` in `domain/species/`) with the cache → live → degraded order and cache write-back on live success — verify: build passes, `grep -r "pokekotlin" app/src/main/java --include=*.kt` shows imports only in `SpeciesRepositoryImpl.kt`, and a Kotest spec exercises the lookup order with a mockk-mocked `PokeApi`
- [x] 5.3 Wire `speciesModule` (design D2: `PokeApi` single, store single, repository factory) — verify: a Koin Kotest spec resolves `SpeciesRepository` from the graph (with `stopKoin` in teardown) and `:app:detekt` passes

## 6. Reference data: API-sourced + cached (Kanto)

- [ ] 6.1 ~~Author `app/src/main/assets/reference/kanto/dex.json` (full Gen-1 dex, 151 entries, National Dex ids, `{major:1,minor:0}` version) and `locations.json` (flat, gap-free ordered, name-keyed, `kind` vocabulary, `next` holding names) — verify: Kotest specs assert 151 entries with contiguous ids 1..151, gap-free `order`, and that every `next` entry names an existing location~~. **Superseded** (D5 pivot to API-sourced + cached reference data): no bundled reference files are authored — the bundled files (m0.14) are void and being deleted; the Gen-1 dex (id+name) + Kanto location name set are now fetched from PokeAPI and cached to `noBackupFilesDir` (m0.15).
- [ ] 6.2 Implement the API-sourced reference loaders (fetch the Gen-1 dex — id+name — via `GET /generation/1/pokemon-dex` and the Kanto location name set — `GET /location` filtered to `region == kanto` + `generation-i` game_index; cache to `noBackupFilesDir`; per-region Koin `single`s in `referenceModule`; eager fetch at startup) — verify: Kotest specs prove fetch+cache round-trip, offline/absent-cache handling, and same-region-same-instance (Koin, with `stopKoin` in teardown)

## 7. Nav3 shell & on-device gate

- [ ] 7.1 Implement the single-file `ui/shell` (design D6): `@Serializable` route keys, `rememberNavBackStack`, `entryProvider`, adaptive scene strategies, constructor-injected navigation, placeholder `Home` root screen; point `MainActivity` at the shell and remove the template screen — verify: build passes and the app launches showing the shell root
- [ ] 7.2 Add androidTest coverage (design D7): v1 schema assertion on the real database via `room3-testing` (7 tables + exact index set) and a shell smoke test; replace the template `ExampleInstrumentedTest` — verify: tests compile for `:app:assembleDebugAndroidTest`; on a device `./gradlew :app:connectedDebugAndroidTest` passes (if no device is available, record the pending run on the bead; the gate then rests on the schema export + JVM suite)

## 8. Integration gate

- [ ] 8.1 Run the full local quality gate and close out the milestone: `./gradlew :app:ktfmtCheck :app:detekt :app:testDebugUnitTest :app:assembleDebug` all green, schema export committed, no template code left, M0 invariants (D7) all passing — verify: the gate commands pass in one run and the changed-file list matches the design impact surface
