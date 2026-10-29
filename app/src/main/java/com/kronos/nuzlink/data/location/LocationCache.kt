package com.kronos.nuzlink.data.location

import com.kronos.nuzlink.data.Cache
import com.kronos.nuzlink.data.readFileIfItExists
import com.kronos.nuzlink.data.saveToFile
import com.kronos.nuzlink.domain.location.LocationRef
import java.nio.file.Path
import kotlinx.serialization.json.Json

private const val FILE_PREFIX = "location"
private const val JSON_FILE_EXTENSION = "json"

class LocationCache(
  private val baseDir: Path,
  private val json: Json,
) : Cache<LocationRef, LocationCache.Key> {
  override fun load(key: Key): LocationRef? = key.file().readFileIfItExists { text -> text.decode() }?.takeIf { it.id == key.locationId }

  override fun save(key: Key, item: LocationRef) =
    key
      .file()
      .saveToFile(
        textToWrite = item.encode(),
        baseDir = baseDir,
        prefix = FILE_PREFIX,
      )

  data class Key(val locationId: Int) : Cache.Key<LocationRef>

  override fun Key.file(): Path = baseDir.resolve("$FILE_PREFIX-$locationId.$JSON_FILE_EXTENSION")

  private fun LocationRef.encode() = json.encodeToString(this)

  private fun String.decode() = json.decodeFromString<LocationRef>(this)
}
