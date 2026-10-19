package com.kronos.nuzlink.domain.model

/**
 * An immutable journal row. Mirrors design D1 table `Event`. [type] is a plain string here; the typed `EventType` vocabulary lands in
 * `domain/event`.
 */
data class Event(
  val id: Long,
  val playthroughId: Long,
  val seq: Int,
  val type: String,
  val payloadJson: String,
  val correctsEventId: Long? = null,
  val createdAt: Long,
)
