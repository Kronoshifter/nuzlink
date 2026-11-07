package com.kronos.nuzlink.domain.location

import kotlinx.serialization.Serializable

@Serializable
data class LocationRef(
  val id: Int,
  val versionId: Int,
  val name: String,
)
