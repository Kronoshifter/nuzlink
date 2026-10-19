package com.kronos.nuzlink

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Harness proof: the JUnit Platform discovers and executes Kotest specs in `src/test`. This is also the reference idiom for every later
 * spec in this project.
 */
class TestHarnessSpec :
  StringSpec({ "the JUnit Platform executes this Kotest spec" { TestHarnessSpec::class.simpleName shouldBe "TestHarnessSpec" } })
