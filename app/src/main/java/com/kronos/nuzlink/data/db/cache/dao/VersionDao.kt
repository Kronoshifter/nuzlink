package com.kronos.nuzlink.data.db.cache.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VersionDao {

  @Query("SELECT * FROM version WHERE id = :versionId") fun observeVersion(versionId: Int): Flow<VersionEntity>

  @Query("SELECT * FROM version ORDER BY id ASC") fun observeAllVersions(): Flow<List<VersionEntity>>

  @Upsert suspend fun upsertVersion(version: VersionEntity)

  @Upsert suspend fun upsertVersions(versions: List<VersionEntity>)

  @Query("SELECT COUNT(*) FROM version") suspend fun getVersionCount(): Int

  @Query("DELETE FROM version") suspend fun clearAllVersions()

  @Query("SELECT MIN(timestamp) FROM version") suspend fun getOldestTimestamp(): Long?
}
