package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json

/**
 * Behavioral contract of [PokemonCache] as a `Cache<PokemonRef, PokemonCache.Key>`: one JSON file per pokemon under the base dir; every
 * read failure degrades to a plain miss — never a throw.
 */
class PokemonCacheSpec :
  StringSpec({
    val json = Json { ignoreUnknownKeys = true }

    "save then load round-trips all fields at the documented file path" {
      val baseDir = createTempDirectory("pokemon-cache-test")
      val store = PokemonCache(baseDir, json)
      val ref =
        PokemonRef(
          pokemonId = 1,
          speciesId = 1,
          name = "Bulbasaur",
          sprites = PokemonSprites(front = "https://example.com/1.png", back = null),
          cachedAt = 42L,
        )

      store[PokemonCache.Key(1)] = ref

      Files.isRegularFile(baseDir.resolve("pokemon-1.json")) shouldBe true
      store[PokemonCache.Key(1)] shouldBe ref
    }

    "a record whose speciesId differs from its pokemonId round-trips on the pokemonId key" {
      val store = PokemonCache(createTempDirectory("pokemon-cache-test"), json)
      val ref =
        PokemonRef(pokemonId = 7, speciesId = 5, name = "Chansey", sprites = PokemonSprites(front = null, back = null), cachedAt = 3L)

      store[PokemonCache.Key(7)] = ref

      store[PokemonCache.Key(7)] shouldBe ref
    }

    "load of a never-saved key is a miss" {
      val store = PokemonCache(createTempDirectory("pokemon-cache-test"), json)

      store[PokemonCache.Key(99)] shouldBe null
    }

    "a corrupt cache file degrades to a miss without throwing" {
      val baseDir = createTempDirectory("pokemon-cache-test")
      val store = PokemonCache(baseDir, json)
      val ref =
        PokemonRef(pokemonId = 4, speciesId = 4, name = "Charmander", sprites = PokemonSprites(front = null, back = null), cachedAt = 7L)
      store[PokemonCache.Key(4)] = ref

      baseDir.resolve("pokemon-4.json").writeText("not-json{{{")

      store[PokemonCache.Key(4)] shouldBe null
    }

    "a record whose pokemonId disagrees with the key is a miss" {
      val baseDir = createTempDirectory("pokemon-cache-test")
      val store = PokemonCache(baseDir, json)

      baseDir
        .resolve("pokemon-7.json")
        .writeText("""{"pokemonId":9,"speciesId":9,"name":"Mewtwo","sprites":{"front":null,"back":null},"cachedAt":1}""")

      store[PokemonCache.Key(7)] shouldBe null
    }

    "a record whose speciesId disagrees with the key but whose pokemonId matches is a hit" {
      val baseDir = createTempDirectory("pokemon-cache-test")
      val store = PokemonCache(baseDir, json)

      baseDir
        .resolve("pokemon-7.json")
        .writeText("""{"pokemonId":7,"speciesId":99,"name":"Mew","sprites":{"front":null,"back":null},"cachedAt":1}""")

      store[PokemonCache.Key(7)] shouldBe
        PokemonRef(pokemonId = 7, speciesId = 99, name = "Mew", sprites = PokemonSprites(front = null, back = null), cachedAt = 1L)
    }

    "a non-positive key is a miss without touching the filesystem" {
      val store = PokemonCache(createTempDirectory("pokemon-cache-test"), json)

      store[PokemonCache.Key(0)] shouldBe null
      store[PokemonCache.Key(-1)] shouldBe null
    }
  })
