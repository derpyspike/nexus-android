# Jentastic reference

[← Back to the README](../README.md)

## Database

Room schema is **v80**. On top of the upstream v65 schema this fork adds:

| Table | Added |
| :--- | :--- |
| `nodes` | `hop_start`, `relay_node`, `frequency_error`, `coding_rate`, `ok_to_mqtt`, `packet_count`, `packet_window_start`, `packet_window_count`, `is_jencore` |
| `log` | `channel`, `encrypted`, `frequency_error`, `coding_rate`, `rssi`, `snr`, `jencore_flags`, `jencore_relay_node`, `jencore_path`, `relay_node`, `hops_away` |
| `jencore_raw_packet` | Raw JRAW frames with parsed MeshCore fields and RF metrics. The newest 1000 are kept. |
| `jencore_contact` | One row per MeshCore public key, refreshed by each ADVERT. The 500 most recently heard are kept. |

Every step from v65 has a migration. Two are hand-written so existing data carries over: v76 copies the contacts
out of stored ADVERTs, and v77 fills `relay_node` and `hops_away` for packets already in the log.

## Known limitations

- Frequency error and coding rate only appear when the connected firmware sends tags 63/64, and the SF/TIER
  label only with tag 68 (Nexus 2.8.301 and later). Stock Meshtastic firmware sends none of them.
- `relay_node` is one byte, so a relay can match several nodes. The app always keeps the hex value visible and
  lists candidates instead of asserting one.
- ACK relay entries describe the return path; the wire format has no full forward relay list.
- Zero-hop broadcast replies depend on peer firmware; only direct neighbours answer. Replies that do not echo the
  request id are grouped with the most recent broadcast received in the previous 60 seconds.
- A request sent on a chosen channel is only answered if the other node has that channel with the same key.
- MeshCore contacts come from adverts whose signature the app does not check.
- Screenshot reference images may lag behind UI changes.
