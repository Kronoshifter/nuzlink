package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.kronos.nuzlink.data.db.entity.RouteSlotEntity

/**
 * DAO for the `route_slot` table (design D1.3). All functions are `suspend` (D1 stack pin). [upsert] conflicts on the v1 unique index
 * `(playthroughId, route, playerSortOrder)`; `` `order` `` is the frozen SQLite-keyword column name (D1.1), hence the backticks in SQL.
 */
@Dao
interface RouteSlotDao {
  @Upsert suspend fun upsert(entity: RouteSlotEntity): Long

  @Query("SELECT * FROM route_slot WHERE playthroughId = :playthroughId ORDER BY `order`, id")
  suspend fun listByPlaythrough(playthroughId: Long): List<RouteSlotEntity>

  @Query("SELECT * FROM route_slot WHERE route = :route ORDER BY `order`, id") suspend fun listByRoute(route: String): List<RouteSlotEntity>

  /** NULL `captureId` rows (the player missed at this route) are excluded by construction — the column is what is matched. */
  @Query("SELECT * FROM route_slot WHERE captureId = :captureId") suspend fun getByCaptureId(captureId: Long): RouteSlotEntity?
}
