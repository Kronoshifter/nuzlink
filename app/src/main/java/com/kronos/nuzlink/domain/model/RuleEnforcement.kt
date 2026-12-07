package com.kronos.nuzlink.domain.model

/** How a rule instance is applied: hard block or advisory only (design D1). */
enum class RuleEnforcement {
  ENFORCE,
  ADVISE,
}
