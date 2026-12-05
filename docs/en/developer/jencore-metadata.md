---
title: JenCore Metadata
parent: Developer Guide
nav_order: 14
last_updated: 2026-12-01
description: The Nexus-only MeshPacket fields that describe a JenCore relay, path tail and region, and how the app should read them.
aliases:
  - jencore
  - meshcore
  - jc-flags
  - relay-path
---

# JenCore Metadata

Nexus firmware bridges JenCore (MeshCore) traffic into ordinary `MeshPacket`s, so the existing chat,
routing and acknowledgement code carries it without a new message type. That leaves one gap: the
phone cannot tell a bridged packet from a native Meshtastic one, and it cannot name the repeater that
forwarded it.

The firmware fills that gap with three additive `MeshPacket` fields. They are client-only: they travel
from the node to the phone inside `FromRadio`, and they are never part of the 16-byte LoRa header or
the JenCore frame. They are zero by default, so proto3 omits them on every ordinary Meshtastic packet.

## Why the raw bytes

The official `org.meshtastic:protobufs` artifact does not declare these tags. Decoding a `FromRadio`
with Wire keeps the tags in the unknown-field set but exposes none of them through the generated
model. The app therefore reads the raw `FromRadio` bytes a second time, exactly as
`FromRadioDiagnostics` already does for `rx_frequency_error` (63) and `rx_coding_rate` (64).

`FromRadio` field 2 is the nested `MeshPacket`. Inside it:

| Tag | Field | Wire type | Meaning |
| --- | --- | --- | --- |
| 65 | `jc_flags` | varint | packed flags below |
| 66 | `jc_relay_node` | varint | low 16 bits of the last repeater's node number, 0 when unresolved |
| 67 | `jc_path` | length-delimited | tail of the JenCore path, whole public-key prefixes, at most 20 bytes (24 before Nexus 2.8.301) |
| 68 | `rx_sf_tier` | varint | how the packet was received over LoRa, see below (Nexus 2.8.301) |

An absent `jc_flags` means the packet is not a JenCore frame. A non-zero value sets bit 0, so the
field is always present on the packets that carry it.

## `jc_flags`

| Bits | Mask | Meaning |
| --- | --- | --- |
| 0 | `0x0001` | `is_jencore`: this packet was synthesized from a JenCore frame |
| 1 | `0x0002` | `region_scoped`: the frame carried a non-zero region transport code |
| 2 | `0x0004` | `path_truncated`: the path in `jc_path` is a tail, not the whole path |
| 3-4 | `0x0018` | route type: 0 transport-flood, 1 flood, 2 direct, 3 transport-direct |
| 5-8 | `0x01E0` | payload type: GRP_TXT (0x05), TXT_MSG (0x02), ACK (0x03), PATH (0x08), ADVERT (0x04), and the rest of the JenCore payload table |
| 9-10 | `0x0600` | path hash size minus one: 0 = 1 byte, 1 = 2 bytes, 2 = 3 bytes |
| 11-13 | `0x3800` | index into the node's configured region list, 0-3; 7 = none, unscoped or unmatched |
| 14-15 | `0xC000` | reserved, zero |

The route and payload bytes are the MeshCore header byte split apart, so an app that already displays
the MeshCore frame can reproduce it. Direct traffic is never region-scoped, matching MeshCore.

## `jc_path`

JenCore appends one public-key prefix per repeater, oldest first. The immediate relay is therefore the
**last hash**, and the path is most useful read from the end. The field is capped at 20 bytes; when the
real path is longer, the firmware keeps the newest whole hashes and sets `path_truncated`. A path hash
is never split.

```text
hash_size = ((flags >> 9) & 0x3) + 1
relay     = jc_path[ size - hash_size .. size )   // last hash, the immediate relay
hops      = size / hash_size                      // hops still present in the tail
```

The packet's `hop_start`/`hop_limit` already encode the full hop count, so use those for the distance
and `jc_path` only for the relays. `jc_relay_node` is the resolved node number when the firmware has
seen that public key as a contact or an ADVERT; otherwise it is zero and the hash is all the app has.

## Where it appears

- **Inbound channel and direct text.** The synthetic `TEXT_MESSAGE_APP` packet carries the flags, the
  relay and the path of the frame that arrived. `rx_snr`, `rx_rssi`, `rx_frequency_error` and
  `rx_coding_rate` describe the same reception.
- **Delivery confirmations.** A direct-message ACK or a channel-text echo becomes a `ROUTING_APP`
  packet with `request_id` pointing at the sent message. It now carries the confirming frame's RSSI,
  SNR, frequency error, coding rate, hop count, relay and path, instead of an empty confirmation.

Each distinct repeater that rebroadcasts one of our packets produces its own confirmation. The app
therefore receives several `AckInfo` entries for one `request_id`; append them as usual, because
`Message.acks` and `relays` are already built for that. Duplicate receptions of the same copy are
suppressed in firmware by relay byte, so the count tracks repeaters, not radio duplicates.

## Reading it from Kotlin

Extend the raw parser rather than the generated model. The existing helper is
`core/data/src/commonMain/kotlin/org/meshtastic/core/data/util/FromRadioDiagnostics.kt`; add three
collectors to its nested `MeshPacket` pass:

```kotlin
var flags: Int? = null
var relayNode: Int? = null
var jcPath: ByteString? = null

when (wireType(key)) {
    WIRE_VARINT -> {
        val (value, after) = readVarint(bytes, offset, end) ?: return null
        offset = after
        when (tag(key)) {
            65 -> flags = value.toInt()
            66 -> relayNode = value.toInt()
        }
    }
    WIRE_LENGTH_DELIMITED -> {
        val (length, afterLength) = readVarint(bytes, offset, end) ?: return null
        offset = afterLength
        val fieldEnd = offset + length.toInt()
        if (fieldEnd < offset || fieldEnd > end) return null
        if (tag(key) == 67) jcPath = bytes.copyOfRange(offset, fieldEnd).toByteString()
        offset = fieldEnd
    }
    // fixed32/fixed64 as today
}
```

A decoded `jc_flags` with bit 0 clear is not JenCore, even if the packet came from a node whose number
has the `0x4D` prefix. Prefer the flag over any heuristic.

## Size budget

The phone link's hard ceiling is 512 bytes per `FromRadio`, set by the ESP32 BLE attribute limit and
adopted by every client. With every `MeshPacket` field at its maximum, the packet is 503 bytes, so the
envelope is exactly 512. The path is 20 bytes rather than 32 because the existing fields alone already
reach 463 bytes: a 32-byte path with a resolved relay does not fit. Nexus 2.8.301 cut the path from 24 to
20 bytes to make room for `rx_sf_tier` (a 2-byte tag and a 2-byte varint). The app accepts up to 24 bytes so
older radios keep working.

> ℹ️ **Note:** A full 64-byte JenCore path cannot be carried inline. The 20-byte tail is enough to name
> the immediate relay and several preceding hops; a future sidecar message could carry the rest.

## `rx_sf_tier`

Every packet the node received over LoRa carries one byte describing how it arrived, JenCore or not:

| Bits | Meaning |
| --- | --- |
| 0-3 | spreading factor, 5-12 |
| 4-7 | TIER detector: 0 = main, 1-3 = side detector |

With TIER off, or on a radio without TIER, the tier is 0 and the spreading factor is the LoRa config's.
Zero means the packet did not arrive over LoRa, so proto3 leaves the field out. Under `TIER MADRID`, a
MeshCore frame on side 3 arrives as `0x38` (SF8, tier 3).

The app stores the raw byte with each node, message, log row, raw JenCore frame and wardrive packet, shows
it as `SF8` (main detector) or `SF8 · tier 3`, and shows a value outside these ranges as its raw byte in the
error colour rather than dropping it.

## Compatibility

- Upstream apps skip tags they do not know, so these fields do not change how a normal client renders
  the packet. Do not invent a new port number for them: unknown enum values are rejected by Wire and
  the whole `FromRadio` is dropped.
- `MeshPacket` is also the MQTT payload. These fields are intentionally visible on MQTT when a node
  uplinks a packet; no stripping is applied.
- The region index only names a slot. The node holds up to four region names and does not sync them to
  the phone yet, so the app can say "region 2" but not its name. The raw region transport code was
  deliberately left out to keep the size budget.

## See also

- [Transport](transport) for how `FromRadio` frames reach the app.
- [Architecture](architecture) for the packet and service layers.
- [Persistence](persistence) for how `MeshLog` stores the raw `FromRadio` bytes.
