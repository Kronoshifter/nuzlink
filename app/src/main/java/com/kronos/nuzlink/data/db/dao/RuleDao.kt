package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import com.kronos.nuzlink.data.db.entity.RuleEntity

/** DAO for the `rule` table (design D1.3). All functions are `suspend` (D1 stack pin). */
@Dao
interface RuleDao {
  @Insert suspend fun insert(entity: RuleEntity): Long

  @Query("SELECT * FROM rule WHERE playthroughId = :playthroughId ORDER BY displayOrder, id")
  suspend fun listByPlaythrough(playthroughId: Long): List<RuleEntity>

  /** Unique per (playthrough, template) by the v1 index — at most one row. */
  @Query("SELECT * FROM rule WHERE playthroughId = :playthroughId AND templateId = :templateId")
  suspend fun getByPlaythroughAndTemplate(playthroughId: Long, templateId: String): RuleEntity?
}
