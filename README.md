# TinyASR Keyboard

TinyASR is an offline, voice-first Android keyboard for Android 10 and later. The voice pad opens by default. Choose **Preferences → Open on Keyboard** for letters. Recording starts only after you tap the microphone. Switch to letters while dictation runs, or turn off **Live typing** to review before inserting.

Speech packs are downloaded only after you select languages and confirm the download. The current catalog has 38 packs covering 94 language, script and dialect codes. **Auto** detects among the selected languages and needs the shared language detector. Accuracy varies by language, accent, noise and device. Short code switches and very quiet speech can be missed. Check the text before using it.

Optional word suggestions use bundled dictionaries on the typing page. A separately downloaded local model can add contextual candidates and enable writing tools. The model can use substantial memory and may produce incorrect text. English-to-Persian output is disabled after poor test results. See [local AI results](docs/LOCAL-WRITING.md) and [Persian evaluation](docs/PERSIAN.md). No feature guarantees support or quality for untested languages.

## Install and set up

The current build script writes `build/TinyASR-Keyboard-v0.9.2.apk`; the packaged app reports version 0.10.2 (version code 14). Install that APK on a compatible ARM64 or x86_64 device after checking that its development signing certificate matches any installed copy. Development keys are local build inputs and do not belong in Git. A new builder may create a different debug signer, which Android will not install over an existing copy.

1. Open **TinyASR Keyboard** and follow **Keyboard setup** to enable it in Android and select it as the active keyboard.
2. Grant microphone permission when asked.
3. Open **Speech languages**, choose one or more languages, save, then review and confirm the required model downloads.
4. Open a text field. Tap the microphone to start. Tap Stop to finish without sending the app’s form. Enter may invoke the editor’s action after a successful final insert.

With multiple speech languages selected, Auto votes on short audio windows and changes its active recognizer when evidence supports a switch. Changing the typing layout does not silently download speech files. See the detailed [user guide](docs/USER-GUIDE.md) for keyboard controls, Termux, privacy and troubleshooting.

## Optional on-device writing

Under **Settings → On-device AI**, select one model and confirm its terms before downloading. Selection alone does not download. The UI shows exact artifact bytes, download progress, and integrity status. Files are checked automatically. Use Repair to re-download a file or Remove to free storage. Only one AI model is retained.

| Model | Quantized artifact | Download size | Terms |
| --- | --- | ---: | --- |
| Qwen3 0.6B | Q4_K_M GGUF | 396,705,472 bytes | [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| Gemma 3 270M IT | Q8_0 GGUF | 291,545,600 bytes | [Gemma terms](https://gemma.ai/resources/terms/) and [use restrictions](https://gemma.ai/resources/prohibited_use_policy/) |

**Word suggestions**, **Word autocorrection**, and **Adjacent key correction** are separate switches and start off. The strip shows up to three words while typing or after Space. Tap a word to apply it. Backspace immediately after an automatic correction restores what you typed. The optional Persian dictionary aid supplies labeled word pairs after Space. See the [typing guide](docs/USER-GUIDE.md#typing-assistance) and [token budgets and evaluation](docs/TYPING-CANDIDATES.md).

Model output can be wrong, incomplete or empty. The models performed poorly on casual Persian next-word prompts and Persian correction. English-to-Persian translation is unavailable. Suggested edits require review and a tap to apply. Password, PIN, numeric, private-learning and Termux fields are excluded. Text stays on device for inference. Voice recording takes priority and cancels language-model work. See the documented [benchmarks, memory use and limitations](docs/LOCAL-WRITING.md).

## Privacy and permissions

The manifest requests microphone and internet access. Internet is used for downloads that you explicitly request, including speech packs, shared speech components and optional AI weights. Speech recognition and AI inference run locally. The keyboard does not use a remote inference service, analytics or an account. Android backup is disabled.

Audio and working drafts are held in memory. With Live typing on, the focused app receives interim revisions and may store them. The host app decides how it handles inserted text. The keyboard never reads SMS. Optional [clipboard history](docs/USER-GUIDE.md) keeps up to four short copies in memory for three minutes. Clipboard and AI have separate controls. Private fields restrict dictation and clipboard actions. Read the [architecture and privacy notes](docs/DESIGN.md) for boundaries and lifecycle behavior.

## Build and test

Linux x86_64 is the documented build host. The scripts install or use JDK 17, Android SDK 34, Build Tools 34.0.0, Android NDK r29, Rust 1.101.0 for `aarch64-linux-android` and `x86_64-linux-android`, plus host C/C++, CMake and Ninja. The Android and Rust tools are installed beneath ignored `.deps/` by `scripts/setup-android.sh`. The build pins and verifies downloaded source inputs. It does not bundle speech or writing model weights.

```bash
scripts/setup-android.sh
scripts/build.sh
bash scripts/test.sh
scripts/test-views.sh
```

`setup-android.sh` downloads toolchains. Use it only on a network-enabled build host. `build.sh` creates and uses a local development signing key if none exists. It signs the development APK; it is not a release-signing workflow. Keep keys outside the repository.

Other checks are described beside their fixtures:

- `scripts/test-routing.sh` and `scripts/benchmark-routing.py` cover routing and synthetic/public audio experiments.
- `scripts/test-stream.sh` exercises production JNI with public PCM fixtures.
- `scripts/test-language-views.sh` tests AI settings and IME interactions through Robolectric. It requires the optional model benchmark inputs and populated view-test dependencies.
- `scripts/benchmark-language.sh` and `scripts/benchmark-persian.sh` measure the host CPU runtime. They do not download model weights automatically.

See [all test and development entry points](docs/DEVELOPMENT.md), [view-test fixtures](tests/views/README.md), [validation reports](docs/VALIDATION-v092.md) and [design history](docs/DESIGN.md).

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a change. It covers build setup, tests, privacy, language data, licenses and review expectations. Keep model weights, signing keys, private recordings and generated build outputs out of commits.

## License and language data

TinyASR source is Apache-2.0. See the bundled license files and third-party notices. Speech and writing weights remain subject to their respective model terms. The [typing dictionaries](app/src/main/assets/Typing-NOTICE.txt) are derived from wordfreq under CC BY-SA 4.0. The Persian word-pair table is derived from Leipzig counts distributed by WM Keyboard under CC BY 4.0; see [its attribution notice](app/src/main/assets/Persian-NOTICE.txt).
