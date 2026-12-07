package com.kronos.nuzlink.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * The app's navigation route keys (M0): a single serializable hierarchy whose only member is the [Route.Home] root screen. Keys must
 * implement [NavKey] and be [Serializable] so they can seed a persistent navigation back stack.
 */
@Serializable
sealed interface Route : NavKey {
  /** The M0 root screen. */
  @Serializable data object Home : Route
}
