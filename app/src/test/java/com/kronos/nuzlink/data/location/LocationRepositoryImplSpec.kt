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
import com.kronos.nuzlink.data.db.cache.dao.LocationDao
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import com.kronos.nuzlink.domain.location.LocationRef
import com.kronos.nuzlink.network.NetworkStatus
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/**
 * JVM Kotest spec for [LocationRepositoryImpl]: `streamAllLocationsByVersion` is a `Flow<NetworkStatus<List<LocationRef>>>` combining the
 * version partition's observe flow with the sync state — Success from a warm partition, Loading while empty, Failure when the live leg
 * throws. The live leg is `PokeApi.getVersion` → region handles → location handles, all stubbed with mockk — no network, no Android, no
 * Room (the DAO is mocked).
 *
 * The impl resolves `Handle<T>.get()` through the companion singleton (`import PokeApi.Default.get`), so every handle fetch is stubbed on
 * `mockkObject(PokeApi.Default)` — one answer per specific handle instance, since `get` is generic and type-erased at runtime.
 */
class LocationRepositoryImplSpec :
  StringSpec({
    "streamAllLocationsByVersion: a warm partition emits Success without consulting the network" {
      val dao = mockk<LocationDao>()
      every { dao.observeLocationsByVersion(1) } returns flowOf(listOf(entity(67, 1, "Celadon City")))
      // No getVersion stub exists at all: an unstubbed call on the strict mock throws — additionally proving the live leg was never
      // touched.
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      // `combine` never completes while the state flow is alive — take the first emission instead of collecting.
      val status = repo.streamAllLocationsByVersion(1).first()

      (status as NetworkStatus.Success).data shouldBe listOf(ref(67, 1, "Celadon City"))

      coVerify(exactly = 0) { api.getVersion(any()) }
    }

    "streamAllLocationsByVersion: an empty partition emits Loading without consulting the network" {
      val dao = mockk<LocationDao>()
      every { dao.observeLocationsByVersion(1) } returns flowOf(emptyList<LocationEntity>())
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      // `combine` never completes while the state flow is alive — take the first emission instead of collecting.
      val status = repo.streamAllLocationsByVersion(1).first()

      status shouldBe NetworkStatus.Loading

      coVerify(exactly = 0) { api.getVersion(any()) }
    }

    "sync: a miss clears the partition, fetches regions and locations, filters by generation, and saves" {
      val dao = mockk<LocationDao>()
      coEvery { dao.getLocationCountByVersion(1) } returns 0 // empty partition — also expired (no rows), so clear runs as a no-op pass
      coEvery { dao.getOldestTimestampByVersion(1) } returns null
      coEvery { dao.clearLocationsByVersion(1) } returns Unit
      val saved = slot<List<LocationEntity>>()
      coEvery { dao.upsertLocations(capture(saved)) } returns Unit
      // Post-sync state of the partition as observed: one row.
      every { dao.observeLocationsByVersion(1) } returns flowOf(listOf(entity(67, 1, "Celadon City")))

      val (api, regionHandle) = mockLiveLeg()

      val celadon = mockLocation(id = 67, enName = "Celadon City", generationId = 1)
      // Generation 2 — must be filtered out against the version's generation (1).
      val vermilion = mockLocation(id = 4, enName = "Vermilion City", generationId = 2)

      stubRegion(regionHandle, listOf(celadon, vermilion))

      val repo = newRepo(dao, api)

      repo.syncLocationsByVersion(1, false)

      // The sync landed Success on the shared state; the stream now combines it with the observed partition.
      val status = repo.streamAllLocationsByVersion(1).first()
      (status as NetworkStatus.Success).data shouldBe listOf(ref(67, 1, "Celadon City"))

      // The generation-2 location was fetched but filtered out; only the matching one was saved, with its English display name.
      val savedEntity = saved.captured.single()
      savedEntity.id shouldBe 67
      savedEntity.versionId shouldBe 1
      savedEntity.name shouldBe "Celadon City"
      coVerify(exactly = 1) { dao.clearLocationsByVersion(1) }
      coVerify(exactly = 1) { api.getVersion(1) }
    }

    "sync: a warm, unexpired partition skips the network entirely" {
      val dao = mockk<LocationDao>()
      coEvery { dao.getLocationCountByVersion(1) } returns 2
      coEvery { dao.getOldestTimestampByVersion(1) } returns System.currentTimeMillis()
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      repo.syncLocationsByVersion(1, false)

      coVerify(exactly = 0) { api.getVersion(any()) }
      coVerify(exactly = 0) { dao.clearLocationsByVersion(1) }
    }

    "sync: a failing live lookup lands in Failure without propagating" {
      val dao = mockk<LocationDao>()
      coEvery { dao.getLocationCountByVersion(1) } returns 0
      coEvery { dao.getOldestTimestampByVersion(1) } returns null
      coEvery { dao.clearLocationsByVersion(1) } returns Unit
      every { dao.observeLocationsByVersion(1) } returns flowOf(emptyList<LocationEntity>())

      val cause = IllegalStateException("502 bad gateway")
      val api = mockk<PokeApi>()
      coEvery { api.getVersion(1) } throws cause
      val repo = newRepo(dao, api)

      repo.syncLocationsByVersion(1, false)

      // The failure is emitted as a value, never propagated out of the flow — take the first emission.
      val status = repo.streamAllLocationsByVersion(1).first()

      (status as NetworkStatus.Failure).error shouldBe cause
    }
  })

private fun newRepo(dao: LocationDao, api: PokeApi) = LocationRepositoryImpl(LocationCache(dao, Dispatchers.IO), api, Dispatchers.IO)

private fun ref(id: Int, versionId: Int, name: String) = LocationRef(id = id, versionId = versionId, name = name)

private fun entity(id: Int, versionId: Int, name: String) =
  LocationEntity(id = id, versionId = versionId, name = name, timestamp = System.currentTimeMillis())

/**
 * The live leg's entry point: a `PokeApi` whose `getVersion(1)` yields a Version whose `versionGroup.get()` carries the version's
 * generation handle (id 1) and a single region handle — returned alongside that region handle for further stubbing.
 */
private suspend fun mockLiveLeg(): Pair<PokeApi, Handle.Named<Region>> {
  mockkObject(PokeApi.Default)

  val generationHandle = mockk<Handle.Named<Generation>>()
  every { generationHandle.id } returns 1

  val regionHandle = mockk<Handle.Named<Region>>()

  val group = mockk<VersionGroup>()
  every { group.generation } returns generationHandle
  every { group.regions } returns listOf(regionHandle)

  val groupHandle = mockk<Handle.Named<VersionGroup>>()
  // The implementation imports `PokeApi.Default.get` as an extension, so a bare call inside `coEvery` collides with
  // MockKMatcherScope's own `get(String)` operator; the stub goes through the same wrapper below.
  coEvery { fetchVersionGroup(groupHandle) } returns group

  val version = mockk<Version>()
  every { version.versionGroup } returns groupHandle

  val api = mockk<PokeApi>()
  coEvery { api.getVersion(1) } returns version

  return api to regionHandle
}

/** Stubs `regionHandle.get()` to yield a Region exposing the given location handles. */
private suspend fun stubRegion(regionHandle: Handle.Named<Region>, locationHandles: List<Handle.Named<Location>>) {
  val region = mockk<Region>()
  every { region.locations } returns locationHandles

  coEvery { fetchRegion(regionHandle) } returns region
}

/**
 * A location handle with its full fetch chain stubbed on the `PokeApi.Default` companion singleton: `handle.get()` yields a Location with
 * an English display name and exactly one game index whose generation id decides the version-generation filter.
 */
private suspend fun mockLocation(id: Int, enName: String, generationId: Int): Handle.Named<Location> {
  val handle = mockk<Handle.Named<Location>>()

  val langHandle = mockk<Handle.Named<Language>>()
  every { langHandle.name } returns "en"

  val nameEntry = mockk<Name>()
  every { nameEntry.language } returns langHandle
  every { nameEntry.name } returns enName

  val gameIndexGeneration = mockk<Handle.Named<Generation>>()
  every { gameIndexGeneration.id } returns generationId

  val gameIndex = mockk<GenerationGameIndex>()
  every { gameIndex.generation } returns gameIndexGeneration

  val location = mockk<Location>()
  every { location.id } returns id
  every { location.names } returns listOf(nameEntry)
  every { location.gameIndices } returns listOf(gameIndex)

  coEvery { fetchLocation(handle) } returns location

  return handle
}

private suspend fun fetchVersionGroup(handle: Handle.Named<VersionGroup>): VersionGroup = handle.get()

private suspend fun fetchRegion(handle: Handle.Named<Region>): Region = handle.get()

private suspend fun fetchLocation(handle: Handle.Named<Location>): Location = handle.get()
