package com.kronos.nuzlink.data.version

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import co.pokeapi.pokekotlin.model.Generation
import co.pokeapi.pokekotlin.model.Handle
import co.pokeapi.pokekotlin.model.Language
import co.pokeapi.pokekotlin.model.Name
import co.pokeapi.pokekotlin.model.PaginatedList
import co.pokeapi.pokekotlin.model.Version
import co.pokeapi.pokekotlin.model.VersionGroup
import com.kronos.nuzlink.data.db.cache.dao.VersionDao
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import com.kronos.nuzlink.domain.version.VersionRef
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
 * JVM Kotest spec for [VersionRepositoryImpl]: `streamVersions` is a `Flow<NetworkStatus<List<VersionRef>>>` combining the cache's observe
 * flow with the sync state — Success from a warm partition, Loading while empty, Failure when the live leg throws. The live leg is
 * `PokeApi.getVersionList`, stubbed with mockk — no network, no Android, no Room (the DAO is mocked).
 *
 * The impl resolves `Handle<T>.get()` through the companion singleton (`import PokeApi.Default.get`), so every handle fetch is stubbed on
 * `mockkObject(PokeApi.Default)` — one answer per specific handle instance, since `get` is generic and type-erased at runtime.
 */
class VersionRepositoryImplSpec :
  StringSpec({
    "streamVersions: a warm cache emits Success without consulting the network" {
      val dao = mockk<VersionDao>()
      every { dao.observeAllVersions() } returns flowOf(listOf(entity(1, "Red")))
      // No getVersionList stub exists at all: an unstubbed call on the strict mock throws — additionally proving the live leg was never
      // touched.
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      // `combine` never completes while the state flow is alive — take the first emission instead of collecting.
      val status = repo.streamVersions().first()

      (status as NetworkStatus.Success).data shouldBe listOf(ref(1, "Red"))

      coVerify(exactly = 0) { api.getVersionList(any(), any()) }
    }

    "streamVersions: an empty cache emits Loading without consulting the network" {
      val dao = mockk<VersionDao>()
      every { dao.observeAllVersions() } returns flowOf(emptyList<VersionEntity>())
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      // `combine` never completes while the state flow is alive — take the first emission instead of collecting.
      val status = repo.streamVersions().first()

      status shouldBe NetworkStatus.Loading

      coVerify(exactly = 0) { api.getVersionList(any(), any()) }
    }

    "syncVersions: a miss clears, paginates, maps every version, and saves to the cache" {
      mockkObject(PokeApi.Default)
      val dao = mockk<VersionDao>()
      coEvery { dao.getVersionCount() } returns 0 // empty partition — also expired (no rows), so clear runs as a no-op pass
      coEvery { dao.getOldestTimestamp() } returns null
      coEvery { dao.clearAllVersions() } returns Unit
      val saved = slot<List<VersionEntity>>()
      coEvery { dao.upsertVersions(capture(saved)) } returns Unit
      // Post-sync state of the partition as observed: one row.
      every { dao.observeAllVersions() } returns flowOf(listOf(entity(1, "Red")))

      val redHandle = mockVersion(id = 1, enName = "Red", generationId = 1)

      val page = mockk<PaginatedList.Named<Version>>()
      every { page.next } returns null
      every { page.results } returns listOf(redHandle)

      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } returns page
      val repo = newRepo(dao, api)

      repo.syncVersions(false)

      // The sync landed Success on the shared state; the stream now combines it with the observed partition.
      val status = repo.streamVersions().first()
      (status as NetworkStatus.Success).data shouldBe listOf(ref(1, "Red"))

      // English display name wins over the slug; versionGroupId and generationId derive from the version's group handle.
      saved.captured.single().let { entity ->
        entity.id shouldBe 1
        entity.name shouldBe "Red"
        entity.versionGroupId shouldBe 1
        entity.generationId shouldBe 1
      }

      coVerify(exactly = 1) { dao.clearAllVersions() }
      coVerify(exactly = 1) { api.getVersionList(0, 20) }
    }

    "syncVersions: pagination advances the offset until next == null and fans out every page's handles" {
      mockkObject(PokeApi.Default)
      val dao = mockk<VersionDao>()
      coEvery { dao.getVersionCount() } returns 0
      coEvery { dao.getOldestTimestamp() } returns null
      coEvery { dao.clearAllVersions() } returns Unit
      coEvery { dao.upsertVersions(any()) } returns Unit

      val redHandle = mockVersion(id = 1, enName = "Red", generationId = 1)
      val greenHandle = mockVersion(id = 2, enName = "Green", generationId = 1)

      val page1 = mockk<PaginatedList.Named<Version>>()
      every { page1.next } returns "https://pokeapi.co/api/v2/version?offset=20"
      every { page1.results } returns listOf(redHandle)

      val page2 = mockk<PaginatedList.Named<Version>>()
      every { page2.next } returns null
      every { page2.results } returns listOf(greenHandle)

      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } returns page1
      coEvery { api.getVersionList(20, 20) } returns page2
      val repo = newRepo(dao, api)

      repo.syncVersions(false)

      // The offset advanced: page 2 was fetched at (20, 20), and each page exactly once.
      coVerify(exactly = 1) { api.getVersionList(0, 20) }
      coVerify(exactly = 1) { api.getVersionList(20, 20) }

      // Two pages were collected and upserted.
      coVerify(exactly = 2) { dao.upsertVersions(any()) }
    }

    "syncVersions: a stale partition clears before refetching" {
      mockkObject(PokeApi.Default)
      val dao = mockk<VersionDao>()
      coEvery { dao.getVersionCount() } returns 3 // not empty — staleness alone must trigger the refetch
      coEvery { dao.getOldestTimestamp() } returns System.currentTimeMillis() - (25L * 60 * 60 * 1000)
      coEvery { dao.clearAllVersions() } returns Unit
      val saved = slot<List<VersionEntity>>()
      coEvery { dao.upsertVersions(capture(saved)) } returns Unit

      val redHandle = mockVersion(id = 1, enName = "Red", generationId = 1)

      val page = mockk<PaginatedList.Named<Version>>()
      every { page.next } returns null
      every { page.results } returns listOf(redHandle)

      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } returns page
      val repo = newRepo(dao, api)

      repo.syncVersions(false)

      coVerify(exactly = 1) { dao.clearAllVersions() }
      saved.captured.map { it.id } shouldBe listOf(1)
    }

    "syncVersions: a warm, unexpired partition skips the network entirely" {
      val dao = mockk<VersionDao>()
      coEvery { dao.getVersionCount() } returns 3
      coEvery { dao.getOldestTimestamp() } returns System.currentTimeMillis()
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      repo.syncVersions(false)

      coVerify(exactly = 0) { api.getVersionList(any(), any()) }
      coVerify(exactly = 0) { dao.clearAllVersions() }
    }

    "syncVersions: a failing live lookup lands in Failure without propagating" {
      val dao = mockk<VersionDao>()
      coEvery { dao.getVersionCount() } returns 0
      coEvery { dao.getOldestTimestamp() } returns null
      coEvery { dao.clearAllVersions() } returns Unit
      every { dao.observeAllVersions() } returns flowOf(emptyList<VersionEntity>())

      val cause = IllegalStateException("502 bad gateway")
      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } throws cause
      val repo = newRepo(dao, api)

      repo.syncVersions(false)

      // The failure is emitted as a value, never propagated out of the flow — take the first emission.
      val status = repo.streamVersions().first()

      (status as NetworkStatus.Failure).error shouldBe cause
    }
  })

private fun newRepo(dao: VersionDao, api: PokeApi) = VersionRepositoryImpl(VersionCache(dao, Dispatchers.IO), api, Dispatchers.IO)

private fun ref(id: Int, name: String) = VersionRef(id = id, name = name, versionGroupId = 1, generationId = 1)

private fun entity(id: Int, name: String) = VersionEntity(id = id, name = name, versionGroupId = 1, generationId = 1, timestamp = 0L)

/**
 * A list-page handle for one pokekotlin [Version], with its full fetch chain stubbed on the `PokeApi.Default` companion singleton:
 * `handle.get()` yields a Version whose `versionGroup.get()` carries the generation handle — the two ids [VersionRepositoryImpl] derives
 * `versionGroupId` / `generationId` from, and whose English display name feeds the ref's `name`.
 */
private suspend fun mockVersion(id: Int, enName: String, generationId: Int): Handle.Named<Version> {
  val handle = mockk<Handle.Named<Version>>()
  every { handle.id } returns id

  val langHandle = mockk<Handle.Named<Language>>()
  every { langHandle.name } returns "en"

  val nameEntry = mockk<Name>()
  every { nameEntry.language } returns langHandle
  every { nameEntry.name } returns enName

  val generationHandle = mockk<Handle.Named<Generation>>()
  every { generationHandle.id } returns generationId

  val group = mockk<VersionGroup>()
  every { group.id } returns 1
  every { group.generation } returns generationHandle

  val groupHandle = mockk<Handle.Named<VersionGroup>>()
  with(PokeApi.Default) { coEvery { groupHandle.get() } returns group }

  val version = mockk<Version>()
  every { version.id } returns id
  every { version.versionGroup } returns groupHandle
  every { version.names } returns listOf(nameEntry)

  coEvery { handle.get() } returns version

  return handle
}
