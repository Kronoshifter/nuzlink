package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.kronos.nuzlink.data.db.entity.RouteSlotEntity

/**
 * DAO for the `route_slot` table (design D1.3). All functions are `suspend` (D1 stack pin). [upsertSlot] conflicts on the v1 unique index
 * `(playthroughId, route, playerSortOrder)` — last-write-wins under OnConflictStrategy.REPLACE.
 */
@Dao
interface RouteSlotDao {
  /**
   * Keyed upsert on the v1 unique index (playthroughId, route, playerSortOrder) — the D1 soul-link slot write path.
   * OnConflictStrategy.REPLACE makes the columns last-write-wins on a natural-key conflict: the conflicting row is removed and the given
   * row inserted. Consequence + contract: the surrogate auto-generated `id` is NOT stable across upserts (remove + reinsert), so callers
   * MUST pass id = 0 — the natural key is the slot's identity, and the returned rowid is always the just-(re)inserted row's. (Verified at
   * m0.10: the frozen v1 schema has no incoming FKs to route_slot, so the unstable surrogate is unobservable outside this table.)
   */
  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSlot(entity: RouteSlotEntity): Long

  @Query("SELECT * FROM route_slot WHERE playthroughId = :playthroughId ORDER BY `order`, id")
  suspend fun listByPlaythrough(playthroughId: Long): List<RouteSlotEntity>

  @Query("SELECT * FROM route_slot WHERE route = :route ORDER BY `order`, id") suspend fun listByRoute(route: String): List<RouteSlotEntity>

  /** NULL `captureId` rows (the player missed at this route) are excluded by construction — the column is what is matched. */
  @Query("SELECT * FROM route_slot WHERE captureId = :captureId") suspend fun getByCaptureId(captureId: Long): RouteSlotEntity?
}
