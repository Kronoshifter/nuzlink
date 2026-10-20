package com.kronos.nuzlink.domain.event

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

private const val VERSION_KEY = "version"

private const val CURRENT_VERSION = 1

/**
 * Payload versioning discipline (design D8): every journal `payloadJson` is a kotlinx-serialized document carrying a `"v": 1` field plus
 * the entity refs it acts on. Build payloads with [versionedPayload] so the version marker is never hand-rolled; read it back with
 * [getVersion] to decide how an implementation degrades on an unreadable payload (degradation itself is the m0.8 concern, not this
 * helper's).
 */
fun versionedPayload(fields: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
  put(VERSION_KEY, CURRENT_VERSION)
  fields()
}

/**
 * Reads the payload version back for degradation decisions; null when the document is not a JSON object, carries no `"v"` field, or its
 * value is not an integer — never throws (design D8 degradation posture).
 */
val JsonElement.version: Int?
  get() = ((this as? JsonObject)?.get(VERSION_KEY) as? JsonPrimitive)?.intOrNull
