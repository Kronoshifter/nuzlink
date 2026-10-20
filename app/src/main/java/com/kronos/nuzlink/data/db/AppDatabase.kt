package com.kronos.nuzlink.data.db

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase

/**
 * nuzlink's Room database — the v1 schema gate (design D1, FROZEN).
 *
 * `version = 1` is a fresh-DB deployment: there are no migrations to support, and post-freeze the schema is **additive-only** (new
 * tables/columns/indexes in minor versions; never rename or drop what v1 froze — M5 import re-ids on top of it). `exportSchema` is on by
 * default; KSP exports each version's JSON to `app/schemas/`, which is committed and diffed against D1 by hand at the gate.
 *
 * DAOs are deliberately absent from this class in v1 (they land as a later bead); the entities, their columns, FK actions, and the exact
 * index set ARE the contract.
 */
@ColumnTypeConverters(Converters::class)
@Database(
  entities =
    [
      PlaythroughEntity::class,
      PlayerEntity::class,
      CaptureEntity::class,
      RuleEntity::class,
      EventEntity::class,
      RouteSlotEntity::class,
      PartnerLinkEntity::class,
    ],
  version = 1,
)
abstract class AppDatabase : RoomDatabase()
