package com.kronos.nuzlink.data.species

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import co.pokeapi.pokekotlin.model.PokemonVariety
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.species.SpeciesRef
import com.kronos.nuzlink.domain.species.SpeciesSprites
import kotlinx.coroutines.CoroutineDispatcher

/**
 * Caching [SpeciesRepository] (design D4) and the sole implementor of the domain interface — also the ONLY file in `app/src/main` importing
 * anything from `co.pokeapi.pokekotlin` (bead m0.12 verify clause); the rest of the app sees pokekotlin types through this class alone.
 *
 * Lookup order is binding:
 * 1. cache hit → return the cached record; [pokeApi] is never consulted.
 * 2. miss → live `PokeApi.getPokemonVariety(speciesId)` (PokeAPI's `/pokemon/{id}`, addressed by canonical National Dex id); on a non-null
 *    result, write it back to the store and return it.
 * 3. live throws → return null (degraded; D4 "never a crash"). A live miss is never written back — writing a tombstone would poison the
 *    cache.
 *
 * Maps one [PokeApi.getPokemonVariety] response to a [SpeciesRef]:
 * - `speciesId` = the API's pokemon id (National Dex number; same identity space as the bundled dex list and `Capture.speciesId`, no
 *   mapping table ever).
 * - `name` = the API-provided name verbatim (PokeAPI's lowercase form — no casing transformations in the data layer).
 * - `cachedAt` = current epoch millis at fetch time.
 * - `sprites` = a [SpeciesSprites] of the curated URLs only (RC-3: the few the UI draws, never the whole pokekotlin sprites model, so
 *   `-pre` model churn cannot break the cache): `front` = the API's `frontDefault`, `back` = `backDefault`; `null` = no image for that
 *   orientation. Anything beyond front/back default is the UI's problem in M1.
 *
 * Degrades, never crashes (D4): every live failure — network, HTTP 404, parse — yields null from [getSpecies], which the repository treats
 * as "live unavailable". Write-back failure is a degrade, not an error: [SpeciesCache.save] throws on IO failure, but a failed write-back
 * must NOT fail the lookup — the in-memory result still returns (it simply stays uncached until the next attempt), so the save is wrapped
 * and its exception swallowed.
 */
class SpeciesRepositoryImpl(
  private val cache: SpeciesCache,
  private val pokeApi: PokeApi,
  @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : SpeciesRepository {

  override suspend fun getSpecies(speciesId: Int): SpeciesRef? =
    cache.load(speciesId)
      ?: runCatching { pokeApi.getPokemonVariety(speciesId).toSpeciesRef() }.getOrNull()?.also { runCatching { cache.save(it) } }

  /** Maps a live [PokemonVariety] to the curated [SpeciesRef]; see the class KDoc for the sprites contract. */
  private fun PokemonVariety.toSpeciesRef(): SpeciesRef {
    // PokeAPI addresses /pokemon/{id} by canonical National Dex number — a non-positive id is a corrupt response, not a species.
    require(id > 0) { "pokemon id must be positive, was $id" }
    return SpeciesRef(
      pokemonId = id,
      speciesId = species.id,
      name = name,
      sprites = SpeciesSprites(front = sprites.frontDefault, back = sprites.backDefault),
      cachedAt = System.currentTimeMillis(),
    )
  }
}
