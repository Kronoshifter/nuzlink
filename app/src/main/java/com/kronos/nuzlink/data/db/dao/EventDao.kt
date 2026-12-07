package com.kronos.nuzlink.data.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import com.kronos.nuzlink.data.db.entity.EventEntity

/** DAO for the `event` table (design D1.3). All functions are `suspend` (D1 stack pin). */
@Dao
interface EventDao {
  @Insert suspend fun insert(entity: EventEntity): Long

  @Query("SELECT * FROM event WHERE playthroughId = :playthroughId ORDER BY seq, id")
  suspend fun listByPlaythrough(playthroughId: Long): List<EventEntity>

  @Query("SELECT * FROM event WHERE id = :id") suspend fun getById(id: Long): EventEntity?

  /** Metadata corrections only (design D1.3) — the payload is otherwise append-only history. */
  @Query("UPDATE event SET payloadJson = :payloadJson WHERE id = :id") suspend fun updatePayloadInPlace(id: Long, payloadJson: String): Int

  /**
   * M3 reorder shape (design D1.2/D1.3): bulk `seq` rewrite so [orderedIds] hold consecutive sequences from 1, in one transaction; the
   * allocator (`Playthrough.nextEventSeq`) is advanced by the caller inside the same outer transaction (D8). Two-phase: a single-pass
   * renumber collides with UNIQUE(playthroughId, seq) for non-identity orderings, so rows are first parked in N+1..2N (free because the
   * journal is gapless 1..N — the D7 invariant — and the allocator still points at N+1), then assigned their final consecutive seqs.
   * Precondition: [orderedIds] is the playthrough's COMPLETE set of event ids, each exactly once; an empty list is a no-op.
   */
  @Transaction
  suspend fun renumberSeq(playthroughId: Long, orderedIds: List<Long>) {
    val n = orderedIds.size
    // Phase 1: park all rows in N+1..2N. That range is free because the journal is gapless 1..N
    // (D7 invariant) and the allocator still points at N+1, so no two rows share a seq mid-rewrite
    // (UNIQUE(playthroughId, seq) forbids a single-pass renumber for non-identity orderings).
    orderedIds.forEachIndexed { index, id -> setSeq(playthroughId, id, n + index + 1) }
    // Phase 2: assign the final consecutive seqs in the new order.
    orderedIds.forEachIndexed { index, id -> setSeq(playthroughId, id, index + 1) }
  }

  @Query("UPDATE event SET seq = :seq WHERE playthroughId = :playthroughId AND id = :id")
  suspend fun setSeq(
    playthroughId: Long,
    id: Long,
    seq: Int,
  ): Int
}
