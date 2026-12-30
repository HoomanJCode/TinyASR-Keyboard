# Validation history

See [v0.8.0 results, captures and reproduction steps](VALIDATION-v08.md) for the current keyboard. Prior reports cover [v0.7](VALIDATION-v07.md), [v0.6](VALIDATION-v06.md), [v0.5](VALIDATION-v05.md), [v0.4](VALIDATION-v04.md), [v0.3](VALIDATION-v03.md) and [v0.2](VALIDATION-v02.md).

## Initial validation

- Source: TinyASR `c2e03f26442ab2e4b9e14c3919a85eede2f86d84`, C ABI 10. 25 source entries individually SHA-256 verified. Apache-2.0 engine notice retained. 38 model packs, 94 distinct language/script/dialect codes enumerated directly from their TZF headers (not 94 distinct human languages). Catalog pins both compressed and decompressed SHA-256 and exact sizes. No model weights included in APK.
- Host test: 22 keyboard-logic checks, 7 catalog/manifest tests pass. The actual pinned HTTPS `en-fa.tzf.gz` download matched exact size/SHA-256; decompressed en-fa and Silero files matched their catalog digests.
- Native host JNI test: public-domain JFK sample `https://raw.githubusercontent.com/ggml-org/whisper.cpp/master/samples/jfk.wav` converted to 16 kHz mono PCM16. 11 seconds recognized as “And so my fellow Americans, ask not what your country can do for you, ask what you can do for your country.” 0.368 s in this one cloud-host test (including model load); this is not phone performance. Unsupported language, empty audio, missing model rejected. Only the English sample was recognized; Persian accuracy has not been measured.
- Android build: JDK17, Android SDK 34, Build Tools 34.0.0, NDK r29, Rust 1.101.0; ARM64, minSDK29, targetSDK34, native JNI library aligned at 16 KiB. APK signed by an independent development key. No connected Android device or hardware-accelerated emulator, so no successful on-device install, microphone session, UI or Play Protect verification is claimed. This is a genuine new app, not an altered signature or identifier for another app. If Android blocks the app, stop and investigate; do not disable protections.

Native upstream engine/model sources: https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84 ; official model card https://huggingface.co/TelegramMessenger/TinyASR ; Silero VAD https://github.com/snakers4/silero-vad (separate upstream MIT-licensed VAD dependency downloaded only on user request).
