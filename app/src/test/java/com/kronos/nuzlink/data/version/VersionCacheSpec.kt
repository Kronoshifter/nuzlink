package com.kronos.nuzlink.data.version

import com.kronos.nuzlink.domain.version.VersionRef
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json

/**
 * Behavioral contract of [VersionCache] as a `Cache<List<VersionRef>, VersionCache.Key>`: the whole version list is one JSON file under the
 * base dir; every read failure degrades to a plain miss — never a throw.
 */
class VersionCacheSpec :
  StringSpec({
    val json = Json { ignoreUnknownKeys = true }

    "save then load round-trips all fields at the documented file path" {
      val baseDir = createTempDirectory("version-cache-test")
      val store = VersionCache(baseDir, json)
      val refs = listOf(VersionRef(id = 1, name = "Red", versionGroupId = 1))

      store[VersionCache.Key] = refs

      Files.isRegularFile(baseDir.resolve("versions.json")) shouldBe true
      store[VersionCache.Key] shouldBe refs
    }

    "load of a never-saved key is a miss" {
      val store = VersionCache(createTempDirectory("version-cache-test"), json)

      store[VersionCache.Key] shouldBe null
    }

    "a corrupt cache file degrades to a miss without throwing" {
      val baseDir = createTempDirectory("version-cache-test")
      val store = VersionCache(baseDir, json)
      store[VersionCache.Key] = listOf(VersionRef(id = 1, name = "Red", versionGroupId = 1))

      baseDir.resolve("versions.json").writeText("not-json{{{")

      store[VersionCache.Key] shouldBe null
    }
  })
