package com.kronos.nuzlink.data.location

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import co.pokeapi.pokekotlin.model.Generation
import co.pokeapi.pokekotlin.model.GenerationGameIndex
import co.pokeapi.pokekotlin.model.Handle
import co.pokeapi.pokekotlin.model.Language
import co.pokeapi.pokekotlin.model.Location
import co.pokeapi.pokekotlin.model.Name
import co.pokeapi.pokekotlin.model.Region
import co.pokeapi.pokekotlin.model.Version
import co.pokeapi.pokekotlin.model.VersionGroup
import com.kronos.nuzlink.domain.location.LocationRef
import com.kronos.nuzlink.network.NetworkStatus
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/**
 * JVM Kotest spec for [LocationRepositoryImpl]: both lookups are `Flow<NetworkStatus>` — Loading, then Success on a cache hit or a live
 * fetch (written back to the keyed [LocationCache]), Failure when the live leg throws. The live legs are `PokeApi.getVersion` /
 * `PokeApi.getLocation`, stubbed with mockk — no network, no Android.
 *
 * The impl resolves `Handle<T>.get()` through the companion singleton (`import PokeApi.Default.get`), so the fan-out handles are stubbed on
 * `mockkObject(PokeApi.Default)` — one answer per specific handle instance, since `get` is generic and type-erased at runtime.
 */
class LocationRepositoryImplSpec :
  StringSpec({
    // The companion object is a shared singleton; instrument it once for the whole spec instead of per test.
    mockkObject(PokeApi.Default)

    "streamLocation: a cache hit emits Success without consulting the network" {
      val store = newStore()
      val cached = LocationRef(id = 67, name = "Celadon City")
      store[LocationCache.Key(67)] = cached
      // No stubbing of getLocation at all: an unstubbed call on the mock throws — additionally proving the live leg was never touched.
      val api = mockk<PokeApi>()
      val repo = LocationRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamLocation(1, 67).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Success).data shouldBe cached

      coVerify(exactly = 0) { api.getLocation(67) }
    }

    "streamLocation: a cache miss fetches live, writes back to the keyed cache, and emits Success" {
      val store = newStore()
      val api = mockk<PokeApi>()
      coEvery { api.getLocation(67) } returns celadon()
      val repo = LocationRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamLocation(1, 67).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Success).data shouldBe LocationRef(id = 67, name = "Celadon City")

      // Write-back landed on disk under the same key the lookup used.
      store[LocationCache.Key(67)] shouldBe LocationRef(id = 67, name = "Celadon City")
    }

    "streamLocation: a failing live lookup emits Failure without propagating and without a tombstone" {
      val store = newStore()
      val cause = IllegalStateException("404 not found")
      val api = mockk<PokeApi>()
      coEvery { api.getLocation(67) } throws cause
      val repo = LocationRepositoryImpl(store, api, Dispatchers.IO)

      // Collection completes — the failure is emitted as a value, never propagated out of the flow.
      val statuses = runBlocking { repo.streamLocation(1, 67).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Failure).error shouldBe cause

      store[LocationCache.Key(67)] shouldBe null // no tombstone: a live miss is never written back
    }

    "streamAllLocationsByVersion: the bounded fan-out filters by generation, maps English names, and writes back to the keyed cache" {
      val store = newStore()

      val versionGroupHandle = mockk<Handle.Named<VersionGroup>>()
      val regionHandle = mockk<Handle.Named<Region>>()
      val celadonHandle = mockk<Handle.Named<Location>>()
      val canalaveHandle = mockk<Handle.Named<Location>>()
      coEvery { versionGroupHandle.get() } returns redBlue(regionHandle, generation(1))
      // Region 1 is Kanto; its location list carries the gen-i Celadon City (id 67) and a gen-iv-only Canalave City (id 1) as the exclusion
      // case.
      coEvery { regionHandle.get() } returns kanto(listOf(celadonHandle, canalaveHandle))
      coEvery { celadonHandle.get() } returns celadon()
      coEvery { canalaveHandle.get() } returns canalave()

      val api = mockk<PokeApi>()
      coEvery { api.getVersion(1) } returns redBlueVersion(versionGroupHandle)
      val repo = LocationRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamAllLocationsByVersion(1).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      // Canalave City (gen-iv only) is filtered out under version group 1 (generation-i); Celadon City keeps its English display name.
      (statuses.last() as NetworkStatus.Success).data shouldBe listOf(LocationRef(id = 67, name = "Celadon City"))

      // The bulk read-through populated the keyed cache: a subsequent streamLocation hits it without a network call.
      store[LocationCache.Key(67)] shouldBe LocationRef(id = 67, name = "Celadon City")
    }

    "streamAllLocationsByVersion: a failing lookup emits Failure without propagating" {
      val store = newStore()
      val cause = IllegalStateException("502 bad gateway")
      val api = mockk<PokeApi>()
      coEvery { api.getVersion(1) } throws cause
      val repo = LocationRepositoryImpl(store, api, Dispatchers.IO)

      // Collection completes — the failure is emitted as a value, never propagated out of the flow.
      val statuses = runBlocking { repo.streamAllLocationsByVersion(1).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Failure).error shouldBe cause
    }
  })

private fun newStore(): LocationCache = LocationCache(createTempDirectory("location-repo-test"), Json { ignoreUnknownKeys = true })

/** A localized name entry whose language is English — the one [Location.toLocationRef] picks for display. */
private fun enName(name: String): Name {
  val language = mockk<Handle.Named<Language>>()
  every { language.name } returns "en"
  return Name(name, language)
}

private fun generation(id: Int): Handle.Named<Generation> {
  val handle = mockk<Handle.Named<Generation>>()
  every { handle.id } returns id
  return handle
}

/** Location 67 — celadon-city: English display name "Celadon City"; game indices span generations i–iv, so it survives a gen-i filter. */
private fun celadon(): Location =
  Location(
    id = 67,
    name = "celadon-city",
    region = null,
    names = listOf(enName("Celadon City")),
    gameIndices =
      listOf(
        GenerationGameIndex(gameIndex = 7, generation = generation(1)),
        GenerationGameIndex(gameIndex = 7, generation = generation(2)),
        GenerationGameIndex(gameIndex = 7, generation = generation(3)),
        GenerationGameIndex(gameIndex = 7, generation = generation(4)),
      ),
    areas = emptyList(),
  )

/** Location 1 — canalave-city: gen-iv ONLY, so it is excluded under version group 1 (generation-i). */
private fun canalave(): Location =
  Location(
    id = 1,
    name = "canalave-city",
    region = null,
    names = listOf(enName("Canalave City")),
    gameIndices = listOf(GenerationGameIndex(gameIndex = 7, generation = generation(4))),
    areas = emptyList(),
  )

/** Region 1 — Kanto; the stubbed location handles drive the per-region fan-out. */
private fun kanto(locations: List<Handle.Named<Location>>): Region =
  Region(
    id = 1,
    name = "kanto",
    locations = locations,
    mainGeneration = null,
    names = emptyList(),
    pokedexes = emptyList(),
    versionGroups = emptyList(),
  )

/** Version group 1 — red-blue, generation-i; its `generation` id is the filter's right-hand side. */
private fun redBlue(region: Handle.Named<Region>, genI: Handle.Named<Generation>): VersionGroup =
  VersionGroup(
    id = 1,
    name = "red-blue",
    order = 0,
    generation = genI,
    moveLearnMethods = emptyList(),
    pokedexes = emptyList(),
    regions = listOf(region),
    versions = emptyList(),
  )

private fun redBlueVersion(versionGroup: Handle.Named<VersionGroup>): Version =
  Version(id = 1, name = "red-blue", names = emptyList(), versionGroup = versionGroup)
