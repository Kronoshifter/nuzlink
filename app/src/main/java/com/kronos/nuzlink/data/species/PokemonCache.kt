package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.data.DatabaseCache
import com.kronos.nuzlink.data.db.cache.dao.PokemonDao
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.species.PokemonRef
import com.kronos.nuzlink.domain.species.PokemonSprites
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class PokemonCache(
  private val pokemonDao: PokemonDao,
  @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : DatabaseCache<PokemonRef, PokemonEntity, Int> {
  override suspend fun save(key: Int, item: PokemonRef) = withContext(dispatcher) { pokemonDao.upsertPokemon(item.toEntity()) }

  override suspend fun saveAll(items: List<PokemonRef>) = withContext(dispatcher) { pokemonDao.upsertPokemons(items.map { it.toEntity() }) }

  override fun stream(key: Int): Flow<PokemonRef> = pokemonDao.observePokemon(key).map { it.toDomain() }

  override fun streamAll(): Flow<List<PokemonRef>> = pokemonDao.observeAllPokemon().map { entities -> entities.map { it.toDomain() } }

  fun streamByVersion(versionId: Int): Flow<List<PokemonRef>> =
    pokemonDao.observePokemonByVersion(versionId).map { entities -> entities.map { it.toDomain() } }

  override suspend fun isEmpty(): Boolean = withContext(dispatcher) { pokemonDao.getPokemonCount() == 0 }

  suspend fun isEmptyByVersion(versionId: Int): Boolean = withContext(dispatcher) { pokemonDao.getPokemonCountByVersion(versionId) == 0 }

  suspend fun isExpiredByVersion(versionId: Int): Boolean {
    val oldest = withContext(dispatcher) { pokemonDao.getOldestTimestampByVersion(versionId) } ?: 0L
    val currentTime = System.currentTimeMillis()

    return (currentTime - oldest) > DatabaseCache.CACHE_TIMEOUT_MILLIS
  }

  override suspend fun clear() = withContext(dispatcher) { pokemonDao.clearAllPokemon() }

  suspend fun clearByVersion(versionId: Int) = withContext(dispatcher) { pokemonDao.clearPokemonByVersion(versionId) }

  override fun PokemonRef.toEntity() =
    PokemonEntity(
      pokemonId = pokemonId,
      versionId = versionId,
      speciesId = speciesId,
      name = name,
      front = sprites.front,
      back = sprites.back,
      timestamp = System.currentTimeMillis(),
    )

  override fun PokemonEntity.toDomain() =
    PokemonRef(
      pokemonId = pokemonId,
      versionId = versionId,
      speciesId = speciesId,
      name = name,
      sprites = PokemonSprites(front = front, back = back),
    )
}
