package com.kronos.nuzlink.data.species

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.model.PokemonVariety
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class PokemonRepositoryImpl(
  private val cache: PokemonCache,
  private val pokeApi: PokeApi,
  @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : PokemonRepository {
  override fun streamPokemon(pokemonId: Int): Flow<NetworkStatus<PokemonRef>> = flow {
    emit(NetworkStatus.Loading)

    val key = PokemonCache.Key(pokemonId)
    val ref = cache[key] ?: pokeApi.getPokemonVariety(pokemonId).toPokemonRef().also { cached -> cache[key] = cached }

    emit(NetworkStatus.Success(ref))
  }
    .flowOn(dispatcher)
    .catch { error -> emit(NetworkStatus.Failure(error)) }

  private fun PokemonVariety.toPokemonRef(): PokemonRef {
    // PokeAPI addresses /pokemon/{id} by canonical National Dex number — a non-positive id is a corrupt response, not a species.
    require(id > 0) { "pokemon id must be positive, was $id" }
    return PokemonRef(
      pokemonId = id,
      speciesId = species.id,
      name = name,
      sprites = PokemonSprites(front = sprites.frontDefault, back = sprites.backDefault),
      cachedAt = System.currentTimeMillis(),
    )
  }
}
