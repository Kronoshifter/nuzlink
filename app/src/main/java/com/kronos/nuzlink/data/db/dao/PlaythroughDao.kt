package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import com.kronos.nuzlink.data.db.entity.PlaythroughEntity

/** DAO for the `playthrough` table (design D1.3). All functions are `suspend` (D1 stack pin). */
@Dao
interface PlaythroughDao {
  @Insert suspend fun insert(entity: PlaythroughEntity): Long

  @Query("SELECT * FROM playthrough WHERE id = :id") suspend fun getById(id: Long): PlaythroughEntity?

  @Query("SELECT * FROM playthrough WHERE finishedAt IS NULL ORDER BY startedAt DESC, id DESC")
  suspend fun listActive(): List<PlaythroughEntity>

  @Query("UPDATE playthrough SET finishedAt = :finishedAt WHERE id = :id") suspend fun updateFinishedAt(id: Long, finishedAt: Long?): Int

  @Query("UPDATE playthrough SET nextEventSeq = :next WHERE id = :playthroughId")
  suspend fun updateNextEventSeq(
    playthroughId: Long,
    next: Int,
  ): Int
}
