package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import com.kronos.nuzlink.data.db.entity.CaptureEntity
import com.kronos.nuzlink.domain.model.CaptureStatus
import com.kronos.nuzlink.domain.model.DeathReason

/** DAO for the `capture` table (design D1.3). All functions are `suspend` (D1 stack pin). */
@Dao
interface CaptureDao {
  @Insert suspend fun insert(entity: CaptureEntity): Long

  /** The only status-write path outside inserts; [status] is the new lifecycle state, the two death fields ride along for DEAD. */
  @Query("UPDATE capture SET status = :status, deathReason = :deathReason, deathReasonDetail = :deathReasonDetail WHERE id = :id")
  suspend fun patchStatus(id: Long, status: CaptureStatus, deathReason: DeathReason?, deathReasonDetail: String?): Int

  @Query("SELECT * FROM capture WHERE playthroughId = :playthroughId AND status = :status ORDER BY recordedAt, id")
  suspend fun getByPlaythroughAndStatus(playthroughId: Long, status: CaptureStatus): List<CaptureEntity>

  /** Dupe counting (design D1.3): how many times this player has seen this pokemon. */
  @Query("SELECT * FROM capture WHERE playerId = :playerId AND pokemonId = :pokemonId ORDER BY recordedAt, id")
  suspend fun getByPlayerAndPokemon(playerId: Long, pokemonId: Int): List<CaptureEntity>

  @Query("SELECT * FROM capture WHERE playerId = :playerId ORDER BY recordedAt, id")
  suspend fun listByPlayer(playerId: Long): List<CaptureEntity>

  @Query("SELECT * FROM capture WHERE location = :location ORDER BY recordedAt, id")
  suspend fun listByLocation(location: String): List<CaptureEntity>

  @Query("SELECT * FROM capture WHERE id = :id") suspend fun getById(id: Long): CaptureEntity?
}
