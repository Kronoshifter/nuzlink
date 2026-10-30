package com.kronos.nuzlink.data.species

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.model.PokemonVariety
import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
import com.kronos.nuzlink.network.NetworkStatus
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/**
 * JVM Kotest spec for [PokemonRepositoryImpl] under the D5 contract: every lookup is a `Flow<NetworkStatus<PokemonRef>>` — Loading, then
 * Success on a cache hit or a live fetch (written back to the cache), Failure when the live leg throws. The live leg is
 * `PokeApi.getPokemonVariety`, stubbed with mockk — no network, no Android.
 */
class PokemonRepositoryImplSpec :
  StringSpec({
    val json = Json { ignoreUnknownKeys = true }

    "cache hit emits Success without consulting the network" {
      val store = newStore()
      val cached = ref(1, "bulbasaur", PokemonSprites(front = "https://sprites.test/1.png", back = null), 1_000L)
      store[PokemonCache.Key(1)] = cached
      // No stubbing of getPokemonVariety at all: an unstubbed call on the mock throws — additionally proving the live leg was never
      // touched.
      val api = mockk<PokeApi>()
      val repo = PokemonRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamPokemon(1).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Success).data shouldBe cached

      coVerify(exactly = 0) { api.getPokemonVariety(any()) }
    }

    "cache miss fetches live, writes back to the cache, and emits Success" {
      val store = newStore()
      // The live response for dex id 2 is the model-complete fixture re-keyed to that species (id 2 / "ivysaur"): the write-back can only
      // land on the looked-up key, 2.
      val decoded = json.decodeFromString<PokemonVariety>(pokemonFixture(2, "ivysaur", "\"https://sprites.test/back/2.png\""))
      val api = mockk<PokeApi>()
      coEvery { api.getPokemonVariety(2) } returns decoded
      val repo = PokemonRepositoryImpl(store, api, Dispatchers.IO)

      val statuses = runBlocking { repo.streamPokemon(2).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      // Assert against the DECODED fixture values, not full-record equality — cachedAt is dynamic.
      (statuses.last() as NetworkStatus.Success).data.let { result ->
        result.pokemonId shouldBe decoded.id
        result.speciesId shouldBe decoded.id
        result.name shouldBe decoded.name
        result.sprites shouldBe PokemonSprites(front = decoded.sprites.frontDefault, back = decoded.sprites.backDefault)

        // Write-back landed on disk under the same key the lookup used.
        store[PokemonCache.Key(2)] shouldBe result
      }
    }

    "a failing live lookup emits Failure without propagating and without a tombstone" {
      val store = newStore()
      val cause = IllegalStateException("404 not found")
      val api = mockk<PokeApi>()
      coEvery { api.getPokemonVariety(3) } throws cause
      val repo = PokemonRepositoryImpl(store, api, Dispatchers.IO)

      // Collection completes — the failure is emitted as a value, never propagated out of the flow.
      val statuses = runBlocking { repo.streamPokemon(3).toList() }

      statuses.first() shouldBe NetworkStatus.Loading
      (statuses.last() as NetworkStatus.Failure).error shouldBe cause

      store[PokemonCache.Key(3)] shouldBe null // no tombstone: a live miss is never written back
    }
  })

private fun newStore(): PokemonCache = PokemonCache(createTempDirectory("pokemon-repo-test"), jsonForTest())

/** Minimal but model-complete PokeAPI /pokemon/{id} response; backUrl interpolates the quoted URL or null. */
private fun pokemonFixture(id: Int, name: String, backUrl: String): String =
  """
  {
    "id": $id,
    "name": "$name",
    "baseExperience": 64,
    "height": 7,
    "isDefault": true,
    "order": 1,
    "weight": 69,
    "species": { "id": $id, "name": "$name", "url": "https://pokeapi.co/api/v2/pokemon-species/$id/" },
    "abilities": [],
    "forms": [],
    "gameIndices": [],
    "heldItems": [],
    "moves": [],
    "stats": [],
    "types": [],
    "pastTypes": [],
    "pastAbilities": [],
    "cries": { "latest": "https://pokeapi.co/cries/latest/$id.ogg", "legacy": "https://pokeapi.co/cries/legacy/$id.ogg" },
    "sprites": {
      "frontDefault": "https://sprites.test/1.png",
      "backDefault": $backUrl,
      "frontShiny": null,
      "backShiny": null,
      "frontFemale": null,
      "backFemale": null,
      "frontShinyFemale": null,
      "backShinyFemale": null,
      "other": { "dreamWorld": {}, "home": {}, "official-artwork": {}, "showdown": {} },
      "versions": {
        "generation-i": { "red-blue": {}, "yellow": {} },
        "generation-ii": { "crystal": {}, "gold": {}, "silver": {} },
        "generation-iii": { "emerald": {}, "firered-leafgreen": {}, "ruby-sapphire": {} },
        "generation-iv": { "diamond-pearl": {}, "heartgold-soulsilver": {}, "platinum": {} },
        "generation-v": { "black-white": { "animated": {} } },
        "generation-vi": { "omegaruby-alphasapphire": {}, "x-y": {} },
        "generation-vii": { "icons": {}, "ultra-sun-ultra-moon": {} },
        "generation-viii": { "icons": {} }
      }
    }
  }
  """
    .trimIndent()

private fun ref(id: Int, name: String, sprites: PokemonSprites, cachedAt: Long): PokemonRef =
  PokemonRef(pokemonId = id, speciesId = id, name = name, sprites = sprites, cachedAt = cachedAt)

private fun jsonForTest(): Json = Json { ignoreUnknownKeys = true }
