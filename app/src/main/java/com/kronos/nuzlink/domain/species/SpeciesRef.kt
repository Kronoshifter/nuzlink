package com.kronos.nuzlink.domain.species

import kotlinx.serialization.Serializable

/**
 * Curated species reference record (design D4) — the domain-boundary type the m0.12 `SpeciesRepository` contract will return, so it lives
 * in `domain/` even though its only M0 consumer is the file-backed cache store in `data/species/`.
 *
 * Carries exactly what the UI draws and nothing more (RC-3: immunity to pokekotlin `-pre` model churn) — a name snapshot plus the few
 * sprite URLs as a typed [sprites] record; no coil, no image loading, URLs only. [speciesId] is the canonical National Dex id — the same
 * identity space as the bundled dex list and `Capture.speciesId`, with no mapping table ever.
 */
@Serializable
data class SpeciesRef(
  val pokemonId: Int,
  val speciesId: Int,
  val name: String,
  val sprites: SpeciesSprites,
  val cachedAt: Long,
)

@Serializable
data class SpeciesSprites(
  val front: String? = null,
  val back: String? = null,
)
