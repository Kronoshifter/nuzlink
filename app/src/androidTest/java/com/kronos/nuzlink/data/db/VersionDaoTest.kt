package com.kronos.nuzlink.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device spec for the `version` reference-cache DAO (m0.17): batch upserts land with their `timestamp` column intact for the TTL math,
 * `getOldestTimestamp` feeds the eviction window, and `clearAllVersions` leaves the family empty.
 */
@RunWith(AndroidJUnit4::class)
class VersionDaoTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  private val dao
    get() = databaseRule.database.versionDao()

  @Test
  fun batchUpsertRoundTripsWithTimestamps() {
    val red = VersionEntity(id = 1, name = "Red", versionGroupId = 1, generationId = 1, timestamp = 1_700_000_100L)
    val blue = VersionEntity(id = 2, name = "Blue", versionGroupId = 1, generationId = 1, timestamp = 1_700_000_200L)
    val yellow = VersionEntity(id = 3, name = "Yellow", versionGroupId = 2, generationId = 1, timestamp = 1_700_000_300L)
    runBlocking {
      dao.upsertVersions(listOf(red, blue, yellow))
      assertEquals(listOf(red, blue, yellow), dao.observeAllVersions().first())
      assertEquals(3, dao.getVersionCount())
    }
  }

  @Test
  fun upsertReplacesOnPrimaryKey() {
    val red = VersionEntity(id = 1, name = "Red", versionGroupId = 1, generationId = 1, timestamp = 1_700_000_100L)
    val green = VersionEntity(id = 2, name = "Green", versionGroupId = 3, generationId = 2, timestamp = 1_700_000_400L)
    runBlocking {
      dao.upsertVersions(listOf(red, green))
      dao.upsertVersions(listOf(red.copy(name = "Red Version", timestamp = 1_700_000_900L)))
      val rows = dao.observeAllVersions().first()
      assertEquals(2, rows.size)
      assertEquals("Red Version", rows.first { it.id == 1 }.name)
      assertEquals(1_700_000_900L, rows.first { it.id == 1 }.timestamp)
      assertEquals(listOf(green), rows.filter { it.id == 2 })
      assertEquals(2, dao.getVersionCount())
    }
  }

  @Test
  fun oldestTimestampFeedsTheTtlMathAndClearLeavesFamilyEmpty() {
    runBlocking {
      assertNull(dao.getOldestTimestamp())
      dao.upsertVersions(
        listOf(
          VersionEntity(id = 1, name = "Red", versionGroupId = 1, generationId = 1, timestamp = 1_700_000_100L),
          VersionEntity(id = 2, name = "Blue", versionGroupId = 1, generationId = 1, timestamp = 1_700_000_500L),
        )
      )
      assertEquals(1_700_000_100L, dao.getOldestTimestamp())
      dao.clearAllVersions()
      assertEquals(emptyList<VersionEntity>(), dao.observeAllVersions().first())
      assertEquals(0, dao.getVersionCount())
      assertNull(dao.getOldestTimestamp())
    }
  }
}
