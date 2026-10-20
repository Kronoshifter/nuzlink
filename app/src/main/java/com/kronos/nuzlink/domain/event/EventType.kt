package com.kronos.nuzlink.domain.event

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Journal event type (design D8). A sealed hierarchy over plain string keys: the `Event.type` column stays plain TEXT and is
 * domain-validated on the write path only (D1, RC-4), so M5 import must stay forward-readable — an unknown key in data we did not write
 * decodes into [Unregistered] without lookup failure, keeping its key while staying outside the seed set. The four seed subtypes are `data
 * object`s: identity equality, no constructor. The textual form is pinned by [EventTypeSerializer]: always the bare key string (e.g.
 * `"capture.created"`), never a polymorphic wrapper (design D8 payload discipline).
 */
@Serializable(EventTypeSerializer::class)
sealed class EventType {

  abstract val key: String

  data object CaptureCreated : EventType() {
    override val key: String = "capture.created"
  }

  data object StatusChanged : EventType() {
    override val key: String = "status.changed"
  }

  data object CorrectionMetadata : EventType() {
    override val key: String = "correction.metadata"
  }

  data object CorrectionStatus : EventType() {
    override val key: String = "correction.status"
  }

  /** Fallback for keys in data we did not write (M5 import): the key is preserved, equality by key; never a lookup failure. */
  data class Unregistered(override val key: String) : EventType()

  companion object {
    /** The seed vocabulary: the only keys a write path may append in M0 (design D8). */
    val SEED: Set<EventType> = setOf(CaptureCreated, StatusChanged, CorrectionMetadata, CorrectionStatus)
  }
}

/**
 * Pins the textual form of [EventType]: encode → the bare key string; decode → the seed subtype for a known key, [EventType.Unregistered]
 * with the key preserved otherwise. Never fails on unknown input (design D8, RC-4). Encode/decode with the static type [EventType].
 */
object EventTypeSerializer : KSerializer<EventType> {

  override val descriptor = PrimitiveSerialDescriptor("EventType", PrimitiveKind.STRING)

  override fun serialize(encoder: Encoder, value: EventType) {
    encoder.encodeString(value.key)
  }

  override fun deserialize(decoder: Decoder): EventType =
    when (val key = decoder.decodeString()) {
      EventType.CaptureCreated.key -> EventType.CaptureCreated
      EventType.StatusChanged.key -> EventType.StatusChanged
      EventType.CorrectionMetadata.key -> EventType.CorrectionMetadata
      EventType.CorrectionStatus.key -> EventType.CorrectionStatus
      else -> EventType.Unregistered(key)
    }
}
