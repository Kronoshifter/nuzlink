package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.data.DatabaseCache
import com.kronos.nuzlink.data.db.cache.dao.PokemonDao
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList

/**
 * JVM contract of [PokemonCache] over a mockk'd [PokemonDao]: upserts stamp a fresh `timestamp`, the version-partitioned observe flows map
 * entities to domain refs, and the TTL checks read through the DAO's per-version count / oldest-timestamp queries. No Room database here —
 * that leg is on-device.
 */
class PokemonCacheSpec :
  StringSpec({
    val dao = mockk<PokemonDao>()
    val cache = PokemonCache(dao, Dispatchers.IO)

    "save upserts an entity stamped with a fresh timestamp" {
      val slot = slot<PokemonEntity>()
      coEvery { dao.upsertPokemon(capture(slot)) } returns Unit
      val before = System.currentTimeMillis()

      cache.save(1, ref(1, 0, 1, "Bulbasaur"))

      val after = System.currentTimeMillis()
      val entity = slot.captured
      entity.pokemonId shouldBe 1
      entity.speciesId shouldBe 1
      entity.name shouldBe "Bulbasaur"
      entity.front shouldBe "https://sprites.test/1.png"
      entity.back shouldBe null
      (entity.timestamp in before..after) shouldBe true
    }

    "saveAll upserts every ref in one batch" {
      val slot = slot<List<PokemonEntity>>()
      coEvery { dao.upsertPokemons(capture(slot)) } returns Unit

      cache.saveAll(listOf(ref(1, 0, 1, "Bulbasaur"), ref(4, 0, 4, "Charmander")))

      slot.captured.map { it.pokemonId } shouldBe listOf(1, 4)
    }

    "stream maps the observed entity to its domain ref" {
      every { dao.observePokemon(1) } returns flowOf(entity(1, 0, 1, "Bulbasaur"))

      cache.stream(1).toList().single() shouldBe ref(1, 0, 1, "Bulbasaur")
    }

    "streamAll maps every observed entity in order" {
      every { dao.observeAllPokemon() } returns flowOf(listOf(entity(1, 0, 1, "Bulbasaur"), entity(4, 0, 4, "Charmander")))

      cache.streamAll().first().map { it.pokemonId } shouldBe listOf(1, 4)
    }

    "streamByVersion observes only the requested version's rows" {
      every { dao.observePokemonByVersion(1) } returns flowOf(listOf(entity(1, 1, 1, "Bulbasaur")))

      cache.streamByVersion(1).first() shouldBe listOf(ref(1, 1, 1, "Bulbasaur"))
    }

    "isEmpty and isEmptyByVersion read the table and partition counts" {
      coEvery { dao.getPokemonCount() } returns 0
      coEvery { dao.getPokemonCountByVersion(1) } returns 2

      cache.isEmpty() shouldBe true
      cache.isEmptyByVersion(1) shouldBe false
    }

    "isExpiredByVersion is true when the partition has never been saved" {
      coEvery { dao.getOldestTimestampByVersion(1) } returns null

      cache.isExpiredByVersion(1) shouldBe true
    }

    "isExpiredByVersion is false for a fresh partition and true once the 24h TTL lapses" {
      val now = System.currentTimeMillis()
      coEvery { dao.getOldestTimestampByVersion(1) } returns now
      cache.isExpiredByVersion(1) shouldBe false

      coEvery { dao.getOldestTimestampByVersion(1) } returns now - DatabaseCache.CACHE_TIMEOUT_MILLIS - 1
      cache.isExpiredByVersion(1) shouldBe true
    }

    "isExpiredByVersion reads the per-version oldest timestamp" {
      val now = System.currentTimeMillis()
      coEvery { dao.getOldestTimestampByVersion(1) } returns now - DatabaseCache.CACHE_TIMEOUT_MILLIS - 1

      cache.isExpiredByVersion(1) shouldBe true

      coEvery { dao.getOldestTimestampByVersion(1) } returns now
      cache.isExpiredByVersion(1) shouldBe false
    }

    "clear delegates to the DAO, with and without a version scope" {
      coEvery { dao.clearAllPokemon() } returns Unit
      coEvery { dao.clearPokemonByVersion(1) } returns Unit
      run {
        cache.clear()
        cache.clearByVersion(1)
      }

      coVerify { dao.clearAllPokemon() }
      coVerify { dao.clearPokemonByVersion(1) }
    }
  })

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
    timestamp = 0L,
  )
