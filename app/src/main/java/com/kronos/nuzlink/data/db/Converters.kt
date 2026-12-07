package com.kronos.nuzlink.data.db

import androidx.room3.ColumnTypeConverter
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason
import com.kronos.nuzlink.domain.model.RuleEnforcement

/**
 * Room 3 column type converters (design D1): the three enum columns map to TEXT by name. Registered on [AppDatabase] via
 * `@ColumnTypeConverters`. No other converters exist in v1.
 */
object Converters {
  @ColumnTypeConverter fun captureStatusToDb(status: CaptureStatus?): String? = status?.name

  @ColumnTypeConverter fun dbToCaptureStatus(value: String?): CaptureStatus? = value?.let { CaptureStatus.valueOf(it) }

  @ColumnTypeConverter fun deathReasonToDb(reason: DeathReason?): String? = reason?.name

  @ColumnTypeConverter fun dbToDeathReason(value: String?): DeathReason? = value?.let { DeathReason.valueOf(it) }

  @ColumnTypeConverter fun ruleEnforcementToDb(enforcement: RuleEnforcement?): String? = enforcement?.name

  @ColumnTypeConverter fun dbToRuleEnforcement(value: String?): RuleEnforcement? = value?.let { RuleEnforcement.valueOf(it) }
}
