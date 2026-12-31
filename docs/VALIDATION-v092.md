# TinyASR Keyboard 0.9.2 (11) Cloud checks

Started from the complete history at `ddf984c`. Tested source through `8a23259`. These captures use Android 14 framework Views and native Skia on the host. The audio and clipboard inputs are test fixtures.

| Idle voice pad | Same slot while recording |
| --- | --- |
| ![Mic and shortcuts](screens/v092/voice-360-en-light.png) | ![Waveform and Stop](screens/v092/voice-live-en-light.png) |

![Recent clipboard suggestion with dismiss and mic](screens/v092/clipboard-recent.png)

| Decimal and signed with comma locale | Numeric password |
| --- | --- |
| ![Signed keypad](screens/v092/number-signed.png) | ![PIN keypad](screens/v092/number-pin.png) |

| Theme | Preferences with a Persian layout |
| --- | --- |
| ![Dark preview](screens/v092/settings-theme-dark.png) | ![Persian preview](screens/v092/preview-preferences-fa.png) |

## Scope and outcomes

- `scripts/test.sh` passed. It covers keyboard logic, layouts, speech modes, planning and setup, with 10 additional catalog, manifest and privacy tests.
- `scripts/test-views.sh` passed all 55 tests in 134.018 seconds using the compiled Java classes, a resource-only test APK via `TINYASR_VIEW_APK` and the production JNI bridge compiled for Linux. It drives the service, Android editor connections, simulated AudioRecord, Termux boundary and settings. The suite exercised a corrected final result, stale and duplicate callbacks, immediate Stop and restart, no late microphone reads, Enter versus Stop, newline, field changes, lock and memory pressure, and warm cache expiry. A restart while a previous take finished used a new recorder and the same model handle. First synthetic PCM arrived 3.952 ms after that restart. A separate cold test measured 2.793 ms. These are individual host observations with a simulated microphone, not estimates of device latency or proof of a speedup.
- The clipboard tests cover a redacted copied number, sensitive label, dismissal, expiry, blocked fields, active recording, unsupported image MIME and a temporary URI read grant. The simulated editor rejected the image and the keyboard made no second insertion. Actual content provider permissions and receiving app support need phone testing. The manual code path does not read SMS.
- The host JNI smoke test passed, including bad language, empty input and missing model. English and Persian stream replays each passed 25 checks. Router invariants and mode replays passed. The quiet test recovered the expected word at 1/1000 gain, while some intermediate attenuations yielded imperfect nonempty transcripts.
- The automatic routing benchmark produced 3 word edits in 37 reference words on clip 92 and 1 in 30 on clip 163. It also chose French, German and French in order on the three-part fixture. No experimental word substitution is enabled.
- **Legacy strict replay remains variable.** In two full runs the old pause benchmark kept all four routes, with English JFK differing in text on both runs. One reported a word difference and the other punctuation or spacing. Three more JFK pairs using the same pinned host engine differed twice on the original ddf984c bridge and once on the updated bridge. This comparison checks exact transcript equality across independent decoder runs. The current IME exposes Stop and fresh takes, with no pause control. No equality assertion was relaxed.
- JDK 17, SDK 34, Build Tools 34.0.0, NDK r29 and Rust 1.101.0 were prepared with the project scripts. All 25 pinned source files verified. Java compilation, D8 conversion and ARM64 and x86_64 JNI compilation with 16 KiB ELF LOAD alignment passed. No device, store signing or installation was involved.

## Development build handoff

The [build instructions](../README.md#build-and-tests) use the cached dependencies. Run `scripts/build.sh` from the repository root for the separately authorized test build. It creates a new development key if none is present and the previous APK is absent. The old development key was unavailable during these checks. Do not promise an in-place upgrade without matching signer fingerprints. Verify the assembled APK, alignment and signer before delivery. A physical phone is still needed for actual microphone release and timing, third-party editor behavior, image paste and installed-app upgrade checks.
