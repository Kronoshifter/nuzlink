package com.kronos.nuzlink.data.db.cache.entity

import androidx.room3.Entity

@Entity(
  tableName = "location",
  primaryKeys = ["id", "versionId"],
)
data class LocationEntity(
  val id: Int,
  val versionId: Int,
  val name: String,
  val timestamp: Long,
)
