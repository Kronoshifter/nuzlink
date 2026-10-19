package com.kronos.nuzlink.domain.model

/** A partner link at a route (soul link). Mirrors design D1 table `PartnerLink`. */
data class PartnerLink(
  val id: Long,
  val playthroughId: Long,
  val route: String,
  val order: Int,
  val createdEventId: Long? = null,
)
