package com.kronos.nuzlink.data.db.cache.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "version")
data class VersionEntity(
  @PrimaryKey val id: Int,
  val name: String,
  val versionGroupId: Int,
  val generationId: Int,
  val timestamp: Long,
)
