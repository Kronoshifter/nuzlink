package com.kronos.nuzlink.data.db.entity

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room v1 table `event` (design D1). Mirrors [com.kronos.nuzlink.domain.model.Event] field-for-field. Self-FK on `correctsEventId` is NO
 * ACTION; NULL for originals.
 */
@Entity(
  tableName = "event",
  foreignKeys =
    [
      ForeignKey(
        entity = PlaythroughEntity::class,
        parentColumns = ["id"],
        childColumns = ["playthroughId"],
        onDelete = ForeignKey.CASCADE,
      ),
      ForeignKey(
        entity = EventEntity::class,
        parentColumns = ["id"],
        childColumns = ["correctsEventId"],
        onDelete = ForeignKey.NO_ACTION,
      ),
    ],
  indices = [Index(value = ["playthroughId", "seq"], unique = true)],
)
data class EventEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val playthroughId: Long,
  val seq: Int,
  val type: String,
  val payloadJson: String,
  val correctsEventId: Long?,
  val createdAt: Long,
)
