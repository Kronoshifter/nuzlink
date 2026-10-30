package com.kronos.nuzlink.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kronos.nuzlink.data.db.dao.EventDao
import com.kronos.nuzlink.data.db.entity.CaptureEntity
import com.kronos.nuzlink.data.db.entity.PlayerEntity
import com.kronos.nuzlink.data.db.entity.PlaythroughEntity
import com.kronos.nuzlink.data.db.entity.RouteSlotEntity
import com.kronos.nuzlink.domain.event.EventType
import com.kronos.nuzlink.domain.event.versionedPayload
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.Playthrough
import com.kronos.nuzlink.domain.model.isSoulLink
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device journal-invariant spec for design D7 (m0.10): the canonical behavioral half of the schema gate — one test per D7 invariant,
 * self-contained on [AppDatabaseRule]'s in-memory database with [JournalWriterImpl] constructed directly (no Koin). Deliberately overlaps
 * m0.9's atomicity check; this suite is the D7 home and [JournalWriterTest] stays untouched. Scope note for invariant 3: the journal half
 * only — dupe-count *derivation* lands in M2/M3 with the rule engine, so it is not asserted here.
 */
@RunWith(AndroidJUnit4::class)
class JournalInvariantTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  private var playthroughId: Long = 0L
  private var playerId: Long = 0L
  private var captureId: Long = 0L

  private val startedAt = 1_700_000_000_000L

  private fun writer(): JournalWriterImpl {
    val db = databaseRule.database
    return JournalWriterImpl(db, db.playthroughDao(), db.eventDao(), db.captureDao())
  }

  private fun domainPlaythrough(nextEventSeq: Int): Playthrough =
    Playthrough(
      id = playthroughId,
      name = "Kanto Run",
      region = "kanto",
      generation = 1,
      startedAt = startedAt,
      finishedAt = null,
      nextEventSeq = nextEventSeq,
    )

  @Before
  fun seedFixture() {
    runBlocking {
      val db = databaseRule.database
      playthroughId =
        db
          .playthroughDao()
          .insert(
            PlaythroughEntity(
              id = 0,
              name = "Kanto Run",
              region = "kanto",
              generation = 1,
              startedAt = startedAt,
              finishedAt = null,
              nextEventSeq = 1,
            )
          )
      playerId =
        db
          .playerDao()
          .insert(PlayerEntity(id = 0, playthroughId = playthroughId, name = "Red", displayOrder = 0, gameTitle = "Pokemon Red"))
      captureId =
        db
          .captureDao()
          .insert(
            CaptureEntity(
              id = 0,
              playthroughId = playthroughId,
              playerId = playerId,
              pokemonId = 4,
              speciesName = "Charmander",
              level = 5,
              location = "Route 1",
              status = CaptureStatus.ALIVE,
              deathReason = null,
              deathReasonDetail = null,
              recordedAt = startedAt + 1_000,
            )
          )
    }
  }

  @Test
  fun seqsAreGaplessAndUniqueAfterSequentialAppends() {
    val db = databaseRule.database
    runBlocking {
      val writer = writer()
      val payload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      repeat(5) { index ->
        writer.append(
          domainPlaythrough(nextEventSeq = index + 1),
          if (index % 2 == 0) EventType.CaptureCreated else EventType.StatusChanged,
          payload,
        )
      }

      val seqs = db.eventDao().listByPlaythrough(playthroughId).map { it.seq }
      assertEquals(listOf(1, 2, 3, 4, 5), seqs)
      assertEquals(5, seqs.distinct().size)
    }
  }

  @Test
  fun appendIsAtomicWithAllocatorAdvance() {
    val db = databaseRule.database
    runBlocking {
      val payload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      val event = writer().append(domainPlaythrough(nextEventSeq = 1), EventType.CaptureCreated, payload)

      // One read pass after the call returns: both halves of the transaction are visible together — no partial state.
      val rows = db.eventDao().listByPlaythrough(playthroughId)
      assertEquals(1, rows.size)
      assertEquals(1, event.seq)
      assertEquals(event.id, rows.single().id)
      assertEquals(2, db.playthroughDao().getById(playthroughId)!!.nextEventSeq)
    }
  }

  @Test
  fun statusCorrectionLinksNewRowPatchesCaptureLeavesOriginalUntouched() {
    val db = databaseRule.database
    runBlocking {
      val writer = writer()
      val originalPayload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      val original = writer.append(domainPlaythrough(nextEventSeq = 1), EventType.StatusChanged, originalPayload)
      writer.append(
        domainPlaythrough(nextEventSeq = 2),
        EventType.CorrectionStatus,
        versionedPayload {
          put("captureId", captureId)
          put("newStatus", "boxed")
        },
        correctsEventId = original.id,
      )
      writer.patchCurrentState(captureId, CaptureStatus.BOXED)

      val rows = db.eventDao().listByPlaythrough(playthroughId)
      assertEquals(2, rows.size)
      val correction = rows.single { it.correctsEventId != null }
      assertEquals(original.id, correction.correctsEventId)
      assertEquals("correction.status", correction.type)

      // Journal half: the original row's payload is byte-unchanged by the correction.
      assertEquals(originalPayload.toString(), db.eventDao().getById(original.id)!!.payloadJson)
      // The capture row carries the patched current state.
      assertEquals(CaptureStatus.BOXED, db.captureDao().getById(captureId)!!.status)
    }
  }

  @Test
  fun metadataCorrectionRewritesPayloadInPlaceWithoutNewRow() {
    val db = databaseRule.database
    runBlocking {
      val writer = writer()
      val original = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      val event = writer.append(domainPlaythrough(nextEventSeq = 1), EventType.CaptureCreated, original)

      val corrected = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
        put("note", "corrected")
      }
      writer.updateMetadata(event.id, corrected)

      val rows = db.eventDao().listByPlaythrough(playthroughId)
      assertEquals(1, rows.size)
      val updated = rows.single()
      assertEquals(event.id, updated.id)
      assertEquals(event.seq, updated.seq)
      assertEquals(corrected.toString(), updated.payloadJson)
    }
  }

  @Test
  fun journalRowCountNeverDecreasesAcrossCorrections() {
    val db = databaseRule.database
    runBlocking {
      val writer = writer()
      val payload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      var appends = 0
      val original = writer.append(domainPlaythrough(nextEventSeq = 1), EventType.StatusChanged, payload)
      appends++
      assertEquals(1, db.eventDao().listByPlaythrough(playthroughId).size)

      writer.append(
        domainPlaythrough(nextEventSeq = 2),
        EventType.CorrectionStatus,
        versionedPayload { put("captureId", captureId) },
        correctsEventId = original.id,
      )
      appends++
      writer.patchCurrentState(captureId, CaptureStatus.BOXED)
      assertEquals(appends, db.eventDao().listByPlaythrough(playthroughId).size)

      writer.updateMetadata(
        original.id,
        versionedPayload {
          put("captureId", captureId)
          put("note", "corrected")
        },
      )
      // Nothing ever decreases: the final count equals the total number of appends made.
      assertEquals(appends, db.eventDao().listByPlaythrough(playthroughId).size)

      assertTrue(
        "EventDao must expose no delete method",
        EventDao::class.java.declaredMethods.none { it.name.startsWith("delete") },
      )
    }
  }

  @Test
  fun soloRunHasSinglePlayerAndNoLinkRows() {
    val db = databaseRule.database
    runBlocking {
      assertEquals(1, db.playerDao().countByPlaythrough(playthroughId))
      assertFalse(isSoulLink(db.playerDao().countByPlaythrough(playthroughId)))
      assertTrue(db.routeSlotDao().listByPlaythrough(playthroughId).isEmpty())
      assertTrue(db.partnerLinkDao().listByPlaythrough(playthroughId).isEmpty())
    }
  }

  @Test
  fun routeSlotUpsertCoalescesOnConflictKeyAndMembershipDerives() {
    val db = databaseRule.database
    runBlocking {
      val secondCaptureId =
        db
          .captureDao()
          .insert(
            CaptureEntity(
              id = 0,
              playthroughId = playthroughId,
              playerId = playerId,
              pokemonId = 6,
              speciesName = "Charizard",
              level = 25,
              location = "Route 1",
              status = CaptureStatus.ALIVE,
              deathReason = null,
              deathReasonDetail = null,
              recordedAt = startedAt + 2_000,
            )
          )
      val routeSlotDao = db.routeSlotDao()
      routeSlotDao.upsertSlot(
        RouteSlotEntity(id = 0, playthroughId = playthroughId, route = "Route 1", order = 0, playerSortOrder = 0, captureId = captureId)
      )
      routeSlotDao.upsertSlot(
        RouteSlotEntity(
          id = 0,
          playthroughId = playthroughId,
          route = "Route 1",
          order = 0,
          playerSortOrder = 0,
          captureId = secondCaptureId,
        )
      )

      // The v1 unique index coalesces — exactly one row, holding the last written capture.
      val slots = routeSlotDao.listByPlaythrough(playthroughId)
      assertEquals(1, slots.size)
      assertEquals(secondCaptureId, slots.single().captureId)

      // Membership derivation: non-null captureIds at (playthroughId, route) equal exactly the expected set.
      val membership = db.routeSlotDao().listByRoute("Route 1").filter { it.playthroughId == playthroughId }.mapNotNull { it.captureId }
      assertEquals(listOf(secondCaptureId), membership)
    }
  }

  @Test
  fun renumberRoundTripReassignsSeqsAndAllocatorAdvances() {
    val db = databaseRule.database
    runBlocking {
      val writer = writer()
      val payload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      val first = writer.append(domainPlaythrough(nextEventSeq = 1), EventType.CaptureCreated, payload)
      val second = writer.append(domainPlaythrough(nextEventSeq = 2), EventType.StatusChanged, payload)
      val third = writer.append(domainPlaythrough(nextEventSeq = 3), EventType.StatusChanged, payload)

      db.eventDao().renumberSeq(playthroughId, listOf(third.id, first.id, second.id))
      assertEquals(listOf(1, 2, 3), db.eventDao().listByPlaythrough(playthroughId).map { it.seq })
      assertEquals(listOf(third.id, first.id, second.id), db.eventDao().listByPlaythrough(playthroughId).map { it.id })

      // Caller-side allocator step per renumberSeq's KDoc (D8): the round-trip append must land at seq 4.
      db.playthroughDao().updateNextEventSeq(playthroughId, 4)
      val fourth = writer.append(domainPlaythrough(nextEventSeq = 4), EventType.StatusChanged, payload)
      assertEquals(4, fourth.seq)

      val rows = db.eventDao().listByPlaythrough(playthroughId)
      assertEquals(listOf(1, 2, 3, 4), rows.map { it.seq })
      assertEquals(5, db.playthroughDao().getById(playthroughId)!!.nextEventSeq)
    }
  }
}
