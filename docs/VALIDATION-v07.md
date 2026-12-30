# TinyASR Keyboard 0.7.0 verification

Base `9014e14`. The [360 dp concept](design/voice-first-v07.md) was reviewed before implementation. Release code and Android-view tests are at `d13e13e`. See the [quick start](../README.md#quick-start) and [architecture](DESIGN.md).

## Signed update

| Check | Observed result |
| --- | --- |
| Local APK | `build/TinyASR-Keyboard-v0.7.0.apk` · 1,492,006 bytes (1.42 MiB) |
| SHA-256 | `1a9744a82330b086ffa97bd698b405bc57cf38886fbbd2233cfa29c78d75f90f` |
| Package | `io.github.hoomanjcode.tinyasrkeyboard` · code 7 · min API 29 · target API 34 |
| Update checks | Same package, increasing version codes and matching development signing certificate across 0.4.0, 0.5.0, 0.6.0 and 0.7.0. APK Signature Scheme v3 verified with one signer. |
| Native | arm64-v8a and x86_64. Eight ELF LOAD entries aligned at 0x4000. APK passed `zipalign -c -P 16 4`. |
| Contents | Both JNI libraries and assets matched v0.6 byte for byte. Only the manifest, DEX and signing entries changed. Catalog also matched v0.5. No model weights, key stores, audio fixtures, replay runner or word probe in the keyboard. |
| Permissions | RECORD_AUDIO and INTERNET. The latter covers user-requested model downloads. |
| Separate test APK | `build/v07/device-test/instrumentation.apk` built and signer checked. No installation or device instrumentation run. |

The incremental build used the local Unity Android tools, JDK 17, SDK 34, Build Tools 34.0.0 and NDK r29. All 25 pinned engine sources verified. The tests reused the existing English/Persian pack, VAD and TinyLID in isolated app storage with digest checks. The model directory, catalog revision and language preferences are unchanged. Actual Android installation, upgrade and retention of a particular device's files remain unverified.

## Rendered views

Android 14 framework Views with Robolectric and native Skia on Linux x86_64. These are unedited PNGs from the test process. The app-like editor scenes use Android EditText with fixed test prefixes. Audio comes from public recordings through a test AudioRecord source and production host JNI. The release APK has no test source.

| Voice pad | Typing |
| --- | --- |
| ![English light pad](screens/v07/voice-360-en-light.png) | ![English light letters](screens/v07/type-360-en-light.png) |
| ![Persian dark pad with outlines](screens/v07/voice-borders-fa-dark.png) | ![Persian dark letters with outlines](screens/v07/borders-fa-dark.png) |
| ![Typing shortcut in pad tools](screens/v07/voice-tools.png) | ![Voice pad shortcut in typing tools](screens/v07/tools-360-en-light.png) |
| ![Listening before switching](screens/v07/voice-live-en-light.png) | ![Same live English take in the editor after switching](screens/v07/live-en.png) |
| ![Paused Persian review with cancel](screens/v07/voice-paused-fa-dark.png) | ![Paused English live take](screens/v07/paused-en-light.png) |

[Persian live composition in a 393 dp RTL editor](screens/v07/live-fa.png). The full local set in `build/v07/screenshots/` includes 360, 393 and 432 dp widths, two languages and both themes. Tests required a 100 dp voice pad, a 244 dp typing view at default height, a wave target at least 48 dp wide and a typing spacebar at least 99 dp wide. The [render review](design/voice-first-v07.md#render-review) compares pixels with v0.6.

| Key borders off | Key borders on |
| --- | --- |
| ![Light theme menu](screens/v07/theme-light-off.png) | ![Dark theme menu](screens/v07/theme-dark-on.png) |
| ![Light without borders](screens/v07/voice-360-en-light.png) | ![Light with borders](screens/v07/pad-light-on.png) |
| ![Dark without borders](screens/v07/pad-dark-off.png) | ![Dark with borders](screens/v07/pad-dark-on.png) |

## Entry points and safety

All **25 [Android-view tests](../tests/views/ViewsTest.java) passed** in 74.003 seconds.

- Opening the keyboard with the legacy preference absent, true or false showed the voice pad. The old selector was absent. Checks included new focus with the same window, hide/show, view visibility, restart, width changes, pinning, grid, symbol and emoji panels, Persian layout selection and eight idle round trips. Navigation alone opened no recorder, invoked no system picker and made no editor write.
- The keyboard Settings shortcut launched the Settings intent. The test built that activity and connected its **Try your keyboard** field to the service. Typing a letter, returning and tapping period produced exactly `q.`. Changing borders from the grid updated the open Settings switch and vice versa. Light and Dark each passed on/off checks after hide and reopen, including the Settings accessibility node's checked state. Live typing started on. Turning it off persisted and enabled review acceptance.
- Public English, Persian and mixed EN/FA replays exercised revisions, RTL, Auto and final insertion. In-take page changes kept the recording bar, recorder reference, dictation object, draft, phase and expected keep-awake state. Only page navigation remained enabled in lower rows. Tests checked blocked Enter and Space holds, one accepted commit, zero Send actions and review cancellation even while finishing.
- Pause released the recorder. The read count stayed unchanged while paused, including switches in both directions. Moving the test copy of the model out of reach during pause still allowed resume with a new recorder and a completed English result. Further tests covered rapid pause/resume, stale edits, changed selection, connection replacement, private fields, clipboard guards, permission and read errors, lock, screen off, hide, restart, configuration, unbind and memory pressure.
- Both Space keys passed short tap, cancel and long press. The typing spacebar also passed cursor movement. A shadow counted Android picker requests. The system dialog itself was not displayed. A 22-character touch sequence arrived in order once per key.

## Host touch timings

Each timed tap dispatched MotionEvents at the target center through the root. The test checked pressed state, a changed pixel region, the resulting controls and a measured software draw. All 85 timed taps changed pressed pixels. Values are host monotonic milliseconds. The harness advanced the main looper between DOWN and UP and drained immediate posted clicks after UP. The two intervals are measured separately. UP → state includes dispatch and that drain. UP → draw includes layout. These measurements exclude display scanout and physical touch hardware.

| Action | n | DOWN → pressed | DOWN → draw | UP → state | UP → draw |
| --- | ---: | ---: | ---: | ---: | ---: |
| First expansion in the idle loop | 1 | 0.285 | 1.673 | 26.412 | 30.110 |
| Repeat to typing | 7 | 0.284 | 1.348 | 1.626 | 5.330 |
| Repeat to pad | 7 | 0.299 | 3.327 | 1.324 | 2.767 |
| Letter q | 7 | 0.590 | 5.201 | 0.612 | 5.537 |
| Speech chip | 7 | 0.487 | 5.061 | 4.486 | 9.552 |
| Globe | 14 | 0.453 | 5.321 | 8.572 | 14.393 |
| Open tools | 11 | 0.497 | 4.369 | 9.537 | 13.871 |
| Start | 1 | 0.338 | 3.053 | 17.354 | 44.840 |
| Pause | 1 | 0.555 | 9.648 | 1.404 | 10.737 |
| Resume | 1 | 0.665 | 8.607 | 1.883 | 9.290 |
| Accept to Finishing | 1 | 0.955 | 4.075 | 2.358 | 15.023 |

Multiple samples use medians. The idle loop ran in a warmed JVM. The slowest first expansion elsewhere in the suite took **213.906 ms** from UP through draw. The English in-take expansion took 111.476 ms, then 11.726 ms on the paused return to letters. Fresh row construction, host load and JVM warm-up matter. No device latency guarantee follows from these samples.

In the English test the first injected PCM arrived 113.675 ms after Start UP and 0.711 ms after Resume UP. The worker can receive samples before the main thread finishes drawing. Neither value measures a physical microphone, transcript arrival or completion of native inference.

## Native and logic checks

22 keyboard checks, 13 planner/layout checks, speech-mode checks and nine catalog/manifest/privacy tests passed. Host JNI decoded 11 seconds of JFK audio in 0.655 s and rejected empty audio, unsupported language and missing pack. The streaming harness passed 25 checks per language. First nonempty English and Persian drafts came at 0.90 and 3.40 seconds of input respectively. The runs produced 20 and 24 revisions, including 18 and 17 non-prefix corrections.

The router invariants, fixed-mode replays and pause state checks passed. The strict comparison matched paused and uninterrupted transcripts and routes for all four fixtures **in this run**. The table times the first 100 ms block pushed into the same native route after each 25 ms pause. It excludes UI and microphone startup. Auto often buffers a block before the next detector hop.

| Public fixture and route | Initial push, ms | Warm n | Median, ms | Max, ms |
| --- | ---: | ---: | ---: | ---: |
| JFK · EN | 220.749 | 7 | 136.838 | 193.989 |
| FLEURS · FA | 220.446 | 13 | 11.564 | 278.516 |
| Perle-ai 92 · FA → EN → FA | 0.002 | 13 | 0.003 | 325.987 |
| Perle-ai 163 · EN → FA | 0.001 | 9 | 0.002 | 385.910 |

## Limits

- [Repeated native replays have varied](VALIDATION-v05.md#host-timing) even without pauses. Isolated borrowed words may be missed or transcribed in the surrounding script. The [experimental probe](WORD-PROBE-v04.md) stays out of the app.
- The quiet-input check recovered the expected word at 1/1000 amplitude. At 1/300 and 1/600, incorrect nonempty drafts prevented the empty-result retry. Recognition accuracy across all 94 codes was not tested.
- No installed emulator, AVD, system image or KVM device was available. The [device runner](../tests/device/README.md) was built only. No phone, including the A37, was tested. Real IME window resizing, touch response, microphone latency, memory use, TalkBack, picker display, OEM editor behavior, actual lock and screen timeout enforcement and Play Protect remain unverified.

## Repeat

Use the [build prerequisites](../README.md#build-and-tests) and [fixture instructions](VALIDATION-v05.md#repeat). This run reused locally verified public fixtures and cached test dependencies. On a fresh builder run `scripts/prepare-test-audio.py` first. Run `scripts/benchmark-routing.py` after building the stream and router tests to obtain TinyLID and the two mixed-language clips if absent. The full download benchmark was not repeated.

```sh
scripts/test.sh
scripts/build.sh
scripts/build-test-apk.sh
d=.deps/smoke
scripts/test-native-host.sh "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/jfk.pcm"
scripts/test-stream.sh "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/jfk.pcm" en country
scripts/test-stream.sh "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/fa-sample.pcm" fa این
java -Djava.library.path=build/stream-tests -cp build/stream-tests:.deps/test-libs/json.jar \
  io.github.hoomanjcode.tinyasrkeyboard.QuietRecoveryTest "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/jfk.pcm" en country
scripts/test-routing.sh
scripts/test-routing.sh "$d"
scripts/test-routing.sh --pause "$d"
scripts/test-views.sh
```
