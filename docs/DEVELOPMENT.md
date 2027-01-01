# Development and test entry points

Run commands from the repository root. The supported build host is Linux x86_64. Keep generated toolchains, model weights, public test fixtures, APKs and signing keys under ignored local paths. The build scripts use `.deps/` and `build/` for these inputs and outputs.

## Toolchain

`scripts/setup-android.sh` installs verified JDK 17, Android SDK 34, Build Tools 34.0.0 and NDK r29 under `.deps/android-tools/`. It installs Rust 1.101.0 with `aarch64-linux-android` and `x86_64-linux-android` targets. The build also uses a host C/C++ toolchain, Bash, Python 3, Git, curl, unzip, zip, tar, CMake and Ninja. `scripts/build-language.sh` builds the pinned llama.cpp CPU runtime. Audio and view tests use ffmpeg and Maven where noted.

The setup script needs network access to retrieve pinned toolchain archives. The app build verifies its native source and uses Rust offline after setup. The AI build retrieves a checksum-pinned llama.cpp source archive. It does not retrieve any GGUF weights. Speech packs and language weights are never checked into the repository.

## Build

```bash
scripts/setup-android.sh
scripts/build.sh
```

The script builds ARM64 and x86_64 native libraries, checks 16 KiB ELF segment alignment, compiles Java for the app’s minimum API 29, packages resources and signs a development APK at `build/TinyASR-Keyboard-v0.10.18-parallel-cloud.apk`. The packaged app reports version 0.10.18-parallel-cloud, code 30, and targets API 34. If the local development keystore is absent, the script creates a standard local debug key. Keep it outside Git. This workflow is for development and testing, not Play release signing. Verify signer continuity before installing over an existing app.

## Tests

| Command | Coverage | Requirements |
| --- | --- | --- |
| `bash scripts/test.sh` | Host keyboard logic, preference and speech mode checks, setup state, catalog/manifest and Persian lookup safeguards. | Java 17 and Python 3. |
| `scripts/test-views.sh` | Android IME and settings UI under Robolectric, including synthetic editor actions. | Built classes and native host fixtures, SDK and cached Maven dependencies. See `tests/views/README.md`. |
| `scripts/test-language-views.sh` | On-device AI settings, model switches, writing actions, dictionary chips and stale-editor guards through Robolectric. | JDK 17, SDK 34, Robolectric dependencies, built host JNI library, and manually provided model files in ignored `.deps/`. |
| `scripts/test-routing.sh` | Speech routing and deterministic replay tests. | Built host engine and pinned test libraries. Public PCM fixtures for replay. |
| `scripts/test-stream.sh MODEL.tzf VAD.onnx AUDIO.pcm [language [expectedWord]]` | Production JNI decode and transcript behavior on public PCM. | Prepared model, VAD and public audio fixtures. |
| `scripts/test-native-host.sh` | Native speech bridge and host tests. | Host compiler, pinned engine source and required test inputs. |
| `scripts/benchmark-language.sh` | Host CPU writing and next-word smoke comparison for the two Gemma files. | Model files placed manually in ignored `.deps/`. Does not fetch weights. |
| `scripts/benchmark-persian.sh` | GGUF token round-trip, frozen development prompt variants and held-out Persian/English/mixed prompts. | Same manually supplied weights and host JNI build. |
| `python3 scripts/persian-index.py` | Regenerates the compact attributed Persian pair table from two digest-checked WM Keyboard source files. | The source archives placed under ignored `.deps/fa/`. |

Synthetic fixtures are not device benchmarks. Model output can vary by host CPU and runtime. See the reports in `docs/` for the tested cases and limits.

## Code map

- `KeyboardService.java` owns the input method UI, editor actions, dictation and optional suggestion/writing controls.
- `SettingsActivity.java` and `SettingsUi.java` provide setup, speech packs, AI model controls and preferences.
- `ModelStore.java` validates speech catalog files. `LanguageFiles.java` verifies optional GGUF downloads.
- `NativeSpeech.java`, `LiveDictation.java` and `native/bridge.cpp` implement speech decoding and streaming.
- `NativeLanguage.java`, `LanguageRunner.java` and `native/language.cpp` implement CPU-only language inference on the shared worker.
- `TypingLayouts.java`, `LanguageRouter.java`, `SpeechRoute.java` and `DictationState.java` hold layout and speech-routing logic.
- `app/src/main/assets/catalog.json` pins speech files, sizes and hashes. `app/src/main/assets/fa-pairs.gzip` contains the bundled Persian word-pair table. `licenses/` and asset notices track third-party terms.

## Privacy boundaries

Do not add telemetry, remote inference, hidden downloads, SMS access, clipboard access in model code or persistence of typed prompts. Keep private and no-personalized-learning fields excluded. Editor writes need a current connection, selection and text check, and explicit user action. Tests and screenshots must use synthetic text or public fixtures.

For language changes, state which layout or recognition codes are covered and show results on separate held-out prompts. Language data, model weights, corpora and code can have different licenses. Preserve source, version, checksums, attribution and any redistribution terms before adding an asset. Do not add model weights to Git or the APK.

## Continuous dictation

Ordinary Live typing keeps the composing span inside one native session. The router retains a bounded audio window for language detection, sends disjoint audio ranges and reopens the recognizer with the same loaded weights when the pack stays the same. The editor commits the completed chunk. TinyASR checks the accepted text and attaches the next composing span at the new cursor position. A fixed-size PCM FIFO tracks capture, decoder reads, and accepted editor commits separately. It releases the head after the editor accepts the corresponding chunk and keeps a short overlap for language detection. Termux uses the same PCM FIFO. Its watermark advances when the IME stages a finalized chunk in the bounded review buffer. The IME makes no terminal writes or composing calls until the user confirms the complete line. The detector also uses a circular history. The recognizer gets disjoint ranges so overlap is available for selecting a language without decoding any sample twice. A full ring stops dictation visibly before it can overwrite audio the decoder or editor may still need.

Manual keys wait for the current session to commit. The queue is bounded and scoped to the editor that originally received the keys. A 4.5-second stop deadline can finalize the latest available preview. Cursor changes and a rejected or truncated commit invalidate queued actions. Repeated Enter during finalization coalesces into one editor action. The capture loop uses nonblocking reads and can reopen a stalled or dead recorder twice during a take. Android microphone silencing stops capture with an explanation.

Android documents when a composing span is replaced by commitText and when an invalid AudioRecord needs recreating. The IME checks the returned editor content instead of assuming a universal text-field limit. See [InputConnection](https://developer.android.com/reference/android/view/inputmethod/InputConnection) and [AudioRecord](https://developer.android.com/reference/android/media/AudioRecord).

Host tests use public PCM and synthetic draft events. Physical-device timing and OEM recorder behavior need hardware checks.

## Local model and keyboard checks

Use **Settings → Try your keyboard** with an ordinary sample. Type a prefix or pause after a few words to check suggestions. Enable Writing tools, then try a short correction in Tools → Writing. For Voice Compose, switch to the voice panel and speak a short writing command. Confirm that any proposal only reaches the field when you tap Insert or Replace. Clear the field before trying a different model. The page uses the active Android IME and keeps test input out of TinyASR's learned pairs.

On-device AI shows the last model outcome during the current process. A verified file is distinct from a loaded backend or a useful response. The current RAM guard is unchanged. The model output remains optional, and local word-list candidates continue independently from requests to the model.

In the v0.10.8 benchmark, the Gemma 270M and legacy Qwen GGUF files loaded with the pinned CPU bridge on Linux x86_64. The synthetic cold next-word request took about 0.44 seconds on Gemma and 0.86 seconds on Qwen. Median warm request times were about 67 and 103 ms respectively, with peak process RSS about 375 and 627 MiB. Both handled the sample English correction and Persian-to-English translation. Both failed the sample Persian grammar correction, and Persian and mixed next-word accuracy remained limited. These measurements do not predict phone latency, RAM use, or multilingual quality.
