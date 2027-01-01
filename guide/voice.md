# Voice notes

[← Back to the README](../README.md)

Android only. While the text box is empty, the microphone button takes the place of **Send**. Hold it to talk and let go
to send; slide the finger well away from it to cancel. A note is one message of up to 4.8 s: at that length it is sent by
itself. It is encoded on the phone with [FocalCodec](https://github.com/lucadellalib/focalcodec) (25 codes per second,
0.33 kbit/s) and nothing else leaves the phone.

The button is not offered on the primary channel (index 0) as a broadcast, which is the shared public one on most
meshes: a full note is a 199-byte packet. Private channels and direct messages have it.

## Packet format

`TEXT_MESSAGE_COMPRESSED_APP` (7), at most 199 bytes:

| Bytes | Content |
| :-- | :-- |
| 0-1 | `J` `V` |
| 2 | Format: `2` = FocalCodec 25 Hz, 13-bit codes |
| 3 | High four bits: part index from 0. Low four bits: part count, 1 to 4. The app sends one part (`0x01`) and plays numbered ones separately |
| 4... | Codes, 13 bits each, most significant bit first, zero padding to the byte |

The app stores a note as a text message with the same bytes in base64, so history, delivery status and resending are the
ordinary ones. The port is a core one on purpose: nodes set to `CORE_PORTNUMS_ONLY` do not
relay `PRIVATE_APP`, and OxiMesh ones do not hand it to the phone either.

## Models

The encoder and decoder (about 110 MB together in the APK, 6-bit weights) are not in the repository. A build without
them has no microphone button and says so on received notes. To include them, put these files in
`androidApp/src/<debug or release>/assets/voice/`:

- `focalcodec_25hz_encoder.onnx`: input `sig` (float, 1 × samples, 16 kHz mono), output `toks` (int64, 1 × codes)
- `focalcodec_25hz_decoder.onnx`: input `toks`, output `sig`

Ready-made: [voice-models-1](https://github.com/javialcala/nexus-android/releases/tag/voice-models-1), with checksums. The
FocalCodec licence and notices are in `androidApp/src/main/assets/voice/` and go into every build.

They are exported from `lucadellalib/focalcodec_25hz` (Apache-2.0) with `scripts/voice/export_focalcodec.py`.
