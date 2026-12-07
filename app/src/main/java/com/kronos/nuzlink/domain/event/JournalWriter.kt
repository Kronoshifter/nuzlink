package com.kronos.nuzlink.domain.event

import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason
import com.kronos.nuzlink.domain.model.Event
import com.kronos.nuzlink.domain.model.Playthrough
import kotlinx.serialization.json.JsonElement

/**
 * The single journal choke point (design D8, RC-6): every capture-row + event pair flows through [JournalWriter], so a journal write is
 * always one transaction on the single write lane. Implemented in `data/db/` over `AppDatabase.withWriteTransaction`; raw event DAO access
 * stays internal to that implementation and never exists outside it.
 */
interface JournalWriter {

  /**
   * Appends a journal row in one write transaction: read allocator → insert entity row(s) if any → insert event(seq) → advance allocator
   * (design D8). Returns the created [Event] with its assigned id and seq — correction flows and later milestones need the new id without
   * an extra read.
   */
  suspend fun append(
    playthrough: Playthrough,
    type: EventType,
    payload: JsonElement,
    correctsEventId: Long? = null,
  ): Event

  /**
   * Patches the capture row's current state (design D8). Only ever called from a correction flow in the same transaction as the correction
   * event. [deathReason] and [deathReasonDetail] are meaningful only while [newStatus] is [CaptureStatus.DEAD]; pass null for both
   * otherwise.
   */
  suspend fun patchCurrentState(
    captureId: Long,
    newStatus: CaptureStatus,
    deathReason: DeathReason? = null,
    deathReasonDetail: String? = null,
  )

  /** In-place payload rewrite of an existing journal row; reserved for [EventType.CorrectionMetadata] (design D8). */
  suspend fun updateMetadata(eventId: Long, newPayload: JsonElement)
}
