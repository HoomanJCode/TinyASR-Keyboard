# TinyASR Keyboard

An independent Android keyboard for private on-device dictation using Telegram TinyASR. No hosted speech-recognition APIs. See [design](docs/DESIGN.md) for scope and planned features; this is a development build, not a claim of Gboard feature parity.

## Initial build
- English / Persian typing; separate editable voice language and pack selection (38 official packs; script variants are retained).
- Number/symbol/emoji panels, caps, spacing/half-space, delete, editor action, theme, key height, feedback, Android IME picker.
- Microphone capture requires an explicit tap, stops on keyboard hiding/editor changes, and decodes the chosen language with TinyASR API v10. Recordings exist only in bounded memory; no online inference or API keys. Password fields disable voice.
- Model downloads use pinned upstream HTTPS files with compressed/decompressed SHA-256 and length checks. Downloaded models are private, outside Android backup. No third-party keyboard code copied.

This is experimental. No automatic language switching, swipe typing, suggestions/autocorrect or Gboard completeness is claimed. Phone behavior and transcription quality require actual device testing. No app-wide telemetry or update installer.
- Text editing panel uses Android's standard actions for cursor movement, selection, cut/copy/paste, undo/redo (availability depends on the active editor). The keyboard does not monitor the clipboard in the background. Copy/cut are blocked in protected fields.

## Build and verification
On a Linux x86_64 host, `scripts/setup-android.sh` provisions the pinned Android SDK/NDK and Rust compiler under `.deps` using official package checksums; `scripts/build.sh` verifies the 25 pinned TinyASR source files and builds the ARM64 native library and Android APK (no Android Studio required). For development only, signing uses a separately stored test key under `.deps`; a new key requires reinstalling the test app to update. Do not commit credentials, private signing keys, downloaded weights, or build outputs.

Run `scripts/test.sh` for host keyboard-logic and catalog/manifest tests. `scripts/test-native-host.sh <model.tzf> <silero_vad.onnx> <16k-mono-s16le.pcm>` exercises the exact JNI bridge on Linux; its included test expects the public-domain JFK speech sample provided in whisper.cpp's `samples/jfk.wav`. The sample is not bundled. Actual phone/emulator behavior remains to be verified.
