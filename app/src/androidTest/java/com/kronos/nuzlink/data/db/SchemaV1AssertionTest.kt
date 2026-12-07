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
 * The v1 schema gate (design D1, FROZEN) checked against the real in-memory database: exactly the ten entity tables — the seven playthrough
 * tables plus the three reference-cache tables (`version`, `location`, `pokemon`) — and exactly the named index set committed in
 * `app/schemas/com.kronos.nuzlink.data.db.AppDatabase/1.json`. Only `origin = 'c'` CREATE INDEX statements are compared, so SQLite's
 * internal PK/UNIQUE auto-indexes and Room's own bookkeeping tables (`room_master_table`, `android_metadata`, `sqlite_sequence`) stay
 * outside the frozen contract.
 */
@RunWith(AndroidJUnit4::class)
class SchemaV1AssertionTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  private val database: AppDatabase
    get() = databaseRule.database

  private val exportedTables =
    setOf("capture", "event", "location", "partner_link", "player", "playthrough", "pokemon", "route_slot", "rule", "version")

  private val exportedIndexes: Map<String, Set<String>> =
    linkedMapOf(
      "capture" to setOf("index_capture_location", "index_capture_playerId_pokemonId", "index_capture_playthroughId_status"),
      "event" to setOf("index_event_playthroughId_seq"),
      "location" to emptySet(),
      "partner_link" to setOf("index_partner_link_playthroughId_route"),
      "player" to setOf("index_player_playthroughId_displayOrder"),
      "playthrough" to emptySet(),
      "pokemon" to emptySet(),
      "route_slot" to setOf("index_route_slot_captureId", "index_route_slot_playthroughId_route_playerSortOrder"),
      "rule" to setOf("index_rule_playthroughId_templateId"),
      "version" to emptySet(),
    )

  @Test
  fun v1SchemaExposesExactlyTheTenExportedTables() {
    val actual = tableNames
    val missing = exportedTables - actual
    val unexpected = actual - exportedTables
    assertTrue("missing tables: $missing, present: $actual", missing.isEmpty())
    assertTrue("unexpected tables: $unexpected, present: $actual", unexpected.isEmpty())
    assertEquals(10, actual.size)
  }

  @Test
  fun v1SchemaExposesExactlyTheExportedNamedIndexSet() {
    val deviations = exportedTables.flatMap { table ->
      val expected = exportedIndexes[table] ?: emptySet()
      val found = indexNames(table)
      (expected - found).map { "missing index `$it` on `$table`" } + (found - expected).map { "unexpected index `$it` on `$table`" }
    }
    assertTrue("index set deviations: $deviations", deviations.isEmpty())
  }

  private val tableNames: Set<String>
    get() = runBlocking {
      database.useReaderConnection { connection ->
        connection.usePrepared(
          "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata' " +
            "AND name <> 'room_master_table'"
        ) { statement ->
          val names = mutableListOf<String>()
          while (statement.step()) {
            names += statement.getText(0)
          }
          names.toSet()
        }
      }
    }

  private fun indexNames(table: String): Set<String> = runBlocking {
    database.useReaderConnection { connection ->
      connection.usePrepared("SELECT name FROM pragma_index_list('$table') WHERE origin = 'c'") { statement ->
        val names = mutableListOf<String>()
        while (statement.step()) {
          names += statement.getText(0)
        }
        names.toSet()
      }
    }
  }
}
