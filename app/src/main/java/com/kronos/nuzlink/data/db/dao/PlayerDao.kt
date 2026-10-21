package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import com.kronos.nuzlink.data.db.entity.PlayerEntity

/** DAO for the `player` table (design D1.3). All functions are `suspend` (D1 stack pin). */
@Dao
interface PlayerDao {
  @Insert suspend fun insert(entity: PlayerEntity): Long

  @Query("DELETE FROM player WHERE id = :id") suspend fun delete(id: Long)

  @Query("SELECT * FROM player WHERE playthroughId = :playthroughId ORDER BY displayOrder, id")
  suspend fun listByPlaythrough(playthroughId: Long): List<PlayerEntity>

  @Query("SELECT COUNT(*) FROM player WHERE playthroughId = :playthroughId") suspend fun countByPlaythrough(playthroughId: Long): Int
}
