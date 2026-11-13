package com.kronos.nuzlink.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device spec for the `pokemon` reference-cache DAO (m0.17): the composite `["pokemonId", "versionId"]` primary key lets the same bare
 * `pokemonId` coexist across two `versionId` partitions — the regression these composite keys exist for — with per-partition timestamps,
 * global and per-version `getOldestTimestamp` for the TTL math, and per-family clears.
 */
@RunWith(AndroidJUnit4::class)
class PokemonDaoTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  private val dao
    get() = databaseRule.database.pokemonDao()

  private val bulbasaurRed =
    PokemonEntity(
      pokemonId = 1,
      versionId = 1,
      speciesId = 4487,
      name = "Bulbasaur",
      front = "1_red.png",
      back = null,
      timestamp = 1_700_001_000L,
    )
  private val charmanderRed =
    PokemonEntity(
      pokemonId = 4,
      versionId = 1,
      speciesId = 4490,
      name = "Charmander",
      front = "4_red.png",
      back = null,
      timestamp = 1_700_001_100L,
    )
  private val bulbasaurBlue =
    PokemonEntity(
      pokemonId = 1,
      versionId = 2,
      speciesId = 4487,
      name = "Bulbasaur",
      front = "1_blue.png",
      back = null,
      timestamp = 1_700_002_000L,
    )

  @Test
  fun batchUpsertRoundTripsWithTimestamps() {
    runBlocking {
      dao.upsertPokemon(listOf(bulbasaurRed, charmanderRed))
      assertEquals(listOf(bulbasaurRed, charmanderRed), dao.observePokemonByVersion(1).first())
      assertEquals(2, dao.getPokemonCount())
      assertEquals(2, dao.getPokemonCountByVersion(1))
    }
  }

  @Test
  fun observePokemonByVersionScopesToOnePartition() {
    runBlocking {
      dao.upsertPokemon(listOf(bulbasaurRed, charmanderRed, bulbasaurBlue))
      assertEquals(listOf(bulbasaurRed, charmanderRed), dao.observePokemonByVersion(1).first())
      assertEquals(listOf(bulbasaurBlue), dao.observePokemonByVersion(2).first())
      assertEquals(emptyList<PokemonEntity>(), dao.observePokemonByVersion(99).first())
      assertEquals(3, dao.getPokemonCount())
    }
  }

  @Test
  fun sameBarePokemonIdCoexistsAcrossTwoVersionPartitions() {
    runBlocking {
      dao.upsertPokemon(listOf(bulbasaurRed))
      dao.upsertPokemon(listOf(bulbasaurBlue))
      val partitionOne = dao.observePokemonByVersion(1).first()
      val partitionTwo = dao.observePokemonByVersion(2).first()
      assertEquals(listOf(bulbasaurRed), partitionOne)
      assertEquals(listOf(bulbasaurBlue), partitionTwo)
      assertEquals(1, partitionOne.single().pokemonId)
      assertEquals(1, partitionTwo.single().pokemonId)
      assertEquals(1, partitionOne.single().versionId)
      assertEquals(2, partitionTwo.single().versionId)
      assertEquals(2, dao.getPokemonCount())
    }
  }

  @Test
  fun perPartitionClearLeavesOnlyTheOtherPartition() {
    runBlocking {
      dao.upsertPokemon(listOf(bulbasaurRed, charmanderRed, bulbasaurBlue))
      dao.clearPokemonByVersion(1)
      assertEquals(listOf(bulbasaurBlue), dao.observePokemonByVersion(2).first())
      assertEquals(emptyList<PokemonEntity>(), dao.observePokemonByVersion(1).first())
      assertEquals(1, dao.getPokemonCount())
    }
  }

  @Test
  fun oldestTimestampFeedsTheTtlMathAndClearAllLeavesFamilyEmpty() {
    runBlocking {
      assertNull(dao.getOldestTimestamp())
      dao.upsertPokemon(listOf(bulbasaurRed, charmanderRed, bulbasaurBlue))
      assertEquals(1_700_001_000L, dao.getOldestTimestamp())
      assertEquals(1_700_001_000L, dao.getOldestTimestampByVersion(1))
      assertEquals(1_700_002_000L, dao.getOldestTimestampByVersion(2))
      dao.clearAllPokemon()
      assertEquals(emptyList<PokemonEntity>(), dao.observePokemonByVersion(1).first())
      assertEquals(0, dao.getPokemonCount())
      assertNull(dao.getOldestTimestamp())
    }
  }
}
