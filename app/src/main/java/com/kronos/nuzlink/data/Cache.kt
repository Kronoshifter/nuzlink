package com.kronos.nuzlink.data

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val TMP_FILE_EXTENSION = "tmp"

interface Cache<T, K : Cache.Key<T>> {
  operator fun get(key: K): T? = load(key)

  operator fun set(key: K, item: T) = save(key, item)

  fun load(key: K): T?

  fun save(key: K, item: T)

  fun K.file(): Path

  interface Key<T>
}

fun <T> Path.readFileIfItExists(transform: (String) -> T): T? = takeIf {
  it.exists()
}
  ?.let {
    runCatching {
      transform(it.readText())
    }
      .getOrNull()
  }

fun Path.saveToFile(textToWrite: String, baseDir: Path, prefix: String) {
  Files.createDirectories(baseDir)
  val tmp = Files.createTempFile(baseDir, prefix, ".$TMP_FILE_EXTENSION")

  try {
    tmp.writeText(textToWrite)
    Files.move(tmp, this, StandardCopyOption.REPLACE_EXISTING)
  } finally {
    Files.deleteIfExists(tmp)
  }
}
