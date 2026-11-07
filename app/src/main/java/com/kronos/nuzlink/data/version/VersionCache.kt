package com.kronos.nuzlink.data.version

import com.kronos.nuzlink.data.DatabaseCache
import com.kronos.nuzlink.data.db.cache.dao.VersionDao
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.version.VersionRef
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class VersionCache(
  private val versionDao: VersionDao,
  @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : DatabaseCache<VersionRef, VersionEntity, Int> {
  override suspend fun save(key: Int, item: VersionRef) = withContext(dispatcher) { versionDao.upsertVersion(item.toEntity()) }

  override suspend fun saveAll(items: List<VersionRef>) = withContext(dispatcher) { versionDao.upsertVersions(items.map { it.toEntity() }) }

  override fun stream(key: Int): Flow<VersionRef> = versionDao.observeVersion(key).map { it.toDomain() }

  override fun streamAll(): Flow<List<VersionRef>> = versionDao.observeAllVersions().map { entities -> entities.map { it.toDomain() } }

  override suspend fun isEmpty(): Boolean = withContext(dispatcher) { versionDao.getVersionCount() == 0 }

  suspend fun isExpired(): Boolean {
    val oldest = withContext(dispatcher) { versionDao.getOldestTimestamp() } ?: 0L
    val currentTime = System.currentTimeMillis()

    return (currentTime - oldest) > DatabaseCache.CACHE_TIMEOUT_MILLIS
  }

  override suspend fun clear() = withContext(dispatcher) { versionDao.clearAllVersions() }

  override fun VersionRef.toEntity() =
    VersionEntity(
      id = id,
      name = name,
      versionGroupId = versionGroupId,
      generationId = generationId,
      timestamp = System.currentTimeMillis(),
    )

  override fun VersionEntity.toDomain() =
    VersionRef(
      id = id,
      name = name,
      versionGroupId = versionGroupId,
      generationId = generationId,
    )
}
