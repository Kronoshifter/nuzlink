package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.domain.species.SpeciesRef

/**
 * Read-only lookup for the curated [com.kronos.nuzlink.domain.species.SpeciesRef] record the UI and journal need for one species (design D4).
 *
 * Implementations resolve in cache → live → degraded order: a warm file-cache hit is returned without touching the network; a miss falls
 * through to the live provider, whose success is written back to the cache.
 *
 * Contract (D4):
 * - Returns null when the record is unavailable — no cache entry AND the live lookup failed or was declined. The caller degrades to showing
 *   the National Dex id plus manual name entry from the bundled dex list; it never handles an exception out of this call.
 * - NEVER throws: implementations catch their own IO/network/parse failures and report them as null.
 *
 * `suspend` is a language feature, not a kotlinx.coroutines type — this file stays clean under the m0.3 ForbiddenImport gate (the gate bars
 * android and androidx imports from domain/).
 */
interface SpeciesRepository {
  suspend fun getSpecies(speciesId: Int): SpeciesRef?
}
