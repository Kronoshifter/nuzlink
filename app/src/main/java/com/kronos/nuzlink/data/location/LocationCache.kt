package com.kronos.nuzlink.data.location

import com.kronos.nuzlink.data.DatabaseCache
import com.kronos.nuzlink.data.db.cache.dao.LocationDao
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.location.LocationRef
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class LocationCache(
  private val locationDao: LocationDao,
  @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : DatabaseCache<LocationRef, LocationEntity, Int> {
  override suspend fun save(key: Int, item: LocationRef) = withContext(dispatcher) { locationDao.upsertLocation(item.toEntity()) }

  override suspend fun saveAll(items: List<LocationRef>) =
    withContext(dispatcher) { locationDao.upsertLocations(items.map { it.toEntity() }) }

  override fun stream(key: Int): Flow<LocationRef> = locationDao.observeLocation(key).map { it.toDomain() }

  override fun streamAll(): Flow<List<LocationRef>> = locationDao.observeAllLocations().map { entities -> entities.map { it.toDomain() } }

  fun streamByVersion(versionId: Int): Flow<List<LocationRef>> =
    locationDao.observeLocationsByVersion(versionId).map { entities -> entities.map { it.toDomain() } }

  override suspend fun isEmpty(): Boolean = withContext(dispatcher) { locationDao.getLocationCount() == 0 }

  suspend fun isEmptyByVersion(versionId: Int): Boolean = withContext(dispatcher) { locationDao.getLocationCountByVersion(versionId) == 0 }

  suspend fun isExpiredByVersion(versionId: Int): Boolean {
    val oldest = withContext(dispatcher) { locationDao.getOldestTimestampByVersion(versionId) } ?: 0L
    val currentTime = System.currentTimeMillis()

    return (currentTime - oldest) > DatabaseCache.CACHE_TIMEOUT_MILLIS
  }

  override suspend fun clear() = withContext(dispatcher) { locationDao.clearAllLocations() }

  suspend fun clearByVersion(versionId: Int) = withContext(dispatcher) { locationDao.clearLocationsByVersion(versionId) }

  override fun LocationRef.toEntity() =
    LocationEntity(
      id = id,
      versionId = versionId,
      name = name,
      timestamp = System.currentTimeMillis(),
    )

  override fun LocationEntity.toDomain() =
    LocationRef(
      id = id,
      versionId = versionId,
      name = name,
    )
}
