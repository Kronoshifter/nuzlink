package com.kronos.nuzlink.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device spec for the `location` reference-cache DAO (m0.17): the composite `["id", "versionId"]` primary key lets the same bare
 * location `id` coexist across two `versionId` partitions — the regression these composite keys exist for — while every read is pinned to
 * one partition and each partition carries its own `timestamp` for the TTL math.
 */
@RunWith(AndroidJUnit4::class)
class LocationDaoTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  private val dao
    get() = databaseRule.database.locationDao()

  private val kantoPallet = LocationEntity(id = 1, versionId = 1, name = "Kanto Pallet Town", timestamp = 1_700_001_000L)
  private val kantoViridian = LocationEntity(id = 2, versionId = 1, name = "Kanto Viridian City", timestamp = 1_700_002_000L)
  private val johtoPallet = LocationEntity(id = 1, versionId = 2, name = "Johto Pallet Town", timestamp = 1_700_003_000L)

  @Test
  fun batchUpsertRoundTripsWithTimestamps() {
    runBlocking {
      dao.upsertLocations(listOf(kantoPallet, kantoViridian))
      assertEquals(listOf(kantoPallet, kantoViridian), dao.observeLocationsByVersion(1).first())
      assertEquals(2, dao.getLocationCount())
      assertEquals(2, dao.getLocationCountByVersion(1))
    }
  }

  @Test
  fun observeLocationsByVersionScopesToOnePartition() {
    runBlocking {
      dao.upsertLocations(listOf(kantoPallet, kantoViridian, johtoPallet))
      assertEquals(listOf(kantoPallet, kantoViridian), dao.observeLocationsByVersion(1).first())
      assertEquals(listOf(johtoPallet), dao.observeLocationsByVersion(2).first())
      assertEquals(emptyList<LocationEntity>(), dao.observeLocationsByVersion(99).first())
      assertEquals(3, dao.getLocationCount())
    }
  }

  @Test
  fun sameBareIdCoexistsAcrossTwoVersionPartitions() {
    runBlocking {
      dao.upsertLocations(listOf(kantoPallet))
      dao.upsertLocations(listOf(johtoPallet))
      val partitionOne = dao.observeLocationsByVersion(1).first()
      val partitionTwo = dao.observeLocationsByVersion(2).first()
      assertEquals(listOf(kantoPallet), partitionOne)
      assertEquals(listOf(johtoPallet), partitionTwo)
      assertEquals(1, partitionOne.single().id)
      assertEquals(1, partitionTwo.single().id)
      assertEquals(1, partitionOne.single().versionId)
      assertEquals(2, partitionTwo.single().versionId)
      assertEquals(2, dao.getLocationCount())
    }
  }

  @Test
  fun perPartitionClearLeavesOnlyTheOtherPartition() {
    runBlocking {
      dao.upsertLocations(listOf(kantoPallet, kantoViridian, johtoPallet))
      dao.clearLocationsByVersion(1)
      assertEquals(listOf(johtoPallet), dao.observeLocationsByVersion(2).first())
      assertEquals(emptyList<LocationEntity>(), dao.observeLocationsByVersion(1).first())
      assertEquals(1, dao.getLocationCount())
    }
  }

  @Test
  fun oldestTimestampPerPartitionFeedsTheTtlMathAndClearAllLeavesFamilyEmpty() {
    runBlocking {
      assertNull(dao.getOldestTimestampByVersion(1))
      dao.upsertLocations(listOf(kantoPallet, kantoViridian, johtoPallet))
      assertEquals(1_700_001_000L, dao.getOldestTimestampByVersion(1))
      assertEquals(1_700_003_000L, dao.getOldestTimestampByVersion(2))
      dao.clearAllLocations()
      assertEquals(emptyList<LocationEntity>(), dao.observeLocationsByVersion(1).first())
      assertEquals(0, dao.getLocationCount())
      assertNull(dao.getOldestTimestampByVersion(2))
    }
  }
}
