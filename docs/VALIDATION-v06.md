# TinyASR Keyboard 0.6.0 verification

Based on `04a0adf`. The [design study](design/live-v06.md) preceded implementation. The examples below show the Android views from release source `e6ba6d1`.

## Local update

| Check | Result |
| --- | --- |
| Signed APK | `build/TinyASR-Keyboard-v0.6.0.apk` · 1,487,910 bytes |
| SHA-256 | `312f3fb68f4da36096ffa4b8a80d1ab7f12b06dba417ec7f1e1c31e1393375e7` |
| Upgrade metadata | Same package `io.github.hoomanjcode.tinyasrkeyboard`, version code 5 → 6, min API 29, target API 34 |
| Signing | APK Signature Scheme v3 verified, one signer, same development certificate as both 0.4.0 and 0.5.0 |
| Libraries | arm64-v8a and x86_64, all eight ELF LOAD entries aligned to 0x4000, APK passed `zipalign -c -P 16 4` |
| Files | Both JNI libraries and all assets, including the 38-pack catalog, matched 0.5.0 byte for byte. Only DEX, manifest and signatures changed. No model, test fixtures or word probe bundled. |
| Test runner | `build/v06/device-test/instrumentation.apk` built and signature checked separately. The runner now uses EditorDraft and an EditText. |

The local Unity Android toolchain built both ABIs incrementally. All 25 pinned engine sources verified. Existing settings keys, the model directory and catalog revision are unchanged. The tests copied and verified previously downloaded public recognizer, VAD and detector files in isolated app storage. An installed upgrade and preservation of a specific phone's files remain unverified.

## Live editing

| English, 360 dp | Persian, 393 dp, RTL |
| --- | --- |
| ![English editor and keyboard](screens/v06/live-en.png) | ![Persian editor and keyboard](screens/v06/live-fa.png) |

The top of each capture is an actual Android EditText. The test seeded the prefix. The underlined part came from public speech through the production recognizer. Android editors can draw composition differently. The default toolbar shows a PCM trace, pause or resume, and finish. Only deferred typing adds a private preview and cancel.

| Live typing paused | Deferred Voice Only recording |
| --- | --- |
| ![Paused in English](screens/v06/paused-en-light.png) | ![Private Persian preview](screens/v06/voice-listening-fa-dark.png) |

[EditorDraft](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/EditorDraft.java) checks a collapsed cursor, the draft, adjacent text up to 32 UTF-16 units on each side, and composing spans or the editor's candidate-range acknowledgement. It requests a bounded surrounding window on API 31+ and falls back to extracted text when an absolute location is unavailable. Editors can return more text than requested. The keyboard retains only the local context for the take. See Android's [composing operations](https://developer.android.com/reference/android/view/inputmethod/InputConnection) and [selection callbacks](https://developer.android.com/reference/android/inputmethodservice/InputMethodService#onUpdateSelection(int,int,int,int,int,int)).

The IME checks visibility, privacy, permission, session, connection and editor identities before delivery. It uses a single final commit and never retries a rejected write. Interruption stops capture and invalidates late results. It can leave already visible words in the app. It does not delete characters to undo them. An editor that cannot supply reliable location data may refuse dictation. Android does not provide an atomic compare-and-replace across apps. Concurrent edits between a read and a write, inaccurate editor reports and changes outside the observed window remain limits.

## Key borders

Use [Tools → Theme](screens/v06/theme-panel.png) or Settings → Theme. Both controls persist the same option. Each column below uses the same 360 dp width. Outlines sit inside the hit rectangles. The final stroke colors are #586e84 in light, #a0b4cb in dark and #61748a on the dark theme's return key. Nominal stroke contrast against adjacent fills and the board is at least 3.07 to 1. This calculation excludes edge antialiasing.

| Off by default | On |
| --- | --- |
| ![English light](screens/v06/type-360-en-light.png) | ![English light outlined](screens/v06/borders-en-light.png) |
| ![Persian dark](screens/v06/type-360-fa-dark.png) | ![Persian dark outlined](screens/v06/borders-fa-dark.png) |
| ![English Voice Only](screens/v06/voice-360-en-light.png) | ![Outlined English Voice Only](screens/v06/voice-borders-en-light.png) |
| ![Persian Voice Only](screens/v06/voice-360-fa-dark.png) | ![Outlined Persian Voice Only](screens/v06/voice-borders-fa-dark.png) |

All 59 files in `build/v06/screenshots/` were generated at 2 px per dp using Android 14 framework classes and native graphics on Robolectric 4.14.1. [Selected PNGs](screens/v06/) are unedited copies. They exclude system insets and navigation. Public PCM was supplied by a test AudioRecord shadow. The host used the Linux build of the production JNI bridge. No audio source or test harness ships in the keyboard APK.

## Touch measurements

[ViewsTest](../tests/views/ViewsTest.java) dispatches MotionEvents at key centers through the attached keyboard root. It uses System.nanoTime for host wall time, verifies pressed state and changed pixels in each key rectangle on the first software draw, and checks the resulting action. A 40 ms virtual hold separates the events. UP state includes draining immediate Android click callbacks. UP draw includes control lookup, measurement, layout and drawing into the reused bitmap. These numbers exclude compositor and hardware presentation. They measure different work from the older performClick test.

| Target | Samples | DOWN → pressed | DOWN → drawn | UP → state | UP → drawn |
| --- | ---: | ---: | ---: | ---: | ---: |
| Start dictation | 1 | 4.401 | 14.614 | 33.735 | 77.017 |
| Pause dictation | 1 | 1.308 | 10.737 | 1.401 | 10.930 |
| Resume dictation | 1 | 0.634 | 8.445 | 2.245 | 10.983 |
| Accept dictation | 1 | 1.673 | 13.834 | 2.357 | 32.764 |
| Letter q | 7 | 0.439 | 4.674 | 0.615 | 5.599 |
| Speech chip | 7 | 0.462 | 4.725 | 5.716 | 13.639 |
| Open tools | 7 | 0.411 | 4.761 | 4.983 | 8.714 |
| Close panel | 7 | 0.443 | 3.970 | 8.966 | 16.882 |
| Globe | 14 | 0.430 | 5.386 | 11.912 | 22.870 |
| Keyboard settings | 1 | 0.348 | 3.081 | 5.100 | 9.806 |

Times are in milliseconds, with medians for repeated targets. Accept measures entry into Finishing. Native finalization and editor delivery follow asynchronously. Resume to first test PCM was 0.720 ms versus 104.031 ms at startup. The test moved its isolated copy of the recognizer pack out of reach while paused. Capture resumed with a fresh recorder and the existing native session.

### Comparing the same taps

A separate host comparison used the same test loop with each release's classes and APK, with seven rounds and two globe taps per round. It sent adjacent DOWN and UP events with timestamps 40 ms apart and measured UP through the resulting draw. It omitted the intervening pressed-frame draw for both builds. In an exploratory run, advancing Robolectric's clock with the old ripple active made a simulated tap last about seven virtual seconds and triggered a long press. That observation cannot explain a phone symptom.

| Median UP → drawn, ms | 0.5.0 | 0.6.0 |
| --- | ---: | ---: |
| Letter q | 9.646 | 8.023 |
| Speech chip | 96.908 | 45.627 |
| Open tools | 55.243 | 19.033 |
| Close panel | 89.327 | 50.711 |
| Globe | 116.819 | 56.225 |

The speech chip now updates without replacing keys. Its slot stays put across modes. At most two letter layouts and one tools grid are reused within an editor. Frozen rows are discarded, and the grid distinguishes private fields. Switching pause and resume no longer changes slot geometry. When recognition gets ahead of the UI, the keyboard applies the newest complete draft. It checks only relevant pack candidates and keeps at most four recent plan descriptions. Model validation and inference remain on the worker. Host load, startup and JIT behavior affect results. These measurements cannot isolate the cause of device-specific missed taps.

## Regression tests

- All 20 Android-view tests passed. The toolbar entry point launched the Settings intent. The test opened that activity, toggled Live typing and confirmed persistence and deferred acceptance. Checks cover repeated revisions, shortening, same-length corrections, edits in the middle of existing text, span loss, changed selection, external replacement, privacy changes, connection replacement and no Send. Native replays exercised English, Persian RTL and Auto on mixed English and Persian.
- Additional cases cover rapid key input, Tools, pinning, layout changes, theme persistence, private clipboard actions, emoji, cursor movement, Space tap, cancel, swipe and hold, both Space keys and blocked switches during dictation. The picker shadow counts requests to Android. No system dialog ran on the host.
- Pause, resume, finish, deferred cancellation during finishing, errors, hide, lock, restart, unbind, configuration and memory pressure were exercised. The tests check the view's keep-awake flag, recorder release, stopped reads and no late commits.
- 22 keyboard logic checks, 13 planner and layout checks, speech mode tests and nine catalog, privacy and package tests passed. Production host JNI rejected invalid language, missing model and empty input. Streaming passed 25 checks in each language, with first previews at 0.90 s of English and 3.40 s of Persian audio. Quiet recovery helped at 1/1000 amplitude. At 1/300 and 1/600 there was nonempty but incorrect output, so the empty-result fallback did not run.
- Router invariants and legacy mode replays passed. The strict paused-versus-uninterrupted comparison matched all four routes and transcripts in this run. [Previous runs varied even without pausing](VALIDATION-v05.md#host-timing). Exact replay stability remains unproven.

| Native route | First push | Post-resume count | Median push | Maximum |
| --- | ---: | ---: | ---: | ---: |
| JFK · EN | 220.090 | 7 | 137.447 | 231.256 |
| FLEURS · FA | 221.845 | 13 | 11.786 | 288.564 |
| Perle-ai 92 · FA → EN → FA | 0.001 | 13 | 0.003 | 297.741 |
| Perle-ai 163 · EN → FA | 0.001 | 9 | 0.002 | 132.789 |

Milliseconds per 100 ms block on the same host route after 25 ms pauses. Auto often buffers a block until a detection hop. These are inference or buffering costs, independent of the button timing. A warm model does not guarantee a short push.

## Repeat and limits

Follow the [build prerequisites](../README.md#build-and-tests) and [public fixture setup](VALIDATION-v05.md#repeat). Reuse verified fixtures when present. This run reused the local JDK, C++ wrapper, downloaded packs, audio and Maven cache. It did not repeat the full download benchmark.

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

No installed emulator, Android system image or KVM device was available. Both official repository index requests returned HTTP 404. The [instrumentation runner](../tests/device/README.md) was built but could not run. No phone, including the A37, was tested. Installation, actual upgrade, real microphone latency, physical gestures, OEM editors, TalkBack, lock behavior, display timeout enforcement, device memory use and the system picker need Android device verification.
