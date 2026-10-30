package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.flow.Flow

interface PokemonRepository {
  fun streamPokemon(pokemonId: Int): Flow<NetworkStatus<PokemonRef>>
}
