package com.kronos.nuzlink.data.db.cache.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PokemonDao {
  @Query("SELECT * FROM pokemon WHERE pokemonId = :pokemonId") fun observePokemon(pokemonId: Int): Flow<PokemonEntity>

  @Query("SELECT * FROM pokemon WHERE versionId = :versionId ORDER BY pokemonId ASC")
  fun observePokemonByVersion(versionId: Int): Flow<List<PokemonEntity>>

  @Query("SELECT * FROM pokemon ORDER BY pokemonId ASC") fun observeAllPokemon(): Flow<List<PokemonEntity>>

  @Upsert suspend fun upsertPokemon(pokemon: PokemonEntity)

  @Upsert suspend fun upsertPokemons(pokemons: List<PokemonEntity>)

  @Query("SELECT COUNT(*) FROM pokemon") suspend fun getPokemonCount(): Int

  @Query("SELECT COUNT(*) FROM pokemon WHERE versionId = :versionId") suspend fun getPokemonCountByVersion(versionId: Int): Int

  @Query("DELETE FROM pokemon") suspend fun clearAllPokemon()

  @Query("DELETE FROM pokemon WHERE versionId = :versionId") suspend fun clearPokemonByVersion(versionId: Int)

  @Query("SELECT MIN(timestamp) FROM pokemon") suspend fun getOldestTimestamp(): Long?

  @Query("SELECT MIN(timestamp) FROM pokemon WHERE versionId = :versionId") suspend fun getOldestTimestampByVersion(versionId: Int): Long?
}
