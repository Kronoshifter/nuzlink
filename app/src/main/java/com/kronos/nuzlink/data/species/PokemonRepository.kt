package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.flow.Flow

interface PokemonRepository {

  fun streamPokemonByVersion(versionId: Int): Flow<NetworkStatus<List<PokemonRef>>>

  suspend fun syncPokemonByVersion(versionId: Int, forceRefresh: Boolean = false)
}
