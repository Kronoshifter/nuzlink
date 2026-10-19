package com.kronos.nuzlink.domain.model

/** A capture in the run. Mirrors design D1 table `Capture`. */
data class Capture(
  val id: Long,
  val playthroughId: Long,
  val playerId: Long,
  val speciesId: Int,
  val speciesName: String,
  val level: Int,
  val location: String,
  val status: CaptureStatus,
  val deathReason: DeathReason? = null,
  val deathReasonDetail: String? = null,
  val recordedAt: Long,
)
