package com.kronos.nuzlink.data.version

import com.kronos.nuzlink.data.DatabaseCache
import com.kronos.nuzlink.data.db.cache.dao.VersionDao
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import com.kronos.nuzlink.domain.version.VersionRef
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
 * JVM contract of [VersionCache] over a mockk'd [VersionDao]: upserts stamp a fresh `timestamp`, the observe flows map entities to domain
 * refs, and the TTL checks read through the DAO's count / oldest-timestamp queries. No Room database here — that leg is on-device.
 */
class VersionCacheSpec :
  StringSpec({
    val dao = mockk<VersionDao>()
    val cache = VersionCache(dao, Dispatchers.IO)

    "save upserts an entity stamped with a fresh timestamp" {
      val slot = slot<VersionEntity>()
      coEvery { dao.upsertVersion(capture(slot)) } returns Unit
      val before = System.currentTimeMillis()

      cache.save(1, ref(1, "Red"))

      val after = System.currentTimeMillis()
      val entity = slot.captured
      entity.id shouldBe 1
      entity.name shouldBe "Red"
      entity.versionGroupId shouldBe 1
      entity.generationId shouldBe 1
      (entity.timestamp in before..after) shouldBe true
    }

    "saveAll upserts every ref in one batch" {
      val slot = slot<List<VersionEntity>>()
      coEvery { dao.upsertVersions(capture(slot)) } returns Unit

      cache.saveAll(listOf(ref(1, "Red"), ref(2, "Green")))

      slot.captured.map { it.id } shouldBe listOf(1, 2)
    }

    "stream maps the observed entity to its domain ref" {
      every { dao.observeVersion(1) } returns flowOf(entity(1, "Red"))

      cache.stream(1).toList() shouldBe listOf(ref(1, "Red"))
    }

    "streamAll maps every observed entity in order" {
      every { dao.observeAllVersions() } returns flowOf(listOf(entity(1, "Red"), entity(2, "Green")))

      cache.streamAll().first() shouldBe listOf(ref(1, "Red"), ref(2, "Green"))
    }

    "isEmpty reads the table count" {
      coEvery { dao.getVersionCount() } returns 0
      cache.isEmpty() shouldBe true

      coEvery { dao.getVersionCount() } returns 3
      cache.isEmpty() shouldBe false
    }

    "isExpired is true when nothing has ever been saved" {
      coEvery { dao.getOldestTimestamp() } returns null

      cache.isExpired() shouldBe true
    }

    "isExpired is false for a fresh partition and true once the 24h TTL lapses" {
      val now = System.currentTimeMillis()
      coEvery { dao.getOldestTimestamp() } returns now
      cache.isExpired() shouldBe false

      coEvery { dao.getOldestTimestamp() } returns now - DatabaseCache.CACHE_TIMEOUT_MILLIS - 1
      cache.isExpired() shouldBe true
    }

    "clear delegates to the DAO" {
      coEvery { dao.clearAllVersions() } returns Unit
      cache.clear()

      coVerify { dao.clearAllVersions() }
    }
  })

private fun ref(id: Int, name: String) = VersionRef(id = id, name = name, versionGroupId = 1, generationId = 1)

private fun entity(id: Int, name: String) = VersionEntity(id = id, name = name, versionGroupId = 1, generationId = 1, timestamp = 0L)
