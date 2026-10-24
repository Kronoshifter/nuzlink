package com.kronos.nuzlink.data.species

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.model.PokemonVariety
import com.kronos.nuzlink.domain.species.SpeciesRef
import com.kronos.nuzlink.domain.species.SpeciesSprites
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/**
 * JVM Kotest spec for [SpeciesRepositoryImpl] (lookup order: cache → live → degraded) and its sprite-curation contract. The live leg is
 * `PokeApi.getPokemonVariety` directly, stubbed with mockk — no network, no Android.
 */
class SpeciesRepositoryImplSpec :
  StringSpec({
    val json = Json { ignoreUnknownKeys = true }

    "cache hit returns the cached record without consulting live" {
      val store = newStore()
      val cached = ref(1, "bulbasaur", SpeciesSprites(front = "https://sprites.test/1.png", back = null), 1_000L)
      store.save(cached)
      // No stubbing of getPokemonVariety at all: an unstubbed call on the mock throws — additionally proving the live leg was never
      // touched.
      val api = mockk<PokeApi>()
      val repo = SpeciesRepositoryImpl(store, api)

      repo.getSpecies(1) shouldBe cached

      coVerify(exactly = 0) { api.getPokemonVariety(any()) }
    }

    "cache miss with live success returns the mapped record and writes it back to the store" {
      val store = newStore()
      // The live response for dex id 2 is the model-complete fixture re-keyed to that species (id 2 / "ivysaur"): save() persists under
      // ref.speciesId and load(key) rejects a record whose speciesId disagrees with its file key, so the write-back can only land on key 2.
      val decoded =
        json.decodeFromString<PokemonVariety>(
          pokemonFixture("\"https://sprites.test/back/2.png\"")
            .replaceFirst("\"id\": 1", "\"id\": 2")
            .replaceFirst("\"name\": \"bulbasaur\"", "\"name\": \"ivysaur\"")
        )
      val api = mockk<PokeApi>()
      coEvery { api.getPokemonVariety(2) } returns decoded
      val repo = SpeciesRepositoryImpl(store, api)

      val result = runBlocking { repo.getSpecies(2) }.shouldNotBeNull()

      // Assert against the DECODED fixture values (speciesId = fixture id, name = fixture name), not full-record equality — cachedAt is
      // dynamic.
      result.speciesId shouldBe decoded.id
      result.name shouldBe decoded.name

      result.sprites shouldBe SpeciesSprites(front = decoded.sprites.frontDefault, back = decoded.sprites.backDefault)

      val saved = store.load(2).shouldNotBeNull() // write-back landed on disk under the same key the lookup used
      saved.speciesId shouldBe decoded.id
      saved.name shouldBe decoded.name
      saved.sprites shouldBe result.sprites
    }

    "a failing live lookup degrades to null without propagating and without a tombstone" {
      val store = newStore()
      val api = mockk<PokeApi>()
      coEvery { api.getPokemonVariety(3) } throws IllegalStateException("404 not found")
      val repo = SpeciesRepositoryImpl(store, api)

      runBlocking { repo.getSpecies(3) }.shouldBeNull()
      store.load(3).shouldBeNull() // no tombstone: a live miss is never written back
    }

    "the live mapping curates sprites to non-null front/back URLs only" {
      val store = newStore()
      val api = mockk<PokeApi>()
      coEvery { api.getPokemonVariety(10) } returns
        json.decodeFromString<PokemonVariety>(pokemonFixture(backUrl = "\"https://sprites.test/back/1.png\""))
      coEvery { api.getPokemonVariety(11) } returns json.decodeFromString<PokemonVariety>(pokemonFixture(backUrl = "null"))
      val repo = SpeciesRepositoryImpl(store, api)

      val both = runBlocking { repo.getSpecies(10) }.shouldNotBeNull()
      both.sprites shouldBe SpeciesSprites(front = "https://sprites.test/1.png", back = "https://sprites.test/back/1.png")

      val frontOnly = runBlocking { repo.getSpecies(11) }.shouldNotBeNull()
      frontOnly.sprites.front shouldBe "https://sprites.test/1.png" // the curated front URL survives
      frontOnly.sprites.back shouldBe null // no back image for this orientation — null, not a missing-key story
    }
  })

private fun newStore(): SpeciesCacheStore = SpeciesCacheStore(createTempDirectory("species-repo-test"), jsonForTest())

/** Minimal but model-complete PokeAPI /pokemon/1 response; backUrl interpolates the quoted URL or null. */
private fun pokemonFixture(backUrl: String): String =
  """
  {
    "id": 1,
    "name": "bulbasaur",
    "baseExperience": 64,
    "height": 7,
    "isDefault": true,
    "order": 1,
    "weight": 69,
    "species": { "name": "bulbasaur", "url": "https://pokeapi.co/api/v2/pokemon-species/1/" },
    "abilities": [],
    "forms": [],
    "gameIndices": [],
    "heldItems": [],
    "moves": [],
    "stats": [],
    "types": [],
    "pastTypes": [],
    "pastAbilities": [],
    "cries": { "latest": "https://pokeapi.co/cries/latest/1.ogg", "legacy": "https://pokeapi.co/cries/legacy/1.ogg" },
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

private fun ref(speciesId: Int, name: String, sprites: SpeciesSprites, cachedAt: Long): SpeciesRef =
  SpeciesRef(speciesId = speciesId, name = name, sprites = sprites, cachedAt = cachedAt)

private fun jsonForTest(): Json = Json { ignoreUnknownKeys = true }
