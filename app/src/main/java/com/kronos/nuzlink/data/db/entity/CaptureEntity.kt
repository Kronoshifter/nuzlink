package com.kronos.nuzlink.data.db.entity

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason

/**
 * Room v1 table `capture` (design D1). Mirrors [com.kronos.nuzlink.domain.model.Capture] field-for-field. Double FK: playthrough + player,
 * both CASCADE.
 */
@Entity(
  tableName = "capture",
  foreignKeys =
    [
      ForeignKey(
        entity = PlaythroughEntity::class,
        parentColumns = ["id"],
        childColumns = ["playthroughId"],
        onDelete = ForeignKey.CASCADE,
      ),
      ForeignKey(
        entity = PlayerEntity::class,
        parentColumns = ["id"],
        childColumns = ["playerId"],
        onDelete = ForeignKey.CASCADE,
      ),
    ],
  indices =
    [
      Index(value = ["playthroughId", "status"]),
      Index(value = ["playerId", "speciesId"]),
      Index(value = ["location"]),
    ],
)
data class CaptureEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val playthroughId: Long,
  val playerId: Long,
  val speciesId: Int,
  val speciesName: String,
  val level: Int,
  val location: String,
  val status: CaptureStatus,
  val deathReason: DeathReason?,
  val deathReasonDetail: String?,
  val recordedAt: Long,
)
