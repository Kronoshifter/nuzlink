package com.kronos.nuzlink.data

import kotlin.time.Duration.Companion.hours

interface DatabaseCache<Domain, Entity> {
  suspend fun isEmpty(): Boolean

  suspend fun isNotEmpty() = !isEmpty()

  suspend fun clear()

  fun Domain.toEntity(): Entity

  fun Entity.toDomain(): Domain

  companion object {
    val CACHE_TIMEOUT_MILLIS = 24.hours.inWholeMilliseconds
  }
}
