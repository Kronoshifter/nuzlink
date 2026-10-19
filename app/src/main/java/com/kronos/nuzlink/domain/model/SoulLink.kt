package com.kronos.nuzlink.domain.model

/**
 * Derives soul-link status from the player count (design D1): a run is a soul link iff it has at least two players. This is derived state,
 * never stored; the v1 UI caps the count at 1-2 while the schema tolerates 4, so the derivation must hold for 4 as well.
 */
fun isSoulLink(playerCount: Int): Boolean = playerCount >= 2
