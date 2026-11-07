package com.kronos.nuzlink.data.db.cache.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {
  @Query("SELECT * FROM location WHERE id = :locationId") fun observeLocation(locationId: Int): Flow<LocationEntity>

  @Query("SELECT * FROM location ORDER BY id ASC") fun observeAllLocations(): Flow<List<LocationEntity>>

  @Query("SELECT * FROM location WHERE versionId = :versionId ORDER BY id ASC")
  fun observeLocationsByVersion(versionId: Int): Flow<List<LocationEntity>>

  @Upsert suspend fun upsertLocation(location: LocationEntity)

  @Upsert suspend fun upsertLocations(locations: List<LocationEntity>)

  @Query("SELECT COUNT(*) FROM location") suspend fun getLocationCount(): Int

  @Query("SELECT COUNT(*) FROM location WHERE versionId = :versionId") suspend fun getLocationCountByVersion(versionId: Int): Int

  @Query("DELETE FROM location") suspend fun clearAllLocations()

  @Query("DELETE FROM location WHERE versionId = :versionId") suspend fun clearLocationsByVersion(versionId: Int)

  @Query("SELECT MIN(timestamp) FROM location WHERE versionId = :versionId") suspend fun getOldestTimestampByVersion(versionId: Int): Long?
}
