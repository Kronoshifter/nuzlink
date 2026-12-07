package com.kronos.nuzlink.data.db

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Shared JUnit4 [TestRule] for on-device DB specs (m0.8): a per-test in-memory [AppDatabase] built with the bundled SQLite driver — no file
 * I/O, query context `Dispatchers.IO`, closed after each test. The canonical setup shape for the m0.8/m0.9/m0.10 androidTest suites; tests
 * read the instance from [database].
 */
class AppDatabaseRule : TestRule {
  lateinit var database: AppDatabase

  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
          Room.inMemoryDatabaseBuilder<AppDatabase>(context)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
          base.evaluate()
        } finally {
          database.close()
        }
      }
    }
}
