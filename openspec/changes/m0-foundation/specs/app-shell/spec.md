# Spec Delta

## Purpose

Defines how the application is assembled and navigated: dependency-injection bootstrap, the package dependency convention every later epic inherits, and the navigation shell that owns all navigation state.

## ADDED Requirements

### Requirement: The app bootstraps its dependency graph from the application entry point
The application SHALL initialize its dependency graph exactly once at process start from the application class, providing the Android context into the graph. All features SHALL obtain their dependencies through the graph (constructor injection for plain objects; graph lookup only inside Android components allowed by the injected-context convention). Ad-hoc global state SHALL NOT be used as a dependency mechanism.

#### Scenario: Cold start resolves the graph
- **WHEN** the process starts
- **THEN** the dependency graph is initialized before any screen renders, and screens resolve their dependencies from it without manual construction

#### Scenario: Domain objects are not platform-bound
- **WHEN** a feature needs a domain service
- **THEN** it is injected by the graph via constructor, and the same service is obtainable from unit tests without an Android context

### Requirement: Package dependency direction is ui → domain ← data
The project SHALL maintain a package layout in which the domain layer holds no Android/platform UI imports (enforced by a static-analysis gate), data-layer modules implement domain interfaces, and UI consumes domain types only. Platform providers (Pokémon data, reference data) SHALL be wrapped so their types do not leak into domain or UI.

#### Scenario: A platform import in domain fails the build
- **WHEN** a source file in the domain package imports an Android framework type
- **THEN** the static-analysis gate reports an error and the build fails

#### Scenario: UI never sees provider types
- **WHEN** a screen or ViewModel requests species or reference data
- **THEN** it does so through a domain interface and sees only domain model types

### Requirement: The navigation shell owns all navigation state
The app SHALL have a root screen rendered through the Navigation 3 back-stack model. The back stack, route entry table, and single-pane scene strategy SHALL be owned by the `NuzlinkNavigation` composable in the top-level `navigation` package (files `Route.kt`, `NuzlinkNavigation.kt`, `HomeScreen.kt`); in M0 screens SHALL receive no navigation dependencies by constructor and SHALL NOT reach for a navigation controller or mutate the back stack themselves. Route keys SHALL be serializable value objects defined by the app — the `@Serializable sealed interface Route : NavKey` with its root key nested — so navigation state survives process death.

#### Scenario: Screens cannot mutate the back stack
- **WHEN** a screen wants to navigate
- **THEN** no navigation operation or back-stack reference reaches it through its constructor — the only route-to-screen mapping is the entry table inside `NuzlinkNavigation`; no screen holds or manipulates the back stack directly

#### Scenario: Route keys survive process death
- **WHEN** the process is restored
- **THEN** the navigation state is reconstructed from the serializable route keys without a custom serialization path per screen

### Requirement: The unit test idiom is Kotest on the JUnit platform
The unit test suite SHALL use Kotest specs on the JUnit platform. JUnit4 tests in the unit test source set are silently skipped by the harness, so no new test SHALL be written in JUnit4, and dead template tests SHALL be removed.

#### Scenario: Dead template test removed
- **WHEN** M0 is complete
- **THEN** the template JUnit4 unit test no longer exists and the unit test suite runs Kotest specs

#### Scenario: A spec that discovers an invariant is itself a test of the harness
- **WHEN** a Kotest spec asserts a journal invariant against an in-memory database
- **THEN** the spec executes (not silently skipped) and the suite reports it as a test
