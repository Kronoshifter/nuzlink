package com.kronos.nuzlink.data.db.entity

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.kronos.nuzlink.domain.model.RuleEnforcement

/** Room v1 table `rule` (design D1). Mirrors [com.kronos.nuzlink.domain.model.Rule] field-for-field. */
@Entity(
  tableName = "rule",
  foreignKeys =
    [
      ForeignKey(
        entity = PlaythroughEntity::class,
        parentColumns = ["id"],
        childColumns = ["playthroughId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index(value = ["playthroughId", "templateId"], unique = true)],
)
data class RuleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val playthroughId: Long,
  val templateId: String,
  val name: String,
  val paramsJson: String,
  val enforcement: RuleEnforcement,
  val displayOrder: Int,
)
