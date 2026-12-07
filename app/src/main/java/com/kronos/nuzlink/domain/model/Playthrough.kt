package com.kronos.nuzlink.domain.model

/** A single challenge run (Nuzlocke or soul link). Mirrors design D1 table `Playthrough`. */
data class Playthrough(
  val id: Long,
  val name: String,
  val region: String,
  val generation: Int,
  val startedAt: Long,
  val finishedAt: Long? = null,
  val nextEventSeq: Int = 1,
)
