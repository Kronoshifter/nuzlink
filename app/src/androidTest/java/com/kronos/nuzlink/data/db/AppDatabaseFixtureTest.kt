package com.kronos.nuzlink.data.db

import androidx.room3.useReaderConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented fixture for the real [AppDatabase] (design D7 acceptance path, device side). The per-test in-memory build with the bundled
 * SQLite driver lives in [AppDatabaseRule] (m0.8) — this fixture only sanity-checks the build itself; the 8-invariant journal suite lands
 * in a later bead.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseFixtureTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  private val database: AppDatabase
    get() = databaseRule.database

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
