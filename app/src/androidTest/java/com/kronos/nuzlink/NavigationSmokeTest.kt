package com.kronos.nuzlink

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Navigation smoke test (m0.17): launches [MainActivity] on-device and asserts the Home root renders — the "Nuzlink" title and the "No runs
 * yet." empty-state line — supersedes the template `ExampleInstrumentedTest`.
 */
@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun homeRootRendersAppTitleAndEmptyState() {
    composeTestRule.onNodeWithText("Nuzlink").assertIsDisplayed()
    composeTestRule.onNodeWithText("No runs yet.").assertIsDisplayed()
  }
}
