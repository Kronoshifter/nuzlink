package com.kronos.nuzlink.domain.model

/** A player in the run. Mirrors design D1 table `Player`. */
data class Player(
  val id: Long,
  val playthroughId: Long,
  val name: String,
  val displayOrder: Int,
  val gameTitle: String,
)
