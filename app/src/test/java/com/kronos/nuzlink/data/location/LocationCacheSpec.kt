package com.kronos.nuzlink.data.location

import com.kronos.nuzlink.domain.location.LocationRef
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json

/**
 * Behavioral contract of [LocationCache] as a `Cache<LocationRef, LocationCache.Key>`: one JSON file per location under the base dir; every
 * read failure degrades to a plain miss — never a throw.
 */
class LocationCacheSpec :
  StringSpec({
    val json = Json { ignoreUnknownKeys = true }

    "save then load round-trips all fields at the documented file path" {
      val baseDir = createTempDirectory("location-cache-test")
      val store = LocationCache(baseDir, json)
      val ref = LocationRef(id = 67, name = "Celadon City")

      store[LocationCache.Key(67)] = ref

      Files.isRegularFile(baseDir.resolve("location-67.json")) shouldBe true
      store[LocationCache.Key(67)] shouldBe ref
    }

    "load of a never-saved key is a miss" {
      val store = LocationCache(createTempDirectory("location-cache-test"), json)

      store[LocationCache.Key(99)] shouldBe null
    }

    "a corrupt cache file degrades to a miss without throwing" {
      val baseDir = createTempDirectory("location-cache-test")
      val store = LocationCache(baseDir, json)
      store[LocationCache.Key(4)] = LocationRef(id = 4, name = "Vermilion City")

      baseDir.resolve("location-4.json").writeText("not-json{{{")

      store[LocationCache.Key(4)] shouldBe null
    }

    "a record whose id disagrees with the key is a miss" {
      val baseDir = createTempDirectory("location-cache-test")
      val store = LocationCache(baseDir, json)

      baseDir.resolve("location-7.json").writeText("""{"id":9,"name":"Mewtwo"}""")

      store[LocationCache.Key(7)] shouldBe null
    }

    "a non-positive key is a miss" {
      val store = LocationCache(createTempDirectory("location-cache-test"), json)

      store[LocationCache.Key(0)] shouldBe null
      store[LocationCache.Key(-1)] shouldBe null
    }
  })
