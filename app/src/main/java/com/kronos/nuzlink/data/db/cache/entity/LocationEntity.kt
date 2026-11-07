package com.kronos.nuzlink.data.db.cache.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "location")
data class LocationEntity(
  @PrimaryKey val id: Int,
  val versionId: Int,
  val name: String,
  val timestamp: Long,
)
