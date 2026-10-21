package com.kronos.nuzlink.data.db.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

/** Room v1 table `playthrough` (design D1). Mirrors [com.kronos.nuzlink.domain.model.Playthrough] field-for-field. */
@Entity(tableName = "playthrough")
data class PlaythroughEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val name: String,
  val region: String,
  val generation: Int,
  val startedAt: Long,
  val finishedAt: Long?,
  /** D1.2 per-run event sequence allocator; `DEFAULT 1` so inserts omitting it get the first seq. */
  @ColumnInfo(defaultValue = "1") val nextEventSeq: Int,
)
