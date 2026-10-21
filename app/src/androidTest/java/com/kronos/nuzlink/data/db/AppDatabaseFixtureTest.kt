package com.kronos.nuzlink.data.db

import android.content.Context
import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented fixture for the real [AppDatabase] (design D7 acceptance path, device side). Builds the m0.6 gate artifact in-memory with
 * the bundled SQLite driver — no file I/O, per-test instance, closed in [closeDatabase]. The 8-invariant journal suite and the DAOs land in
 * later beads, so this fixture only sanity-checks the build itself.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseFixtureTest {
  private lateinit var database: AppDatabase

  @Before
  fun createDatabase() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    database =
      Room.inMemoryDatabaseBuilder<AppDatabase>(context).setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
  }

  @After
  fun closeDatabase() {
    database.close()
  }

  @Test
  fun fixtureBuildsRealAppDatabaseInMemory() {
    assertEquals(1, userVersion)
  }

  @Test
  fun schemaV1TablesExist() {
    val expected = setOf("capture", "event", "partner_link", "player", "playthrough", "route_slot", "rule")
    val missing = expected - tableNames.toSet()
    assertTrue("missing tables: $missing, present: $tableNames", missing.isEmpty())
  }

  private val userVersion: Int
    get() = runBlocking {
      database.useReaderConnection { connection ->
        connection.usePrepared("PRAGMA user_version") { statement -> if (statement.step()) statement.getInt(0) else -1 }
      }
    }

  private val tableNames: List<String>
    get() = runBlocking {
      database.useReaderConnection { connection ->
        connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'table'") { statement ->
          val names = mutableListOf<String>()
          while (statement.step()) {
            names += statement.getText(0)
          }
          names.sorted()
        }
      }
    }
}
