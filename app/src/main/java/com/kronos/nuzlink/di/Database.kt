package com.kronos.nuzlink.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.kronos.nuzlink.data.db.AppDatabase
import org.koin.core.module.dsl.createdAtStart
import org.koin.core.module.dsl.withOptions
import org.koin.dsl.module
import org.koin.dsl.onClose
import org.koin.plugin.module.dsl.create

/**
 * Database graph (design D2). The AppDatabase eager `single(createdAtStart)` lands with the Room v1 schema bead — the DB is the one
 * justified eager singleton. Built with the Room 3 construction API; DAO bindings and the JournalWriter impl (D8) land in later beads, as
 * do repository factories.
 */
val databaseModule = module { single { create(::createDatabase) } withOptions { createdAtStart() } onClose { it?.close() } }

private const val NUZLINK_DB_NAME = "nuzlink.db"

private fun createDatabase(context: Context, dispatchers: DispatcherProvider) =
  Room.databaseBuilder<AppDatabase>(
      context = context,
      name = NUZLINK_DB_NAME,
    )
    .setQueryCoroutineContext(dispatchers.io)
    .setDriver(AndroidSQLiteDriver())
    .build()
