# TinyASR Keyboard

TinyASR is an offline, voice-first Android keyboard for Android 10 and later. Android’s keyboard picker offers two entries. **TinyASR Keyboard** opens letters and **TinyASR Voice Typing** opens the voice panel. They share settings and downloads. Recording starts only after you tap the microphone. Switch to letters while dictation runs, or turn off **Live typing** to review before inserting.

Speech packs are downloaded only after you select languages and confirm the download. The current catalog has 38 packs covering 94 language, script and dialect codes. **Auto** detects among the selected languages and needs the shared language detector. Accuracy varies by language, accent, noise and device. Short code switches and very quiet speech can be missed. Check the text before using it.

Optional word suggestions use bundled dictionaries on the typing page. A separately downloaded local model can add contextual candidates and enable writing tools. The model can use substantial memory and may produce incorrect text. English-to-Persian output is disabled after poor test results. See [local AI results](docs/LOCAL-WRITING.md) and [Persian evaluation](docs/PERSIAN.md). No feature guarantees support or quality for untested languages.

## Install and set up

The current build script writes `build/TinyASR-Keyboard-v0.10.19-parallel-cloud.apk`; the packaged app reports version 0.10.19-parallel-cloud (version code 31). This experimental branch has no physical-device verification. Install on a compatible ARM64 or x86_64 device only after checking that its development signing certificate matches any installed copy. Development keys are local build inputs and do not belong in Git. Android requires uninstalling an existing copy before installing over it with a different debug signer; uninstalling removes that app's local settings, dictionaries and downloaded models.

1. Open **TinyASR Keyboard** and follow **Keyboard setup** to enable one or both entries. Upgrading retains the original Keyboard component, which now starts on letters. Enable Voice Typing separately in Android and select it to start on voice.
2. Grant microphone permission when asked.
3. Open **Speech languages**, choose one or more languages, save, then review and confirm the required model downloads.
4. Open a text field. Tap the microphone to start. Tap Stop to finish without sending the app’s form. Enter may invoke the editor’s action after a successful final insert.

With multiple speech languages selected, Auto votes on short audio windows and changes its active recognizer when evidence supports a switch. Choose among [32 typing layouts](docs/TYPING-LAYOUTS.md) independently. With three or more voices, switching layouts can focus Auto on a ready pair. Cycle the speech chip back to Auto to restore all available voices. No layout change downloads files. See the detailed [user guide](docs/USER-GUIDE.md) for keyboard controls, Termux, privacy and troubleshooting.

## Optional on-device writing

Under **Settings → On-device AI**, choose **Download** and confirm the terms. Files are checked automatically. Choose **Use model** after verification to change the active model. Installed models can coexist. Use Repair to replace a damaged file or Remove to free storage.

| Model | Quantized artifact | Download size | Terms |
| --- | --- | ---: | --- |
| Gemma 3 270M IT | Q8_0 GGUF | 291,545,600 bytes | [Gemma terms](https://gemma.ai/resources/terms/) and [use restrictions](https://gemma.ai/resources/prohibited_use_policy/) |
| Gemma 3 1B IT | Q4_K_M GGUF | 806,058,240 bytes | [Gemma terms](https://gemma.ai/resources/terms/) and [use restrictions](https://gemma.ai/resources/prohibited_use_policy/) |

**Compose** on the voice panel takes a spoken writing request when Writing tools and a local model are ready. Stop to review the draft. Only Insert applies it.

**Preferences → Learn word pairs** is on by default. Up to 256 pairs of manually typed words and their counts stay in app-private storage. Turn it off to stop learning and using pairs. **Clear learned words** erases the table. Displaying suggestions requires Word suggestions.

**Word suggestions**, **Word autocorrection**, and **Adjacent key correction** are separate switches and start off. The strip shows up to three words while typing or after Space. Tap a word to apply it. Backspace immediately after an automatic correction restores what you typed. Available bundled word pairs work automatically where supported. See the [typing guide](docs/USER-GUIDE.md#typing-assistance) and [token budgets and evaluation](docs/TYPING-CANDIDATES.md).

Model output can be wrong, incomplete or empty. The models performed poorly on casual Persian next-word prompts and Persian correction. English-to-Persian translation is unavailable. Suggested edits require review and a tap to apply. Password, PIN, numeric, private-learning and Termux fields are excluded. Text stays on device for inference. Voice recording takes priority and cancels language-model work. See the documented [benchmarks, memory use and limitations](docs/LOCAL-WRITING.md).

## Privacy and permissions

The app requests microphone and internet access, foreground data transfer permissions and optional notifications for download progress. Internet is used for downloads that you explicitly request, including speech packs, shared speech components and optional AI weights. Speech recognition and AI inference run locally. The keyboard does not use a remote inference service, analytics or an account. Android backup is disabled.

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

The Pinyin index derives from [Unicode 16.0.0 Unihan](https://www.unicode.org/Public/16.0.0/ucd/Unihan.zip) under [Unicode License v3](app/src/main/assets/Unicode-LICENSE.txt). TinyASR source is Apache-2.0. See the bundled license files and third-party notices. Speech and writing weights remain subject to their respective model terms. The [typing dictionaries](app/src/main/assets/Typing-NOTICE.txt) are derived from wordfreq under CC BY-SA 4.0. The Persian word-pair table is derived from Leipzig counts distributed by WM Keyboard under CC BY 4.0; see [its attribution notice](app/src/main/assets/Persian-NOTICE.txt).

Original TinyASR Keyboard code is available under [Apache License 2.0](LICENSE). Third-party models, libraries, and datasets retain their own terms. See the [third-party inventory draft](docs/legal-draft/THIRD_PARTY_NOTICES.md).
