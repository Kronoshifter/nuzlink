package com.kronos.nuzlink.domain.model

/** A player's slot at a route. Mirrors design D1 table `RouteSlot`. */
data class RouteSlot(
  val id: Long,
  val playthroughId: Long,
  val route: String,
  val order: Int,
  val playerSortOrder: Int,
  val captureId: Long? = null,
)
