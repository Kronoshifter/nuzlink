package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.kronos.nuzlink.data.db.entity.PartnerLinkEntity

/**
 * DAO for the `partner_link` table (design D1.3). All functions are `suspend` (D1 stack pin). [upsert] conflicts on the v1 unique index
 * `(playthroughId, route)`; `` `order` `` is the frozen SQLite-keyword column name (D1.1), hence the backticks in SQL.
 */
@Dao
interface PartnerLinkDao {
  @Upsert suspend fun upsert(entity: PartnerLinkEntity): Long

  @Query("SELECT * FROM partner_link WHERE playthroughId = :playthroughId ORDER BY `order`, id")
  suspend fun listByPlaythrough(playthroughId: Long): List<PartnerLinkEntity>

  /** Unique per route by the v1 index — at most one row. */
  @Query("SELECT * FROM partner_link WHERE route = :route") suspend fun getByRoute(route: String): PartnerLinkEntity?

  @Query("UPDATE partner_link SET createdEventId = :createdEventId WHERE id = :id")
  suspend fun setCreatedEventId(id: Long, createdEventId: Long?): Int
}
