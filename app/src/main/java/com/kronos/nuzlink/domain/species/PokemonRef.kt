package com.kronos.nuzlink.domain.species

import kotlinx.serialization.Serializable

/**
 * Curated Pokémon reference record (design D4) — the domain-boundary type returned by `PokemonRepository`, so it lives in `domain/` even
 * though its only M0 consumer is the Room-backed cache store in `data/species/`.
 *
 * Carries exactly what the UI draws and nothing more (RC-3: immunity to pokekotlin `-pre` model churn) — a name snapshot plus the few
 * sprite URLs as a typed [sprites] record; no coil, no image loading, URLs only. [pokemonId] is the `/pokemon/{id}` address — the canonical
 * National Dex id, the same identity space as `Capture`. [speciesId] is the species identity from the endpoint.
 */
@Serializable
data class PokemonRef(
  val pokemonId: Int,
  val versionId: Int,
  val speciesId: Int,
  val name: String,
  val sprites: PokemonSprites,
)

@Serializable
data class PokemonSprites(
  val front: String? = null,
  val back: String? = null,
)
