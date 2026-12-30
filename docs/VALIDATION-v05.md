# TinyASR Keyboard 0.5.0 · release checks

Base `dd2fa1b`. [Concept and interaction review](design/compact-v05.md) committed in `991502e` before implementation.

## Installable artifact

| Item | Verified locally |
| --- | --- |
| APK | `build/TinyASR-Keyboard-v0.5.0.apk` · 1,483,814 bytes |
| SHA-256 | `657c1b766c1db11bbfa3038c43171f70d7bb68c5e0a6f4c6ef90bb24ce8a37d4` |
| Android package | `io.github.hoomanjcode.tinyasrkeyboard` · version 0.5.0 · code 5 · min 29 · target 34 |
| Signing | APK Signature Scheme v3 verified with one signer. Certificate SHA-256 matched the local v0.4.0 APK. |
| Native | arm64-v8a and x86_64. All eight ELF LOAD entries aligned to 0x4000. APK passed `zipalign -c -P 16 4`. |
| Permissions | RECORD_AUDIO and INTERNET. APK assets contain the catalog and license. No model, clip, test runner or isolated-word probe bundled. |

The keyboard APK above is the update for an installation signed with the same certificate. The separate `build/v05/device-test/instrumentation.apk` is only a test runner. Both APKs are ignored build products. The local build used the existing Android toolchain from Unity, JDK 17.0.21.1, platform 34, Build Tools 36.0.0, NDK r27c and Rust 1.93.1 with cached matching standard library sources. All 25 pinned engine files passed verification.

## Space gesture update

The rebuilt APK includes `b4c624b`. The signer matches both v0.4.0 and the earlier code 5 build. Only the DEX and signature entries changed in the APK. Both native libraries, the manifest and the assets are byte-identical to the previous build. The local checksum is in `build/v05-sha256.txt`.

Timed touch events on the typing and Voice Only spacebars each produced one space for a tap, no insertion for cancellation and exactly one call to `InputMethodManager.showInputMethodPicker()` on hold. Releasing after the hold inserted nothing. A typing swipe moved the cursor in both directions without requesting the picker or inserting text. The globe still cycles TinyASR layouts and Tools → Layouts selects by name. Holding the globe or the Voice Only keyboard button also requested the picker.

The [view tests](../tests/views/ViewsTest.java) count requests with a test-only Robolectric shadow. The system dialog and switching to a different installed keyboard still need device verification. Hiding the IME before the hold threshold produced no request, editor write or microphone read. Holds while dictating or paused produced no picker request or insertion. The tests then continued through explicit acceptance or cancellation.

## Render review

[All 47 PNGs](screens/v05/) are unedited keyboard surfaces from the actual Android views, rendered at 2 pixels per dp with Robolectric 4.14.1, Android 14 framework classes and native graphics. Tests attach the IME view to a host activity and supply an editor. They use the classes compiled for the release, the signed APK for resources, a shadow AudioRecord fed public PCM and the production JNI bridge compiled for Linux. The PNGs omit system navigation, system insets and the containing app. Files are also generated under `build/v05/screenshots/`.

The gesture update changed no visible keys. All 47 surfaces were rendered again. Forty files were byte-identical and the remaining seven differed only in the live waveform or draft. The committed examples are unchanged.

| Typing | Tools replacing the keys |
| --- | --- |
| ![360 dp English light](screens/v05/type-360-en-light.png) | ![360 dp tools](screens/v05/tools-360-en-light.png) |
| ![393 dp Persian dark](screens/v05/type-393-fa-dark.png) | ![393 dp tools](screens/v05/tools-393-fa-dark.png) |

| Listening | Paused |
| --- | --- |
| ![432 dp English](screens/v05/listening-en-dark.png) | ![432 dp English paused](screens/v05/paused-en-dark.png) |
| ![393 dp Persian RTL](screens/v05/listening-fa-light.png) | ![393 dp Persian paused](screens/v05/paused-fa-light.png) |
| ![Persian Voice Only](screens/v05/voice-listening-fa-dark.png) | ![Voice Only paused](screens/v05/voice-paused-fa-dark.png) |

The [emoji panel](screens/v05/emoji.png), [text editor](screens/v05/editing.png), [RTL configuration](screens/v05/rtl-fa.png) and [Voice Only strip](screens/v05/voice-360-en-light.png) use the same toolbar. The tests measure the view at 360, 393 and 432 dp across both languages and themes. Default typing and tools each measure 244 dp tall. Voice Only measures 100 dp. Toolbar targets are 48 dp tall, with a 24 dp painted chip. Dark accent icons, auto-sizing, chip padding, trace clearance and capture after layout were adjusted after inspecting the first frames. Tool names remain English. Persian uses the physical letter order and natural draft direction.

## Capture and editor behavior

Idle → Listening ⇄ Paused → Finishing → Idle. Accept works during listening and pause. X can also cancel during finishing. The two-minute capture limit pauses for a decision. An accepted take produces at most one [commitText](https://developer.android.com/reference/android/view/inputmethod/InputConnection#commitText(java.lang.CharSequence,int)) on the original connection. The preview stays in the IME. No editor action is invoked by Accept. Editing keys are inactive during a take to preserve the insertion point. Selecting text, moving the cursor or restarting input interrupts the take.

A capture ticket becomes invalid on every transition. Only the current ticket can enter a [non-blocking read](https://developer.android.com/reference/android/media/AudioRecord#READ_NON_BLOCKING). Pause closes that AudioRecord on the reader thread. The next ticket opens a fresh recorder. Already accepted audio may finish decoding during pause, so a draft can still settle. The trace freezes. It is driven by measured PCM level, smoothed and updated at most every 40 ms. One take can hold one route with a single decoder, optional detector, 60 blocks of 100 ms, a partial block, bounded detection history and at most 20 seconds of fixed-language quiet recovery. A language switch or a segment boundary can open a different decoder. Resume itself neither verifies files nor reloads a decoder. Finishing and cancellation release native resources on the worker after in-flight work returns. No cross-take cache.

The [IME lifecycle](https://developer.android.com/reference/android/inputmethodservice/InputMethodService) and a screen-off receiver invalidate ownership. A 200 ms main-thread check also catches lock, permission, visibility or connection changes. [View.setKeepScreenOn](https://developer.android.com/reference/android/view/View#setKeepScreenOn(boolean)) is requested only for visible listening, including startup. Pause, finish, errors and teardown clear it. No wake lock or timeout setting is used.

## Host timing

These are single-run host measurements using System.nanoTime. They do not predict mobile latency.

| Public clip | Observed path | First route push | Post-resume pushes | Median | Maximum |
| --- | --- | ---: | ---: | ---: | ---: |
| JFK | EN | 235.613 ms | 7 | 14.820 ms | 172.501 ms |
| FLEURS fa_ir | FA | 244.199 ms | 13 | 10.980 ms | 191.195 ms |
| Perle-ai 92 | FA → EN → FA | 0.001 ms | 13 | 0.002 ms | 319.521 ms |
| Perle-ai 163 | EN → FA | 0.002 ms | 9 | 0.002 ms | 133.406 ms |

The fixed-mode first 100 ms push opens the native recognizer. Each warm sample measures a 100 ms push on the same live route immediately after a 25 ms pause between blocks. The Auto route often just buffers that block until a detection hop. Its very small medians describe buffering. File verification, recording and UI are outside this measurement.

**Native replay limitation.** The original v0.5 run matched all four clips. In the gesture rerun timed above, the strict equality check passed the first three clips and failed on 163. Two retries failed on JFK. In a separate comparison, language routes matched for all four clips, but the paused transcript of 163 repeated the Persian word «ولی». Two of four uninterrupted replays of 163 also repeated that word. All four followed the same EN → FA route. The cause of the variation is unresolved. The recognizer and the test assertion are unchanged.

| English UI test | Click to state change | Click through forced layout and software bitmap draw |
| --- | ---: | ---: |
| Start | 24.381 ms | 154.014 ms |
| Pause | 0.712 ms | 31.316 ms |
| Resume | 1.645 ms | 70.914 ms |
| Accept | 2.203 ms | 106.187 ms |

The second column times the click handler. The third includes the control lookup, measurement, layout, bitmap allocation and draw on the JVM. It excludes display presentation. From tap to the test source's first PCM delivery was 223.553 ms at startup and 1.451 ms on resume. Capture and UI run concurrently. These readings apply only to the software source. Other replay work ran concurrently on the host. The test moved the isolated sandbox copy of the pack away during pause. Resume still produced the expected English phrase in one commit. The original public fixtures stayed in place.

## Tests run

- 22 keyboard logic checks, 13 layout and model planning checks, speech mode suite and nine catalog, package and privacy tests passed.
- Production host JNI streaming passed 25 checks per language. The first nonempty preview arrived after 0.90 seconds of English audio and 3.40 seconds of Persian audio. Silence, missing model, empty input and unsupported language checks passed. The quiet-recovery test reproduced a useful retry at 1/1000 amplitude. Intermediate attenuations produced imperfect nonempty text, which does not trigger retry.
- Router invariants passed, including contiguous delivery and idempotent finish. The legacy composing controller replay had 21 English and 25 Persian previews with one final each. The v0.5 IME uses the private preview described above.
- All 13 Android-view tests passed. Cases cover real key and tile actions, a dispatched drag/drop sequence, accessible pin swaps, emoji insertion and deletion, symbol pages, Space gestures, theme, height, hand position, mode cycling, private fields, editor actions, rapid pauses, recorder replacement via a test double, error cleanup and cancellation during finishing. Zero further source reads were observed on pause. No Send action occurred.
- Interruption checks cover cancel, hide, view visibility, finish, unbind, editor restart, selection, replacement connection, configuration, settings, memory pressure, screen-off broadcast and simulated keyguard lock. Assertions check the view's keep-awake flag, recorder release and no late insertion.

## Repeat

Use the [build prerequisites](../README.md#build-and-tests) with ffmpeg, Maven and JDK 17. A clean machine needs the pinned tools or compatible local equivalents. The first test setup needs public dependency access. The host view runner downloads pinned Android framework and AndroidX test artifacts and resolves the [test-only Maven dependencies](../tests/views/pom.xml). Set `VIEW_DEPS` to a dedicated cache directory if needed. This validation used a temporary cache and SHA-256-checked mirror copies of the two AndroidX archives because the direct Google endpoint returned 404.

```sh
scripts/test.sh
scripts/build.sh
scripts/build-test-apk.sh
scripts/prepare-test-audio.py
d=.deps/smoke
scripts/test-native-host.sh "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/jfk.pcm"
scripts/test-stream.sh "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/jfk.pcm" en country
scripts/test-stream.sh "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/fa-sample.pcm" fa این
java -Djava.library.path=build/stream-tests -cp build/stream-tests:.deps/test-libs/json.jar \
  io.github.hoomanjcode.tinyasrkeyboard.QuietRecoveryTest "$d/en-fa.tzf" "$d/silero_vad.onnx" "$d/jfk.pcm" en country
scripts/test-routing.sh
scripts/test-routing.sh "$d"
scripts/test-views.sh
# On a new builder, benchmark-routing.py also prepares 92.pcm and 163.pcm.
scripts/benchmark-routing.py
scripts/test-routing.sh --pause "$d"
```

This run reused the cached public fixtures. The [sample setup](../scripts/prepare-test-audio.py) and [routing benchmark](../scripts/benchmark-routing.py) identify the public sources and hashes. The entire download benchmark was not rerun.

## Still requires a device

No installed Android emulator, system image or KVM device was available. Attempts to retrieve official emulator indexes returned 404. The separate [Android instrumentation runner](../tests/device/README.md) built and verified but did not execute. No device, including the A37, was tested. The view tests cannot verify actual install or upgrade, permission dialogs, OEM editor behavior, drag dispatch by the window manager, TalkBack, hardware audio capture or latency, screen timeout enforcement, physical lock, battery use, on-phone downloads or memory use. Those remain device checks.
