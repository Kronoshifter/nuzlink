package com.kronos.nuzlink.domain.event

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** Pins the domain/event contract (design D8): seed EventType vocabulary, bare-string serialization, and payload v=1 discipline. */
class DomainEventSpec :
  StringSpec({
    "the seed vocabulary is exactly capture.created, status.changed, correction.metadata, correction.status" {
      EventType.SEED.map { it.key } shouldContainExactlyInAnyOrder
        listOf(
          "capture.created",
          "status.changed",
          "correction.metadata",
          "correction.status",
        )
    }

    "each seed constant carries its exact key string" {
      EventType.CaptureCreated.key shouldBe "capture.created"
      EventType.StatusChanged.key shouldBe "status.changed"
      EventType.CorrectionMetadata.key shouldBe "correction.metadata"
      EventType.CorrectionStatus.key shouldBe "correction.status"
    }

    "each seed encodes to its exact bare key string and decodes back to the same subtype" {
      for (seed in EventType.SEED) {
        val encoded = Json.encodeToString<EventType>(seed)

        encoded shouldBe "\"${seed.key}\""
        Json.decodeFromString<EventType>(encoded) shouldBe seed
      }
    }

    "an unknown key decodes to the fallback subtype with the key preserved and stays outside the seed set (M5 forward-readable)" {
      val imported = Json.decodeFromString<EventType>("\"mystery.type\"")

      imported shouldBe EventType.Unregistered("mystery.type")
      imported.key shouldBe "mystery.type"
      (EventType.SEED.contains(imported)) shouldBe false
    }

    "a versioned payload round-trips through the Event.payloadJson string with v=1 and entity refs intact" {
      val payload = versionedPayload {
        put("captureId", 42L)
        put("playerId", 7L)
      }

      val payloadJson = Json.encodeToString(JsonObject.serializer(), payload)
      val readBack = Json.parseToJsonElement(payloadJson) as JsonObject

      payloadJson shouldBe """{"v":1,"captureId":42,"playerId":7}"""
      readBack.version shouldBe 1
      (readBack["captureId"] as? JsonPrimitive)?.long shouldBe 42L
      (readBack["playerId"] as? JsonPrimitive)?.long shouldBe 7L
    }

    "version reads the marker back and degrades to null on a document without one or with a non-integer one" {
      val withMarker = versionedPayload { put("captureId", 1L) }
      val withoutMarker = Json.parseToJsonElement("""{"captureId": 1}""")
      val stringMarker = Json.parseToJsonElement("""{"v": "one"}""")

      withMarker.version shouldBe 1
      withoutMarker.version shouldBe null
      stringMarker.version shouldBe null
    }
  })
