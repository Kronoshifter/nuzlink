package com.kronos.nuzlink.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kronos.nuzlink.data.db.entity.CaptureEntity
import com.kronos.nuzlink.data.db.entity.EventEntity
import com.kronos.nuzlink.data.db.entity.PartnerLinkEntity
import com.kronos.nuzlink.data.db.entity.PlayerEntity
import com.kronos.nuzlink.data.db.entity.PlaythroughEntity
import com.kronos.nuzlink.data.db.entity.RouteSlotEntity
import com.kronos.nuzlink.data.db.entity.RuleEntity
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason
import com.kronos.nuzlink.domain.model.RuleEnforcement
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device round-trip spec for the D1.3 DAO surface (m0.8): a full FK-ordered fixture (playthrough → player → rule → capture → event →
 * route_slot → partner_link) is seeded per test, every table is read back through its DAO and asserted field-for-field, then the
 * non-trivial SQL is exercised minimally. No journal invariants (m0.10), no transactions beyond what a single DAO method needs (m0.9).
 */
@RunWith(AndroidJUnit4::class)
class DaoRoundTripTest {
  @get:Rule val databaseRule = AppDatabaseRule()

  // Assigned by [seedFixture] before every test runs.
  private var playthroughId: Long = 0L
  private var playerId: Long = 0L
  private var ruleId: Long = 0L
  private var captureId: Long = 0L
  private var eventId: Long = 0L

  private val startedAt = 1_700_000_000_000L

  @Before
  fun seedFixture() {
    runBlocking {
      val db = databaseRule.database
      playthroughId =
        db
          .playthroughDao()
          .insert(
            PlaythroughEntity(
              id = 0,
              name = "Kanto Run",
              region = "kanto",
              generation = 1,
              startedAt = startedAt,
              finishedAt = null,
              nextEventSeq = 1,
            )
          )
      playerId =
        db
          .playerDao()
          .insert(PlayerEntity(id = 0, playthroughId = playthroughId, name = "Red", displayOrder = 0, gameTitle = "Pokemon Red"))
      ruleId =
        db
          .ruleDao()
          .insert(
            RuleEntity(
              id = 0,
              playthroughId = playthroughId,
              templateId = "no-dupe-capture",
              name = "No Duplicate Captures",
              paramsJson = "{}",
              enforcement = RuleEnforcement.ENFORCE,
              displayOrder = 0,
            )
          )
      captureId =
        db
          .captureDao()
          .insert(
            CaptureEntity(
              id = 0,
              playthroughId = playthroughId,
              playerId = playerId,
              pokemonId = 4,
              speciesName = "Charmander",
              level = 5,
              location = "Route 1",
              status = CaptureStatus.ALIVE,
              deathReason = null,
              deathReasonDetail = null,
              recordedAt = startedAt + 1_000,
            )
          )
      eventId =
        db
          .eventDao()
          .insert(
            EventEntity(
              id = 0,
              playthroughId = playthroughId,
              seq = 1,
              type = "capture.created",
              payloadJson = """{"speciesId":4}""",
              correctsEventId = null,
              createdAt = startedAt + 1_000,
            )
          )
      val slotId =
        db
          .routeSlotDao()
          .upsertSlot(
            RouteSlotEntity(id = 0, playthroughId = playthroughId, route = "Route 1", order = 0, playerSortOrder = 0, captureId = captureId)
          )
      val linkId =
        db
          .partnerLinkDao()
          .upsert(PartnerLinkEntity(id = 0, playthroughId = playthroughId, route = "Route 1", order = 0, createdEventId = null))
      assertEquals(1L, slotId)
      assertEquals(1L, linkId)
    }
  }

  @Test
  fun everyTableRoundTripsInsertAndRead() {
    val db = databaseRule.database
    runBlocking {
      val playthroughDao = db.playthroughDao()
      val playerDao = db.playerDao()
      val ruleDao = db.ruleDao()
      val captureDao = db.captureDao()
      val eventDao = db.eventDao()
      val routeSlotDao = db.routeSlotDao()
      val partnerLinkDao = db.partnerLinkDao()

      assertEquals(
        PlaythroughEntity(playthroughId, "Kanto Run", "kanto", 1, startedAt, null, 1),
        playthroughDao.getById(playthroughId),
      )

      val players = playerDao.listByPlaythrough(playthroughId)
      assertEquals(listOf(PlayerEntity(playerId, playthroughId, "Red", 0, "Pokemon Red")), players)

      val rules = ruleDao.listByPlaythrough(playthroughId)
      assertEquals(
        listOf(RuleEntity(ruleId, playthroughId, "no-dupe-capture", "No Duplicate Captures", "{}", RuleEnforcement.ENFORCE, 0)),
        rules,
      )
      assertEquals(rules.single(), ruleDao.getByPlaythroughAndTemplate(playthroughId, "no-dupe-capture"))

      val capture = captureDao.getById(captureId)!!
      assertEquals(4, capture.pokemonId)
      assertEquals(CaptureStatus.ALIVE, capture.status)
      assertEquals(listOf(capture), captureDao.listByPlayer(playerId))
      assertEquals(listOf(capture), captureDao.getByPlayerAndPokemon(playerId, 4))
      assertEquals(listOf(capture), captureDao.listByLocation("Route 1"))

      val events = eventDao.listByPlaythrough(playthroughId)
      assertEquals(
        listOf(EventEntity(eventId, playthroughId, 1, "capture.created", """{"speciesId":4}""", null, startedAt + 1_000)),
        events,
      )
      assertEquals(events.single(), eventDao.getById(eventId))

      val slots = routeSlotDao.listByPlaythrough(playthroughId)
      assertEquals(1, slots.size)
      assertEquals("Route 1", slots.single().route)
      assertEquals(captureId, slots.single().captureId)
      assertEquals(slots.single(), routeSlotDao.getByCaptureId(captureId))

      val links = partnerLinkDao.listByPlaythrough(playthroughId)
      assertEquals(1, links.size)
      assertEquals(links.single(), partnerLinkDao.getByRoute("Route 1"))
    }
  }

  @Test
  fun patchStatusMovesCaptureToDead() {
    val captureDao = databaseRule.database.captureDao()
    runBlocking {
      captureDao.patchStatus(captureId, CaptureStatus.DEAD, DeathReason.BATTLE, "Fell to Pikachu")
      val patched = captureDao.getById(captureId)!!
      assertEquals(CaptureStatus.DEAD, patched.status)
      assertEquals(DeathReason.BATTLE, patched.deathReason)
      assertEquals("Fell to Pikachu", patched.deathReasonDetail)
      assertEquals(listOf(patched), captureDao.getByPlaythroughAndStatus(playthroughId, CaptureStatus.DEAD))
      assertEquals(emptyList<CaptureEntity>(), captureDao.getByPlaythroughAndStatus(playthroughId, CaptureStatus.ALIVE))
    }
  }

  @Test
  fun updatePayloadInPlaceRewritesJsonOnly() {
    val eventDao = databaseRule.database.eventDao()
    runBlocking {
      val correctionId =
        eventDao.insert(
          EventEntity(
            id = 0,
            playthroughId = playthroughId,
            seq = 2,
            type = "capture.corrected",
            payloadJson = """{"old":1}""",
            correctsEventId = eventId,
            createdAt = startedAt + 2_000,
          )
        )
      eventDao.updatePayloadInPlace(correctionId, """{"old":1,"corrected":true}""")
      val updated = eventDao.getById(correctionId)!!
      assertEquals("""{"old":1,"corrected":true}""", updated.payloadJson)
      assertEquals(2, updated.seq)
      assertEquals("capture.corrected", updated.type)
      assertEquals(eventId, updated.correctsEventId)
      assertEquals(startedAt + 2_000, updated.createdAt)
    }
  }

  @Test
  fun routeSlotUpsertOverwritesOnConflictKey() {
    val routeSlotDao = databaseRule.database.routeSlotDao()
    runBlocking {
      val original = routeSlotDao.listByPlaythrough(playthroughId).single()
      routeSlotDao.upsertSlot(
        RouteSlotEntity(
          id = 0,
          playthroughId = original.playthroughId,
          route = original.route,
          order = 3,
          playerSortOrder = original.playerSortOrder,
          captureId = null,
        )
      )
      val remaining = routeSlotDao.listByPlaythrough(playthroughId)
      assertEquals(1, remaining.size)
      // REPLACE resolves the conflict by remove + reinsert — the surrogate id is deliberately not stable; the natural key is the slot's
      // identity.
      assertEquals(original.route, remaining.single().route)
      assertEquals(original.playerSortOrder, remaining.single().playerSortOrder)
      assertEquals(3, remaining.single().order)
      assertNull(remaining.single().captureId)
      assertNull(routeSlotDao.getByCaptureId(captureId))
    }
  }

  @Test
  fun partnerLinkUpsertOverwritesAndSetCreatedEventId() {
    val partnerLinkDao = databaseRule.database.partnerLinkDao()
    runBlocking {
      val original = partnerLinkDao.listByPlaythrough(playthroughId).single()
      partnerLinkDao.upsert(original.copy(order = 7))
      val remaining = partnerLinkDao.listByPlaythrough(playthroughId)
      assertEquals(1, remaining.size)
      assertEquals(7, remaining.single().order)
      partnerLinkDao.setCreatedEventId(remaining.single().id, eventId)
      assertEquals(eventId, partnerLinkDao.getByRoute("Route 1")!!.createdEventId)
    }
  }

  @Test
  fun playerCountDisplayOrderingAndDelete() {
    val playerDao = databaseRule.database.playerDao()
    runBlocking {
      playerDao.insert(PlayerEntity(id = 0, playthroughId = playthroughId, name = "Blue", displayOrder = 2, gameTitle = "Pokemon Blue"))
      playerDao.insert(PlayerEntity(id = 0, playthroughId = playthroughId, name = "Green", displayOrder = 1, gameTitle = "Pokemon Green"))
      assertEquals(3, playerDao.countByPlaythrough(playthroughId))
      assertEquals(listOf(0, 1, 2), playerDao.listByPlaythrough(playthroughId).map { it.displayOrder })
      playerDao.delete(playerId)
      assertEquals(2, playerDao.countByPlaythrough(playthroughId))
      assertEquals(emptyList<PlayerEntity>(), playerDao.listByPlaythrough(playthroughId).filter { it.name == "Red" })
    }
  }

  @Test
  fun listActiveFiltersFinishedAndAllocatorAdvances() {
    val playthroughDao = databaseRule.database.playthroughDao()
    runBlocking {
      val finishedId = playthroughDao.insert(PlaythroughEntity(0, "Johto Run", "johto", 2, startedAt + 1, startedAt + 2, 1))
      assertEquals(listOf(playthroughId), playthroughDao.listActive().map { it.id })
      playthroughDao.updateFinishedAt(playthroughId, startedAt + 3)
      assertEquals(startedAt + 3, playthroughDao.getById(playthroughId)!!.finishedAt)
      assertEquals(emptyList<PlaythroughEntity>(), playthroughDao.listActive())
      playthroughDao.updateNextEventSeq(playthroughId, 7)
      assertEquals(7, playthroughDao.getById(playthroughId)!!.nextEventSeq)
      assertEquals(startedAt + 2, playthroughDao.getById(finishedId)!!.finishedAt)
    }
  }
}
