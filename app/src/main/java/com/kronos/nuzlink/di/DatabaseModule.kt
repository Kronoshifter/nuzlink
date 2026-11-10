package com.kronos.nuzlink.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.kronos.nuzlink.data.db.AppDatabase
import com.kronos.nuzlink.data.db.JournalWriterImpl
import com.kronos.nuzlink.data.db.cache.dao.LocationDao
import com.kronos.nuzlink.data.db.cache.dao.PokemonDao
import com.kronos.nuzlink.data.db.cache.dao.VersionDao
import com.kronos.nuzlink.data.db.dao.CaptureDao
import com.kronos.nuzlink.data.db.dao.EventDao
import com.kronos.nuzlink.data.db.dao.PartnerLinkDao
import com.kronos.nuzlink.data.db.dao.PlayerDao
import com.kronos.nuzlink.data.db.dao.PlaythroughDao
import com.kronos.nuzlink.data.db.dao.RouteSlotDao
import com.kronos.nuzlink.data.db.dao.RuleDao
import com.kronos.nuzlink.domain.event.JournalWriter
import kotlinx.coroutines.CoroutineDispatcher
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.onClose
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Database graph (design D2). The AppDatabase eager `single(createdAtStart)` is the one justified eager singleton. The seven DAO `factory`
 * bindings are compile-time projections of the frozen schema; [JournalWriter] (D8) binds to its impl so features inject the contract.
 * Repository factories land in later beads.
 */
val databaseModule =
  module(createdAtStart = true) {
    includes(dispatcherModule)
    single { create(::createDatabase) } onClose { it?.close() }
    factory { create(::playthroughDao) }
    factory { create(::playerDao) }
    factory { create(::captureDao) }
    factory { create(::ruleDao) }
    factory { create(::eventDao) }
    factory { create(::routeSlotDao) }
    factory { create(::partnerLinkDao) }
    factory { create(::versionDao) }
    factory { create(::locationDao) }
    factory { create(::pokemonDao) }
    single<JournalWriterImpl>() bind JournalWriter::class
  }

private const val NUZLINK_DB_NAME = "nuzlink.db"

private fun createDatabase(
  context: Context,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) =
  Room.databaseBuilder<AppDatabase>(
      context = context,
      name = NUZLINK_DB_NAME,
    )
    .setQueryCoroutineContext(dispatcher)
    .setDriver(AndroidSQLiteDriver())
    .build()

private fun playthroughDao(db: AppDatabase): PlaythroughDao = db.playthroughDao()

private fun playerDao(db: AppDatabase): PlayerDao = db.playerDao()

private fun captureDao(db: AppDatabase): CaptureDao = db.captureDao()

private fun ruleDao(db: AppDatabase): RuleDao = db.ruleDao()

private fun eventDao(db: AppDatabase): EventDao = db.eventDao()

private fun routeSlotDao(db: AppDatabase): RouteSlotDao = db.routeSlotDao()

private fun partnerLinkDao(db: AppDatabase): PartnerLinkDao = db.partnerLinkDao()

private fun versionDao(db: AppDatabase): VersionDao = db.versionDao()

private fun locationDao(db: AppDatabase): LocationDao = db.locationDao()

private fun pokemonDao(db: AppDatabase): PokemonDao = db.pokemonDao()
