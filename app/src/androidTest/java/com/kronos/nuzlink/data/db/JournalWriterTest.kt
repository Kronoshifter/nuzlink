package com.kronos.nuzlink.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kronos.nuzlink.data.db.entity.CaptureEntity
import com.kronos.nuzlink.data.db.entity.EventEntity
import com.kronos.nuzlink.data.db.entity.PlayerEntity
import com.kronos.nuzlink.data.db.entity.PlaythroughEntity
import com.kronos.nuzlink.domain.event.EventType
import com.kronos.nuzlink.domain.event.versionedPayload
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason
import com.kronos.nuzlink.domain.model.Playthrough
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device atomicity spec for [JournalWriterImpl] (m0.9, design D8): the writer is constructed directly on [AppDatabaseRule]'s database —
 * no Koin in tests. Verifies that append's allocator advance and event row land together, seq stays monotonic, patchCurrentState touches
 * only the capture row, and updateMetadata rewrites a payload in place.
 */
@RunWith(AndroidJUnit4::class)
class JournalWriterTest {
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
              speciesId = 4,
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
  fun appendCommitsEventRowAndAllocatorAdvanceTogether() {
    val db = databaseRule.database
    runBlocking {
      val payload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      val event = writer().append(domainPlaythrough(nextEventSeq = 1), EventType.CaptureCreated, payload)

      assertEquals(1, event.seq)
      assertTrue(event.id > 0L)
      assertEquals(playthroughId, event.playthroughId)
      assertEquals("capture.created", event.type)
      assertEquals(payload.toString(), event.payloadJson)

      val rows = db.eventDao().listByPlaythrough(playthroughId)
      assertEquals(1, rows.size)
      assertEquals(event.id, rows.single().id)
      assertEquals("""{"v":1,"captureId":$captureId,"playerId":$playerId}""", rows.single().payloadJson)

      assertEquals(2, db.playthroughDao().getById(playthroughId)!!.nextEventSeq)
    }
  }

  @Test
  fun seqIsMonotonicAcrossAppends() {
    val db = databaseRule.database
    runBlocking {
      val writer = writer()
      val payload = versionedPayload {
        put("captureId", captureId)
        put("playerId", playerId)
      }
      val first = writer.append(domainPlaythrough(nextEventSeq = 1), EventType.CaptureCreated, payload)
      val second = writer.append(domainPlaythrough(nextEventSeq = 2), EventType.StatusChanged, payload)

      assertEquals(1, first.seq)
      assertEquals(2, second.seq)
      assertTrue(second.id > first.id)
      assertEquals(3, db.playthroughDao().getById(playthroughId)!!.nextEventSeq)
      assertEquals(listOf(first.seq, second.seq), db.eventDao().listByPlaythrough(playthroughId).map { it.seq })
    }
  }

  @Test
  fun patchCurrentStateUpdatesCaptureRowOnly() {
    val db = databaseRule.database
    runBlocking {
      writer().patchCurrentState(captureId, CaptureStatus.DEAD, DeathReason.BATTLE, "Fell to Pikachu")

      val patched = db.captureDao().getById(captureId)!!
      assertEquals(CaptureStatus.DEAD, patched.status)
      assertEquals(DeathReason.BATTLE, patched.deathReason)
      assertEquals("Fell to Pikachu", patched.deathReasonDetail)

      assertEquals(emptyList<EventEntity>(), db.eventDao().listByPlaythrough(playthroughId))
      assertEquals(1, db.playthroughDao().getById(playthroughId)!!.nextEventSeq)
    }
  }

  @Test
  fun updateMetadataRewritesPayloadInPlace() {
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
}
