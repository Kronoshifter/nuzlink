package com.kronos.nuzlink.data.db.entity

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room v1 table `partner_link` (design D1). Mirrors [com.kronos.nuzlink.domain.model.PartnerLink] field-for-field. `createdEventId` is NO
 * ACTION, NULL until M4 sets it; `order` is the frozen SQLite-keyword column name (D1.1).
 */
@Entity(
  tableName = "partner_link",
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
        childColumns = ["createdEventId"],
        onDelete = ForeignKey.NO_ACTION,
      ),
    ],
  indices = [Index(value = ["playthroughId", "route"], unique = true)],
)
data class PartnerLinkEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val playthroughId: Long,
  val route: String,
  val order: Int,
  val createdEventId: Long?,
)
