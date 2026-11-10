package com.kronos.nuzlink.data.db

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase
import com.kronos.nuzlink.data.db.cache.dao.LocationDao
import com.kronos.nuzlink.data.db.cache.dao.PokemonDao
import com.kronos.nuzlink.data.db.cache.dao.VersionDao
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import com.kronos.nuzlink.data.db.cache.entity.PokemonEntity
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import com.kronos.nuzlink.data.db.dao.CaptureDao
import com.kronos.nuzlink.data.db.dao.EventDao
import com.kronos.nuzlink.data.db.dao.PartnerLinkDao
import com.kronos.nuzlink.data.db.dao.PlayerDao
import com.kronos.nuzlink.data.db.dao.PlaythroughDao
import com.kronos.nuzlink.data.db.dao.RouteSlotDao
import com.kronos.nuzlink.data.db.dao.RuleDao
import com.kronos.nuzlink.data.db.entity.CaptureEntity
import com.kronos.nuzlink.data.db.entity.EventEntity
import com.kronos.nuzlink.data.db.entity.PartnerLinkEntity
import com.kronos.nuzlink.data.db.entity.PlayerEntity
import com.kronos.nuzlink.data.db.entity.PlaythroughEntity
import com.kronos.nuzlink.data.db.entity.RouteSlotEntity
import com.kronos.nuzlink.data.db.entity.RuleEntity

/**
 * nuzlink's Room database — the v1 schema gate (design D1, FROZEN).
 *
 * `version = 1` is a fresh-DB deployment: there are no migrations to support, and post-freeze the schema is **additive-only** (new
 * tables/columns/indexes in minor versions; never rename or drop what v1 froze — M5 import re-ids on top of it). `exportSchema` is on by
 * default; KSP exports each version's JSON to `app/schemas/`, which is committed and diffed against D1 by hand at the gate.
 *
 * The DAO accessors (design D1.3) are compile-time projections of the frozen schema — adding them changes no SQL, so the exported v1 schema
 * JSON must stay byte-identical; the entities, their columns, FK actions, and the exact index set ARE the contract.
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
      VersionEntity::class,
      LocationEntity::class,
      PokemonEntity::class,
    ],
  version = 1,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun playthroughDao(): PlaythroughDao

  abstract fun playerDao(): PlayerDao

  abstract fun captureDao(): CaptureDao

  abstract fun ruleDao(): RuleDao

  abstract fun eventDao(): EventDao

  abstract fun routeSlotDao(): RouteSlotDao

  abstract fun partnerLinkDao(): PartnerLinkDao

  abstract fun versionDao(): VersionDao

  abstract fun locationDao(): LocationDao

  abstract fun pokemonDao(): PokemonDao
}
