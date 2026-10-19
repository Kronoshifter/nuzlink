package com.kronos.nuzlink.domain.model

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

/** Pins the domain-model contract (design D1): exact enum value sets, DEAD-terminal flagging, and soul-link derivation. */
class DomainModelSpec :
  StringSpec({
    "CaptureStatus has exactly ALIVE, BOXED, DEAD" {
      CaptureStatus.entries.map { it.name } shouldContainExactly listOf("ALIVE", "BOXED", "DEAD")
    }

    "DeathReason has exactly BATTLE, LINK_FORCED, RELEASED, RULE_VIOLATION" {
      DeathReason.entries.map { it.name } shouldContainExactly listOf("BATTLE", "LINK_FORCED", "RELEASED", "RULE_VIOLATION")
    }

    "RuleEnforcement has exactly ENFORCE, ADVISE" {
      RuleEnforcement.entries.map { it.name } shouldContainExactly listOf("ENFORCE", "ADVISE")
    }

    "DEAD is the only terminal capture status" {
      CaptureStatus.DEAD.isTerminal shouldBe true
      CaptureStatus.ALIVE.isTerminal shouldBe false
      CaptureStatus.BOXED.isTerminal shouldBe false
    }

    "isSoulLink derives from player count: 1 -> false, 2 -> true, 4 -> true (schema tolerates 4)" {
      isSoulLink(1) shouldBe false
      isSoulLink(2) shouldBe true
      isSoulLink(4) shouldBe true
    }
  })
