package com.kronos.nuzlink.data.species

import com.kronos.nuzlink.data.Cache
import com.kronos.nuzlink.data.readFileIfItExists
import com.kronos.nuzlink.data.saveToFile
import com.kronos.nuzlink.domain.species.PokemonRef
import java.nio.file.Path
import kotlinx.serialization.json.Json

private const val FILE_PREFIX = "pokemon"
private const val JSON_FILE_EXTENSION = "json"

class PokemonCache(
  private val baseDir: Path,
  private val json: Json,
) : Cache<PokemonRef, PokemonCache.Key> {
  override fun load(key: Key): PokemonRef? {
    if (key.pokemonId <= 0) return null
    return key.file().readFileIfItExists { text -> text.decode() }?.takeIf { it.pokemonId == key.pokemonId }
  }

  override fun save(key: Key, item: PokemonRef) =
    key
      .file()
      .saveToFile(
        textToWrite = item.encode(),
        baseDir = baseDir,
        prefix = FILE_PREFIX,
      )

  data class Key(val pokemonId: Int) : Cache.Key<PokemonRef>

  override fun Key.file(): Path = baseDir.resolve("$FILE_PREFIX-$pokemonId.$JSON_FILE_EXTENSION")

  private fun PokemonRef.encode() = json.encodeToString(this)

  private fun String.decode() = json.decodeFromString<PokemonRef>(this)
}
