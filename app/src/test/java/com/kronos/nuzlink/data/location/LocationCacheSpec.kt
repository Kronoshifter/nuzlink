package com.kronos.nuzlink.data.location

import com.kronos.nuzlink.data.DatabaseCache
import com.kronos.nuzlink.data.db.cache.dao.LocationDao
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import com.kronos.nuzlink.domain.location.LocationRef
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

/**
 * JVM contract of [LocationCache] over a mockk'd [LocationDao]: upserts stamp a fresh `timestamp`, the version-partitioned observe flows
 * map entities to domain refs, and the TTL checks read through the DAO's per-version count / oldest-timestamp queries. No Room database
 * here — that leg is on-device.
 */
class LocationCacheSpec :
  StringSpec({
    val dao = mockk<LocationDao>()
    val cache = LocationCache(dao, Dispatchers.IO)

    "saveAll upserts every ref in one batch" {
      val slot = slot<List<LocationEntity>>()
      coEvery { dao.upsertLocations(capture(slot)) } returns Unit

      cache.saveAll(listOf(ref(67, 1, "Celadon City"), ref(4, 1, "Vermilion City")))

      slot.captured.map { it.id } shouldBe listOf(67, 4)
    }

    "streamByVersion observes only the requested version's rows" {
      every { dao.observeLocationsByVersion(1) } returns flowOf(listOf(entity(67, 1, "Celadon City")))

      cache.streamByVersion(1).first() shouldBe listOf(ref(67, 1, "Celadon City"))
    }

    "isEmpty and isEmptyByVersion read the table and partition counts" {
      coEvery { dao.getLocationCount() } returns 0
      coEvery { dao.getLocationCountByVersion(1) } returns 2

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
      coEvery { dao.clearAllLocations() } returns Unit
      coEvery { dao.clearLocationsByVersion(1) } returns Unit
      cache.clear()
      cache.clearByVersion(1)

      coVerify { dao.clearAllLocations() }
      coVerify { dao.clearLocationsByVersion(1) }
    }
  })

private fun ref(id: Int, versionId: Int, name: String) = LocationRef(id = id, versionId = versionId, name = name)

private fun entity(id: Int, versionId: Int, name: String) = LocationEntity(id = id, versionId = versionId, name = name, timestamp = 0L)
