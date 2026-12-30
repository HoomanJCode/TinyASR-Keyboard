# TinyASR Keyboard

An independent Android keyboard for private on-device dictation using Telegram TinyASR. No hosted speech-recognition APIs. See [design](docs/DESIGN.md) for scope and planned features; this is a development build, not a claim of Gboard feature parity.

## Initial build
- English / Persian typing; separate editable voice language and pack selection (38 official packs; script variants are retained).
- Number/symbol/emoji panels, caps, spacing/half-space, delete, editor action, theme, key height, feedback, Android IME picker.
- Microphone capture requires an explicit tap, stops on keyboard hiding/editor changes, and decodes the chosen language with TinyASR API v10. Recordings exist only in bounded memory; no online inference or API keys. Password fields disable voice.
- Model downloads use pinned upstream HTTPS files with compressed/decompressed SHA-256 and length checks. Downloaded models are private, outside Android backup. No third-party keyboard code copied.

This is experimental. No automatic language switching, swipe typing, suggestions/autocorrect or Gboard completeness is claimed. Phone behavior and transcription quality require actual device testing. No app-wide telemetry or update installer.
