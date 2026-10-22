package com.kronos.nuzlink.data.db

import androidx.room3.withWriteTransaction
import com.kronos.nuzlink.data.db.dao.CaptureDao
import com.kronos.nuzlink.data.db.dao.EventDao
import com.kronos.nuzlink.data.db.dao.PlaythroughDao
import com.kronos.nuzlink.data.db.entity.EventEntity
import com.kronos.nuzlink.domain.event.EventType
import com.kronos.nuzlink.domain.event.JournalWriter
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason
import com.kronos.nuzlink.domain.model.Event
import com.kronos.nuzlink.domain.model.Playthrough
import kotlinx.serialization.json.JsonElement

/**
 * The v1 implementation of [JournalWriter] — the single journal choke point (design D8, RC-6). Every raw `EventDao.insert` and every
 * `PlaythroughDao.updateNextEventSeq` call in the app must go through this class; that is a review convention (the `internal` DAO approach
 * was dropped by decision), so code review is the gate until M3.
 *
 * Entity-row step: design D8's append lists "insert entity row(s) if any", but the v1 [append] signature carries no entity parameter and
 * the m0.5 payload shape references already-existing rows (`{"v":1,"captureId":42,"playerId":7}`), so in v1 that step is a documented no-op
 * — M1's capture flow composes its capture-row writes (via `CaptureDao`, which is not gated) around or within append's transaction as
 * needed.
 */
class JournalWriterImpl(
  private val database: AppDatabase,
  private val playthroughDao: PlaythroughDao,
  private val eventDao: EventDao,
  private val captureDao: CaptureDao,
) : JournalWriter {

  override suspend fun append(
    playthrough: Playthrough,
    type: EventType,
    payload: JsonElement,
    correctsEventId: Long?,
  ): Event = database.withWriteTransaction {
    val row = playthroughDao.getById(playthrough.id) ?: error("Cannot append event: playthrough ${playthrough.id} does not exist")
    val seq = row.nextEventSeq
    val payloadJson = payload.toString()
    val createdAt = System.currentTimeMillis()
    val id =
      eventDao.insert(
        EventEntity(
          id = 0,
          playthroughId = playthrough.id,
          seq = seq,
          type = type.key,
          payloadJson = payloadJson,
          correctsEventId = correctsEventId,
          createdAt = createdAt,
        )
      )
    playthroughDao.updateNextEventSeq(playthrough.id, seq + 1)
    Event(
      id = id,
      playthroughId = playthrough.id,
      seq = seq,
      type = type.key,
      payloadJson = payloadJson,
      correctsEventId = correctsEventId,
      createdAt = createdAt,
    )
  }

  override suspend fun patchCurrentState(
    captureId: Long,
    newStatus: CaptureStatus,
    deathReason: DeathReason?,
    deathReasonDetail: String?,
  ): Unit = database.withWriteTransaction { captureDao.patchStatus(captureId, newStatus, deathReason, deathReasonDetail) }

  override suspend fun updateMetadata(eventId: Long, newPayload: JsonElement): Unit = database.withWriteTransaction {
    eventDao.updatePayloadInPlace(eventId, newPayload.toString())
  }
}
