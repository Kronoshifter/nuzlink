package com.kronos.nuzlink.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.kronos.nuzlink.data.db.AppDatabase
import com.kronos.nuzlink.data.db.JournalWriterImpl
import com.kronos.nuzlink.data.db.dao.CaptureDao
import com.kronos.nuzlink.data.db.dao.EventDao
import com.kronos.nuzlink.data.db.dao.PartnerLinkDao
import com.kronos.nuzlink.data.db.dao.PlayerDao
import com.kronos.nuzlink.data.db.dao.PlaythroughDao
import com.kronos.nuzlink.data.db.dao.RouteSlotDao
import com.kronos.nuzlink.data.db.dao.RuleDao
import com.kronos.nuzlink.domain.event.JournalWriter
import org.koin.core.module.dsl.createdAtStart
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.withOptions
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.onClose
import org.koin.plugin.module.dsl.create

/**
 * Database graph (design D2). The AppDatabase eager `single(createdAtStart)` is the one justified eager singleton. The seven DAO `factory`
 * bindings are compile-time projections of the frozen schema; [JournalWriter] (D8) binds to its impl so features inject the contract.
 * Repository factories land in later beads.
 */
val databaseModule = module {
  single { create(::createDatabase) } withOptions { createdAtStart() } onClose { it?.close() }
  factory { create(::playthroughDao) } withOptions { createdAtStart() }
  factory { create(::playerDao) } withOptions { createdAtStart() }
  factory { create(::captureDao) } withOptions { createdAtStart() }
  factory { create(::ruleDao) } withOptions { createdAtStart() }
  factory { create(::eventDao) } withOptions { createdAtStart() }
  factory { create(::routeSlotDao) } withOptions { createdAtStart() }
  factory { create(::partnerLinkDao) } withOptions { createdAtStart() }
  singleOf(::JournalWriterImpl) bind JournalWriter::class
}

private const val NUZLINK_DB_NAME = "nuzlink.db"

private fun createDatabase(context: Context, dispatchers: DispatcherProvider) =
  Room.databaseBuilder<AppDatabase>(
      context = context,
      name = NUZLINK_DB_NAME,
    )
    .setQueryCoroutineContext(dispatchers.io)
    .setDriver(AndroidSQLiteDriver())
    .build()

private fun playthroughDao(db: AppDatabase): PlaythroughDao = db.playthroughDao()

private fun playerDao(db: AppDatabase): PlayerDao = db.playerDao()

private fun captureDao(db: AppDatabase): CaptureDao = db.captureDao()

private fun ruleDao(db: AppDatabase): RuleDao = db.ruleDao()

private fun eventDao(db: AppDatabase): EventDao = db.eventDao()

private fun routeSlotDao(db: AppDatabase): RouteSlotDao = db.routeSlotDao()

private fun partnerLinkDao(db: AppDatabase): PartnerLinkDao = db.partnerLinkDao()
