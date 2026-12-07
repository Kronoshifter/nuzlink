package com.kronos.nuzlink.domain.model

/** Lifecycle state of a capture (design D1). `DEAD` is terminal: no later event returns a dead capture to ALIVE or BOXED. */
enum class CaptureStatus {
  ALIVE,
  BOXED,
  DEAD,
}

/** True for states that can never be left; only [CaptureStatus.DEAD] is terminal (design D1). */
val CaptureStatus.isTerminal: Boolean
  get() = this == CaptureStatus.DEAD
