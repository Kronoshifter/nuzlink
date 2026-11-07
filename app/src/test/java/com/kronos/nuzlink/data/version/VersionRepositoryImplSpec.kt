package com.kronos.nuzlink.data.version

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import co.pokeapi.pokekotlin.model.Handle
import co.pokeapi.pokekotlin.model.Language
import co.pokeapi.pokekotlin.model.Name
import co.pokeapi.pokekotlin.model.PaginatedList
import co.pokeapi.pokekotlin.model.Version
import co.pokeapi.pokekotlin.model.VersionGroup
import com.kronos.nuzlink.domain.version.VersionRef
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
 * JVM Kotest spec for [VersionRepositoryImpl]: `streamVersions` is a `Flow<NetworkStatus>` — Loading, then Success on a cache hit or a live
 * paginated fetch (written back to the single-list [VersionCache]), Failure when the live leg throws. The live leg is
 * `PokeApi.getVersionList`, stubbed with mockk — no network, no Android.
 *
 * The impl resolves `Handle<T>.get()` through the companion singleton (`import PokeApi.Default.get`), so the version handles are stubbed on
 * `mockkObject(PokeApi.Default)` — one answer per specific handle instance, since `get` is generic and type-erased at runtime.
 */
class VersionRepositoryImplSpec :
  StringSpec({
    // The companion object is a shared singleton; instrument it once for the whole spec instead of per test.
    mockkObject(PokeApi.Default)

    "streamVersions: a cache hit emits Success without consulting the network" {
      val store = newStore()
      val cached = listOf(VersionRef(id = 1, name = "Red", versionGroupId = 1))
      store[VersionCache.Key] = cached
      // No stubbing of getVersionList at all: an unstubbed call on the mock throws — additionally proving the live leg was never touched.
      val api = mockk<PokeApi>()
      val repo = VersionRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamVersions().toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Success).data shouldBe cached

      coVerify(exactly = 0) { api.getVersionList(any(), any()) }
    }

    "streamVersions: a cache miss fetches live, writes back to the list cache, and emits Success" {
      val store = newStore()

      val redHandle = mockk<Handle.Named<Version>>()
      every { redHandle.id } returns 1
      coEvery { redHandle.get() } returns redBlue(enName("Red"))

      val page = mockk<PaginatedList.Named<Version>>()
      every { page.count } returns 1
      every { page.next } returns null
      every { page.results } returns listOf(redHandle)

      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } returns page
      val repo = VersionRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamVersions().toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      // English display name wins over the slug; versionGroupId derives from the version's group handle id.
      (statuses.last() as NetworkStatus.Success).data shouldBe listOf(VersionRef(id = 1, name = "Red", versionGroupId = 1))

      // Write-back landed on disk under the marker key.
      store[VersionCache.Key] shouldBe listOf(VersionRef(id = 1, name = "Red", versionGroupId = 1))
    }

    "streamVersions: a failing live lookup emits Failure without propagating" {
      val store = newStore()
      val cause = IllegalStateException("502 bad gateway")
      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } throws cause
      val repo = VersionRepositoryImpl(store, api, Dispatchers.IO)

      // Collection completes — the failure is emitted as a value, never propagated out of the flow.
      val statuses = runBlocking { repo.streamVersions().toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Failure).error shouldBe cause
    }

    "streamVersions: pagination advances the offset until next == null and fans out every page's handles" {
      val store = newStore()

      val redHandle = mockk<Handle.Named<Version>>()
      every { redHandle.id } returns 1
      coEvery { redHandle.get() } returns redBlue(enName("Red"))
      val greenHandle = mockk<Handle.Named<Version>>()
      every { greenHandle.id } returns 2
      coEvery { greenHandle.get() } returns green(enName("Green"), versionGroup(1))

      val page1 = mockk<PaginatedList.Named<Version>>()
      every { page1.count } returns 2
      every { page1.previous } returns null
      every { page1.next } returns "https://pokeapi.co/api/v2/version?offset=20"
      every { page1.results } returns listOf(redHandle)

      val page2 = mockk<PaginatedList.Named<Version>>()
      every { page2.count } returns 2
      every { page2.previous } returns "https://pokeapi.co/api/v2/version?offset=0"
      every { page2.next } returns null
      every { page2.results } returns listOf(greenHandle)

      val api = mockk<PokeApi>()
      coEvery { api.getVersionList(0, 20) } returns page1
      coEvery { api.getVersionList(20, 20) } returns page2
      val repo = VersionRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamVersions().toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Success).data shouldBe
        listOf(
          VersionRef(id = 1, name = "Red", versionGroupId = 1),
          VersionRef(id = 2, name = "Green", versionGroupId = 1),
        )

      // The offset advanced: page 2 was fetched at (20, 20), and each page exactly once.
      coVerify(exactly = 1) { api.getVersionList(0, 20) }
      coVerify(exactly = 1) { api.getVersionList(20, 20) }

      store[VersionCache.Key] shouldBe
        listOf(
          VersionRef(id = 1, name = "Red", versionGroupId = 1),
          VersionRef(id = 2, name = "Green", versionGroupId = 1),
        )
    }
  })

private fun newStore(): VersionCache = VersionCache(createTempDirectory("version-repo-test"), Json { ignoreUnknownKeys = true })

/** A localized name entry whose language is English — the one [VersionRepositoryImpl] picks for display. */
private fun enName(name: String): Name {
  val language = mockk<Handle.Named<Language>>()
  every { language.name } returns "en"
  return Name(name, language)
}

private fun versionGroup(id: Int): Handle.Named<VersionGroup> {
  val handle = mockk<Handle.Named<VersionGroup>>()
  every { handle.id } returns id
  return handle
}

/** Version 1 — red-blue: English display name "Red", version group 1. */
private fun redBlue(name: Name, group: Handle.Named<VersionGroup> = versionGroup(1)): Version =
  Version(id = 1, name = "red-blue", names = listOf(name), versionGroup = group)

/** Version 2 — green: English display name "Green"; its group handle is explicit to pin the versionGroupId derivation. */
private fun green(name: Name, group: Handle.Named<VersionGroup>): Version =
  Version(id = 2, name = "green", names = listOf(name), versionGroup = group)
