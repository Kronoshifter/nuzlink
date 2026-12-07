package com.kronos.nuzlink.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay

/**
 * The app's single-pane navigation display (M0): owns the remembered back stack, seeded with the [Route.Home] root, and the entry table
 * mapping each route to its screen. Composed by [com.kronos.nuzlink.MainActivity] inside the app theme; M0 screens receive nothing.
 */
@Composable
fun NuzlinkNavigation() {
  val backStack = rememberNavBackStack(Route.Home)
  val sceneStrategy: SceneStrategy<NavKey> = SinglePaneSceneStrategy<NavKey>()

  NavDisplay(
    backStack = backStack,
    sceneStrategies = listOf(sceneStrategy),
    entryProvider = entryProvider { entry<Route.Home> { HomeScreen() } },
  )
}
