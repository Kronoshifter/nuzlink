package com.kronos.nuzlink.domain.model

/** Why a capture died; meaningful only while [Capture.status] is [CaptureStatus.DEAD] (design D1). */
enum class DeathReason {
  BATTLE,
  LINK_FORCED,
  RELEASED,
  RULE_VIOLATION,
}
