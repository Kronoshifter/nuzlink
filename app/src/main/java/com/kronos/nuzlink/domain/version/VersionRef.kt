package com.kronos.nuzlink.domain.version

import kotlinx.serialization.Serializable

@Serializable
data class VersionRef(
  val id: Int,
  val name: String,
  val versionGroupId: Int,
  val generationId: Int,
)
