package com.kronos.nuzlink.data.db.entity

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** Room v1 table `player` (design D1). Mirrors [com.kronos.nuzlink.domain.model.Player] field-for-field. */
@Entity(
  tableName = "player",
  foreignKeys =
    [
      ForeignKey(
        entity = PlaythroughEntity::class,
        parentColumns = ["id"],
        childColumns = ["playthroughId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index(value = ["playthroughId", "displayOrder"], unique = true)],
)
data class PlayerEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val playthroughId: Long,
  val name: String,
  val displayOrder: Int,
  val gameTitle: String,
)
