package com.kronos.nuzlink.data

import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.Flow

interface DatabaseCache<Domain, Entity, Key> {
  suspend fun save(key: Key, item: Domain)

  suspend fun saveAll(items: List<Domain>)

  fun stream(key: Key): Flow<Domain>

  fun streamAll(): Flow<List<Domain>>

  suspend fun isEmpty(): Boolean

  suspend fun isNotEmpty() = !isEmpty()

  suspend fun clear()

  fun Domain.toEntity(): Entity

  fun Entity.toDomain(): Domain

  companion object {
    val CACHE_TIMEOUT_MILLIS = 24.hours.inWholeMilliseconds
  }
}
