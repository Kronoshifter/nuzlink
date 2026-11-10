package com.kronos.nuzlink.data.db.cache.entity

import androidx.room3.Entity

@Entity(
  tableName = "pokemon",
  primaryKeys = ["pokemonId", "versionId"],
)
data class PokemonEntity(
  val pokemonId: Int,
  val versionId: Int,
  val speciesId: Int,
  val name: String,
  val front: String?,
  val back: String?,
  val timestamp: Long,
)
