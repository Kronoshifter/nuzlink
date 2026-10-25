package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.domain.species.SpeciesRef
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json

/**
 * File-backed species reference cache (design D4) — one JSON file per species under [baseDir], keyed by canonical National Dex id. The
 * store deliberately holds no in-memory state: the files are the cache, and the lookup order around it (cache → live → degraded) is the
 * m0.12 repository's concern, not this class'.
 *
 * On-disk contract: the record for species N lives at [fileFor] — `baseDir/N.json` — as a UTF-8 kotlinx-serialized [SpeciesRef] document
 * with the four field names exactly as declared on the data class. The production base directory is `noBackupFilesDir/species_cache`; that
 * wiring (task 5.3) passes the path in, so this class stays JVM-testable against a temp dir.
 *
 * [json] is injected, not constructed here: task 5.3's DI wiring owns the ONE shared `Json` instance (`Json { ignoreUnknownKeys = true }`)
 * and passes it in — one process-wide instance for forward-compat reads, no separate `Json` single in the graph; the on-disk contract above
 * is unchanged by that choice.
 *
 * Degradation never crashes (D4): [load] returns null — a plain miss the caller falls through on — for a missing file, an unreadable or
 * unparseable file, or a record whose `speciesId` disagrees with the file key. [save] is the write-back path; it replaces any existing file
 * atomically (temp file in the same directory + move), so a reader can never observe a half-written entry.
 */
class SpeciesCache(
  private val baseDir: Path,
  private val json: Json,
) {

  /**
   * Reads and returns the cached record for [speciesId], or null on a miss of any kind — missing file, IO failure, unparseable bytes, or a
   * `speciesId`/file-key mismatch (each treated as stale cache, never as an error).
   */
  fun load(speciesId: Int): SpeciesRef? {
    if (speciesId <= 0) return null
    // Every failure below degrades to a plain miss the caller falls through on (D4): missing or unreadable file, unparseable document.
    val ref = runCatching { json.decodeFromString<SpeciesRef>(fileFor(speciesId).readText()) }.getOrNull()
    // A record stored under another species' key is stale, not readable.
    return if (ref?.speciesId == speciesId) ref else null
  }

  /** Persists [ref] as the cache entry for `ref.speciesId`, atomically replacing any existing file. */
  fun save(ref: SpeciesRef) {
    require(ref.speciesId > 0) { "speciesId must be a canonical National Dex id, was ${ref.speciesId}" }
    val file = fileFor(ref.speciesId)
    Files.createDirectories(baseDir)
    val tmp = Files.createTempFile(baseDir, "species-", ".tmp")
    try {
      tmp.writeText(json.encodeToString(ref))
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
    } finally {
      Files.deleteIfExists(tmp)
    }
  }

  /** The on-disk location of the record for [speciesId] — part of the documented cache contract. */
  fun fileFor(speciesId: Int): Path = baseDir.resolve("$speciesId.json")
}
