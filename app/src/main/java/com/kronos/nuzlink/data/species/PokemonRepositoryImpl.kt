package com.kronos.nuzlink.data.species

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import com.kronos.nuzlink.data.AbstractRepository
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
import com.kronos.nuzlink.ext.findLocalizedName
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class PokemonRepositoryImpl(
  cache: PokemonCache,
  pokeApi: PokeApi,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : PokemonRepository, AbstractRepository<PokemonRef, PokemonEntity, PokemonCache>(cache, pokeApi, dispatcher) {
  private val syncState: MutableStateFlow<NetworkStatus<Unit>> = MutableStateFlow(NetworkStatus.Loading)

  override fun streamPokemonByVersion(versionId: Int): Flow<NetworkStatus<List<PokemonRef>>> =
    combine(
        cache.streamByVersion(versionId),
        syncState,
      ) { cachedPokemon, syncStatus ->
        when (syncStatus) {
          NetworkStatus.Loading if cachedPokemon.isNotEmpty() -> NetworkStatus.Success(cachedPokemon)
          NetworkStatus.Loading -> NetworkStatus.Loading
          is NetworkStatus.Failure if cachedPokemon.isNotEmpty() -> NetworkStatus.Success(cachedPokemon)
          is NetworkStatus.Failure -> NetworkStatus.Failure(syncStatus.error)
          is NetworkStatus.Success -> NetworkStatus.Success(cachedPokemon)
        }
      }
      .flowOn(dispatcher)

  override suspend fun syncPokemonByVersion(versionId: Int, forceRefresh: Boolean) {
    syncState.update { NetworkStatus.Loading }

    try {
      val isCacheEmpty = cache.isEmptyByVersion(versionId)
      val isCacheExpired = cache.isExpiredByVersion(versionId)

      if (!isCacheEmpty && !isCacheExpired && !forceRefresh) {
        syncState.update { NetworkStatus.Success(Unit) }
        return
      }

      if (isCacheExpired || forceRefresh) {
        cache.clearByVersion(versionId)
      }

      val fanOutPermits = Semaphore(8)

      val versionGroup = pokeApi.getVersion(versionId).versionGroup.get()

      // A version group can reference several pokedexes (e.g. Gold and Silver feature both Johto and Kanto pokedexes) — fetch them all.
      val pokedexes = coroutineScope { versionGroup.pokedexes.map { handle -> async { handle.get() } }.awaitAll() }

      // Collect every entry, then deduplicate: the same pokemon can appear in multiple pokedexes.
      val pokemonRefs = coroutineScope {
        pokedexes
          .flatMap { it.pokemonEntries }
          .map { entry ->
            async {
              fanOutPermits.withPermit {
                val species = entry.pokemonSpecies.get()
                val defaultVariety = species.varieties.firstOrNull { it.isDefault } ?: species.varieties.firstOrNull()
                val variety = defaultVariety?.variety?.get()
                variety?.let {
                  PokemonRef(
                    pokemonId = it.id,
                    versionId = versionId,
                    speciesId = it.species.id,
                    name = species.names.findLocalizedName() ?: it.name,
                    sprites =
                      PokemonSprites(
                        front = it.sprites.frontDefault,
                        back = it.sprites.backDefault,
                      ),
                  )
                }
              }
            }
          }
          .awaitAll()
          .filterNotNull()
      }
        .distinctBy { it.pokemonId }
      cache.saveAll(pokemonRefs)

      syncState.update { NetworkStatus.Success(Unit) }
    } catch (e: Exception) {
      syncState.update { NetworkStatus.Failure(e) }
    }
  }
}
