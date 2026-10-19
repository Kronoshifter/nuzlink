package com.kronos.nuzlink.domain.model

/** A rule instance applied to a run. Mirrors design D1 table `Rule`. */
data class Rule(
  val id: Long,
  val playthroughId: Long,
  val templateId: String,
  val name: String,
  val paramsJson: String,
  val enforcement: RuleEnforcement,
  val displayOrder: Int,
)
