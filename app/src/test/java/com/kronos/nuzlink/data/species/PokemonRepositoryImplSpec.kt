package com.kronos.nuzlink.data.species

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import co.pokeapi.pokekotlin.model.Handle
import co.pokeapi.pokekotlin.model.Language
import co.pokeapi.pokekotlin.model.Name
import co.pokeapi.pokekotlin.model.Pokedex
import co.pokeapi.pokekotlin.model.PokemonEntry
import co.pokeapi.pokekotlin.model.PokemonSpecies
import co.pokeapi.pokekotlin.model.PokemonSpeciesVariety
import co.pokeapi.pokekotlin.model.PokemonSprites as PokeSprites
import co.pokeapi.pokekotlin.model.PokemonVariety
import co.pokeapi.pokekotlin.model.Version
import co.pokeapi.pokekotlin.model.VersionGroup
import com.kronos.nuzlink.data.db.cache.dao.PokemonDao
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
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
 * JVM Kotest spec for [PokemonRepositoryImpl]: `streamPokemonByVersion` is a `Flow<NetworkStatus<List<PokemonRef>>>` combining the version
 * partition's observe flow with the sync state — Success from a warm partition, Loading while empty, Failure when the live leg throws. The
 * live leg is `PokeApi.getVersion` → VersionGroup → Pokedexes → PokemonEntries → PokemonSpecies → PokemonVariety, all stubbed with mockk —
 * no network, no Android, no Room (the DAO is mocked).
 *
 * The impl resolves `Handle<T>.get()` through the companion singleton (`import PokeApi.Default.get`), so every handle fetch is stubbed on
 * `mockkObject(PokeApi.Default)` — one answer per specific handle instance, since `get` is generic and type-erased at runtime.
 */
class PokemonRepositoryImplSpec :
  StringSpec({
    "streamPokemonByVersion: a warm partition emits Success without consulting the network" {
      val dao = mockk<PokemonDao>()
      every { dao.observePokemonByVersion(1) } returns flowOf(listOf(entity(1, 1, 1, "Bulbasaur")))
      // No getVersion stub exists at all: an unstubbed call on the strict mock throws — additionally proving the live leg was never
      // touched.
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      val status = repo.streamPokemonByVersion(1).first()

      (status as NetworkStatus.Success).data shouldBe listOf(ref(1, 1, 1, "Bulbasaur"))

      coVerify(exactly = 0) { api.getVersion(any()) }
    }

    "streamPokemonByVersion: an empty partition emits Loading without consulting the network" {
      val dao = mockk<PokemonDao>()
      every { dao.observePokemonByVersion(1) } returns flowOf(emptyList<PokemonEntity>())
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      val status = repo.streamPokemonByVersion(1).first()

      status shouldBe NetworkStatus.Loading

      coVerify(exactly = 0) { api.getVersion(any()) }
    }

    "syncPokemonByVersion: a miss clears, fetches every pokedex in the version group, and saves the mapped pokemon to the cache" {
      mockkObject(PokeApi.Default)
      val dao = mockk<PokemonDao>()
      coEvery { dao.getPokemonCountByVersion(1) } returns 0 // empty partition
      coEvery { dao.getOldestTimestampByVersion(1) } returns null
      coEvery { dao.clearPokemonByVersion(1) } returns Unit
      val saved = slot<List<PokemonEntity>>()
      coEvery { dao.upsertPokemon(capture(saved)) } returns Unit
      // Post-sync state of the partition as observed: one row per pokemon.
      every { dao.observePokemonByVersion(1) } returns flowOf(listOf(entity(1, 1, 1, "Bulbasaur"), entity(4, 1, 2, "Ivysaur")))

      val (api, group) = mockLiveLeg()

      val pokedexHandleA = mockk<Handle.Named<Pokedex>>()
      val pokedexHandleB = mockk<Handle.Named<Pokedex>>()
      every { group.pokedexes } returns listOf(pokedexHandleA, pokedexHandleB)

      stubPokedex(pokedexHandleA, listOf(mockPokemonEntry(1, 1, "bulbasaur")))
      // The version group's second pokedex must be fetched too — not just its first.
      stubPokedex(pokedexHandleB, listOf(mockPokemonEntry(4, 2, "ivysaur")))

      val repo = newRepo(dao, api)

      repo.syncPokemonByVersion(1)

      val status = repo.streamPokemonByVersion(1).first()
      (status as NetworkStatus.Success).data shouldBe listOf(ref(1, 1, 1, "Bulbasaur"), ref(4, 1, 2, "Ivysaur"))

      // Pokemon from BOTH pokedexes landed in the cache, in dex order.
      saved.captured.map { it.pokemonId } shouldBe listOf(1, 4)
      saved.captured.map { it.speciesId } shouldBe listOf(1, 2)

      coVerify(exactly = 1) { dao.clearPokemonByVersion(1) }
      coVerify(exactly = 1) { api.getVersion(1) }
    }

    "syncPokemonByVersion: a pokemon shared by two pokedexes is cached once" {
      mockkObject(PokeApi.Default)
      val dao = mockk<PokemonDao>()
      coEvery { dao.getPokemonCountByVersion(1) } returns 0
      coEvery { dao.getOldestTimestampByVersion(1) } returns null
      coEvery { dao.clearPokemonByVersion(1) } returns Unit
      val saved = slot<List<PokemonEntity>>()
      coEvery { dao.upsertPokemon(capture(saved)) } returns Unit
      every { dao.observePokemonByVersion(1) } returns flowOf(listOf(entity(1, 1, 1, "Bulbasaur")))

      val (api, group) = mockLiveLeg()

      // Two distinct pokedexes, each referencing the same species — both entries resolve to the same variety id.
      val pokedexHandleA = mockk<Handle.Named<Pokedex>>()
      val pokedexHandleB = mockk<Handle.Named<Pokedex>>()
      every { group.pokedexes } returns listOf(pokedexHandleA, pokedexHandleB)

      stubPokedex(pokedexHandleA, listOf(mockPokemonEntry(1, 1, "bulbasaur")))
      stubPokedex(pokedexHandleB, listOf(mockPokemonEntry(1, 1, "bulbasaur")))

      val repo = newRepo(dao, api)

      repo.syncPokemonByVersion(1)

      saved.captured.map { it.pokemonId } shouldBe listOf(1)

      coVerify(exactly = 1) { api.getVersion(1) }
    }

    "syncPokemonByVersion: a warm, unexpired partition skips the network entirely" {
      val dao = mockk<PokemonDao>()
      coEvery { dao.getPokemonCountByVersion(1) } returns 2
      coEvery { dao.getOldestTimestampByVersion(1) } returns System.currentTimeMillis()
      val api = mockk<PokeApi>()
      val repo = newRepo(dao, api)

      repo.syncPokemonByVersion(1)

      coVerify(exactly = 0) { api.getVersion(any()) }
      coVerify(exactly = 0) { dao.clearPokemonByVersion(1) }
    }

    "syncPokemonByVersion: a failing live lookup lands in Failure without propagating" {
      val dao = mockk<PokemonDao>()
      coEvery { dao.getPokemonCountByVersion(1) } returns 0
      coEvery { dao.getOldestTimestampByVersion(1) } returns null
      coEvery { dao.clearPokemonByVersion(1) } returns Unit
      every { dao.observePokemonByVersion(1) } returns flowOf(emptyList<PokemonEntity>())

      val cause = IllegalStateException("502 bad gateway")
      val api = mockk<PokeApi>()
      coEvery { api.getVersion(1) } throws cause
      val repo = newRepo(dao, api)

      repo.syncPokemonByVersion(1)

      val status = repo.streamPokemonByVersion(1).first()

      (status as NetworkStatus.Failure).error shouldBe cause
    }
  })

private fun newRepo(dao: PokemonDao, api: PokeApi) = PokemonRepositoryImpl(PokemonCache(dao, Dispatchers.IO), api, Dispatchers.IO)

private fun ref(pokemonId: Int, versionId: Int, speciesId: Int, name: String) =
  PokemonRef(
    pokemonId = pokemonId,
    versionId = versionId,
    speciesId = speciesId,
    name = name,
    sprites = PokemonSprites(front = "https://sprites.test/$pokemonId.png", back = null),
  )

private fun entity(pokemonId: Int, versionId: Int, speciesId: Int, name: String) =
  PokemonEntity(
    pokemonId = pokemonId,
    versionId = versionId,
    speciesId = speciesId,
    name = name,
    front = "https://sprites.test/$pokemonId.png",
    back = null,
    timestamp = System.currentTimeMillis(),
  )

/**
 * The live leg's entry point: a `PokeApi` whose `getVersion(1)` yields a Version whose `versionGroup.get()` carries the version group —
 * returned alongside that group so callers can attach its pokedex handles.
 */
private suspend fun mockLiveLeg(): Pair<PokeApi, VersionGroup> {
  val group = mockk<VersionGroup>()

  val groupHandle = mockk<Handle.Named<VersionGroup>>()
  coEvery { groupHandle.get() } returns group

  val version = mockk<Version>()
  every { version.versionGroup } returns groupHandle

  val api = mockk<PokeApi>()
  coEvery { api.getVersion(1) } returns version

  return api to group
}

/** Stubs `pokedexHandle.get()` to yield a Pokedex exposing the given pokemon entries. */
private suspend fun stubPokedex(pokedexHandle: Handle.Named<Pokedex>, entries: List<PokemonEntry>) {
  val pokedex = mockk<Pokedex>()
  every { pokedex.pokemonEntries } returns entries

  coEvery { pokedexHandle.get() } returns pokedex
}

/**
 * A pokemon entry with its full fetch chain stubbed on the `PokeApi.Default` companion singleton: `pokemonSpecies.get()` yields a species
 * whose default variety's handle `get()` yields a PokemonVariety with the given id, name, species handle, and sprites.
 */
private suspend fun mockPokemonEntry(pokemonId: Int, speciesId: Int, name: String): PokemonEntry {
  val speciesHandle = mockk<Handle.Named<PokemonSpecies>>()
  // The impl derives PokemonRef.speciesId from the species handle's id.
  every { speciesHandle.id } returns speciesId

  val varietyHandle = mockk<Handle.Named<PokemonVariety>>()

  val sprites = mockk<PokeSprites>()
  every { sprites.frontDefault } returns "https://sprites.test/$pokemonId.png"
  every { sprites.backDefault } returns null

  val variety = mockk<PokemonVariety>()
  every { variety.id } returns pokemonId
  every { variety.name } returns name
  every { variety.species } returns speciesHandle
  every { variety.sprites } returns sprites

  coEvery { varietyHandle.get() } returns variety

  val langHandle = mockk<Handle.Named<Language>>()
  every { langHandle.name } returns "en"

  val nameEntry = mockk<Name>()
  every { nameEntry.language } returns langHandle
  every { nameEntry.name } returns name

  val species = mockk<PokemonSpecies>()
  every { species.varieties } returns listOf(PokemonSpeciesVariety(isDefault = true, variety = varietyHandle))
  // The impl resolves the display name from the species' localized names before falling back to the variety name.
  every { species.names } returns listOf(nameEntry)

  coEvery { speciesHandle.get() } returns species

  return PokemonEntry(entryNumber = pokemonId, pokemonSpecies = speciesHandle)
}
