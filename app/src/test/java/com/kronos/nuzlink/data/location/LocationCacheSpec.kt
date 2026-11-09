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
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

/**
 * JVM contract of [LocationCache] over a mockk'd [LocationDao]: upserts stamp a fresh `timestamp`, the version-partitioned observe flows
 * map entities to domain refs, and the TTL checks read through the DAO's per-version count / oldest-timestamp queries. No Room database
 * here — that leg is on-device.
 */
class LocationCacheSpec :
  StringSpec({
    val dao = mockk<LocationDao>()
    val cache = LocationCache(dao, Dispatchers.IO)

    "save upserts an entity stamped with a fresh timestamp" {
      val slot = slot<LocationEntity>()
      coEvery { dao.upsertLocation(capture(slot)) } returns Unit
      val before = System.currentTimeMillis()

      runBlocking { cache.save(1, ref(67, 1, "Celadon City")) }

      val after = System.currentTimeMillis()
      val entity = slot.captured
      entity.id shouldBe 67
      entity.versionId shouldBe 1
      entity.name shouldBe "Celadon City"
      (before <= entity.timestamp && entity.timestamp <= after) shouldBe true
    }

    "saveAll upserts every ref in one batch" {
      val slot = slot<List<LocationEntity>>()
      coEvery { dao.upsertLocations(capture(slot)) } returns Unit

      runBlocking { cache.saveAll(listOf(ref(67, 1, "Celadon City"), ref(4, 1, "Vermilion City"))) }

      slot.captured.map { it.id } shouldBe listOf(67, 4)
    }

    "stream maps the observed entity to its domain ref" {
      every { dao.observeLocation(67) } returns flowOf(entity(67, 1, "Celadon City"))

      runBlocking { cache.stream(67).toList() }.single() shouldBe ref(67, 1, "Celadon City")
    }

    "streamAll maps every observed entity in order" {
      every { dao.observeAllLocations() } returns flowOf(listOf(entity(67, 1, "Celadon City"), entity(4, 1, "Vermilion City")))

      runBlocking { cache.streamAll().first() }.map { it.id } shouldBe listOf(67, 4)
    }

    "streamByVersion observes only the requested version's rows" {
      every { dao.observeLocationsByVersion(1) } returns flowOf(listOf(entity(67, 1, "Celadon City")))

      runBlocking { cache.streamByVersion(1).first() } shouldBe listOf(ref(67, 1, "Celadon City"))
    }

    "isEmpty and isEmptyByVersion read the table and partition counts" {
      coEvery { dao.getLocationCount() } returns 0
      coEvery { dao.getLocationCountByVersion(1) } returns 2

      runBlocking { cache.isEmpty() } shouldBe true
      runBlocking { cache.isEmptyByVersion(1) } shouldBe false
    }

    "isExpiredByVersion is true when the partition has never been saved" {
      coEvery { dao.getOldestTimestampByVersion(1) } returns null

      runBlocking { cache.isExpiredByVersion(1) } shouldBe true
    }

    "isExpiredByVersion is false for a fresh partition and true once the 24h TTL lapses" {
      val now = System.currentTimeMillis()
      coEvery { dao.getOldestTimestampByVersion(1) } returns now
      runBlocking { cache.isExpiredByVersion(1) } shouldBe false

      coEvery { dao.getOldestTimestampByVersion(1) } returns now - DatabaseCache.CACHE_TIMEOUT_MILLIS - 1
      runBlocking { cache.isExpiredByVersion(1) } shouldBe true
    }

    "isExpiredByVersion reads the per-version oldest timestamp" {
      val now = System.currentTimeMillis()
      coEvery { dao.getOldestTimestampByVersion(1) } returns now - DatabaseCache.CACHE_TIMEOUT_MILLIS - 1

      runBlocking { cache.isExpiredByVersion(1) } shouldBe true

      coEvery { dao.getOldestTimestampByVersion(1) } returns now
      runBlocking { cache.isExpiredByVersion(1) } shouldBe false
    }

    "clear delegates to the DAO, with and without a version scope" {
      coEvery { dao.clearAllLocations() } returns Unit
      coEvery { dao.clearLocationsByVersion(1) } returns Unit
      runBlocking {
        cache.clear()
        cache.clearByVersion(1)
      }

      coVerify { dao.clearAllLocations() }
      coVerify { dao.clearLocationsByVersion(1) }
    }
  })

private fun ref(id: Int, versionId: Int, name: String) = LocationRef(id = id, versionId = versionId, name = name)

private fun entity(id: Int, versionId: Int, name: String) = LocationEntity(id = id, versionId = versionId, name = name, timestamp = 0L)
