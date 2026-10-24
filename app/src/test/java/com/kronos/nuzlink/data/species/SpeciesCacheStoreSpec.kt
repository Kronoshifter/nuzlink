package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.domain.species.SpeciesRef
import com.kronos.nuzlink.domain.species.SpeciesSprites
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json

/**
 * Behavioral contract of [SpeciesCacheStore] (design D4): per-species JSON files under the base dir; every read failure degrades to a plain
 * miss — never a throw.
 */
class SpeciesCacheStoreSpec :
  StringSpec({
    val json = Json { ignoreUnknownKeys = true }

    "save then load round-trips all four fields at the documented file path" {
      val store = SpeciesCacheStore(createTempDirectory("species-cache-test"), json)
      val ref =
        SpeciesRef(
          speciesId = 1,
          name = "Bulbasaur",
          sprites = SpeciesSprites(front = "https://example.com/1.png", back = null),
          cachedAt = 42L,
        )

      store.save(ref)

      Files.isRegularFile(store.fileFor(1)) shouldBe true
      store.load(1) shouldBe ref
    }

    "load of a never-saved species id is a miss" {
      val store = SpeciesCacheStore(createTempDirectory("species-cache-test"), json)

      store.load(99) shouldBe null
    }

    "a corrupt cache file degrades to a miss without throwing" {
      val store = SpeciesCacheStore(createTempDirectory("species-cache-test"), json)
      store.save(SpeciesRef(speciesId = 4, name = "Charmander", sprites = SpeciesSprites(front = null, back = null), cachedAt = 7L))

      store.fileFor(4).writeText("not-json{{{")

      store.load(4) shouldBe null
    }

    "a record whose speciesId disagrees with the file key is a miss" {
      val store = SpeciesCacheStore(createTempDirectory("species-cache-test"), json)

      store.fileFor(7).writeText("""{"speciesId":9,"name":"Mewtwo","sprites":{"front":null,"back":null},"cachedAt":1}""")

      store.load(7) shouldBe null
    }
  })
