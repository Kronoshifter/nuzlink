package com.kronos.nuzlink.data.db.entity

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room v1 table `route_slot` (design D1). Mirrors [com.kronos.nuzlink.domain.model.RouteSlot] field-for-field. `captureId` NULL = that
 * player missed at this route; `order` is the frozen SQLite-keyword column name (D1.1).
 */
@Entity(
  tableName = "route_slot",
  foreignKeys =
    [
      ForeignKey(
        entity = PlaythroughEntity::class,
        parentColumns = ["id"],
        childColumns = ["playthroughId"],
        onDelete = ForeignKey.CASCADE,
      ),
      ForeignKey(
        entity = CaptureEntity::class,
        parentColumns = ["id"],
        childColumns = ["captureId"],
        onDelete = ForeignKey.CASCADE,
      ),
    ],
  indices =
    [
      Index(value = ["playthroughId", "route", "playerSortOrder"], unique = true),
      Index(value = ["captureId"]),
    ],
)
data class RouteSlotEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val playthroughId: Long,
  val route: String,
  val order: Int,
  val playerSortOrder: Int,
  val captureId: Long?,
)
