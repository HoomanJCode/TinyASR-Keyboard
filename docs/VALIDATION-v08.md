# TinyASR Keyboard 0.8.0 verification

Base `4b9e290`. Release code `97f93b9`, final test changes `9c0352e`. [Opt-in and usage](../README.md#termux-voice-typing) · [Placement study](design/termux-v08.md) · [Lifecycle and data handling](DESIGN.md#termux-terminal-exception)

## Signed update

| Check | Result |
| --- | --- |
| Local APK | `build/TinyASR-Keyboard-v0.8.0.apk` · 1,492,006 bytes · 1.42 MiB |
| SHA-256 | `6d08782a0a4985c48e9ecc25dbf7e228388a84f66f85fb17037846a3d1429fd9` |
| Update metadata | `io.github.hoomanjcode.tinyasrkeyboard`, version code 7 → 8, min SDK 29, target SDK 34 |
| Signature | Verified APK Signature Scheme v3. One signer. Certificate matches the local development APKs from 0.4.0 through 0.7.0. |
| Native code | arm64-v8a and x86_64. All eight ELF LOAD entries aligned to 0x4000. Passed `zipalign -c -P 16 4`. |
| Files | JNI libraries and all assets including the catalog match 0.7.0 byte for byte. Only DEX, manifest and signature entries changed. DEX contains the new opt-in and review code. No model files, audio, test runner, word probe or keystore bundled. |
| Permissions | RECORD_AUDIO and INTERNET, unchanged. No Termux permissions, shell integration or configuration changes. |

Built incrementally with the local Unity Android tools, JDK 17, SDK 34 and NDK r29. All 25 pinned engine sources verified. Model storage and existing preference keys are unchanged. No installed upgrade was attempted.

## Supported input

The reference is the official Termux Android [v0.118.0 TerminalView](https://github.com/termux/termux-app/blob/v0.118.0/terminal-view/src/main/java/com/termux/view/TerminalView.java#L259-L383), [v0.118.3 TerminalView](https://github.com/termux/termux-app/blob/v0.118.3/terminal-view/src/main/java/com/termux/view/TerminalView.java#L301-L425) and [upstream source](https://github.com/termux/termux-app/blob/master/terminal-view/src/main/java/com/termux/view/TerminalView.java). These are source comparisons. No version was run on Android hardware or an emulator.

- The exception requires the **Termux voice typing** preference and an Android-reported package name of exactly `com.termux`. It recognizes `TYPE_NULL` and the exact classless character-mode value `0x00080090` with `IME_FLAG_NO_FULLSCREEN`. The latter is a combination of two flags without a text class. The rule uses the input signature, with no app version or signing-certificate check.
- A real text-class visible password, text password, web password, numeric password or no-personalized-learning flag remains blocked. Other classless types and unrelated apps get no exception. Ordinary rich fields retain their composing or deferred behavior.
- Both committing and finishing composition can send text immediately. Termux can map a newline to Return. The keyboard never reads an editor snapshot for the terminal or composes there. It also avoids [Android's default input-view and candidates cleanup](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-14.0.0_r1/core/java/android/inputmethodservice/InputMethodService.java#L2468-L2525) and [input cleanup](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-14.0.0_r1/core/java/android/inputmethodservice/InputMethodService.java#L3133-L3150) that can flush composing text.
- The keyboard treats C0, DEL, C1, Unicode separators, format characters, malformed surrogates, private-use and unassigned code points as separators. Runs of separators become one interior space and leading or trailing separators are omitted. This includes join controls such as Persian half-space. Empty results cannot be inserted. No prefix is inferred from terminal contents. Visible punctuation and shell syntax remain the user's responsibility.
- An Android connection can survive internal session and prompt changes. Hidden password entry, modifiers, raw mode and interactive programs are outside the keyboard's view. Printable input can cause immediate actions. Avoid sensitive or interactive prompts. Check the active prompt before Insert. Check what arrived before manually using Enter or trying again after uncertain delivery.

## Actual Android views on the host

| Keyboard-only partial | Final reviewed line |
| --- | --- |
| ![English preview](screens/v08/termux-listening.png) | ![English review, no terminal write yet](screens/v08/termux-review.png) |

[Speech settings group with the switch off](screens/v08/termux-setting.png) · [Persian review with dark bordered keys](screens/v08/termux-review-fa.png)

Unedited captures of production Views using Robolectric, Android 14 and native Skia. Public prerecorded audio supplied through a test AudioRecord source went through production host JNI. The test connection models immediate writes and missing surrounding text. No actual Termux window, PTY or shell was involved. Six ordinary captures matched 0.7.0 byte for byte, covering English light and Persian dark bordered voice and typing views, and both tools grids.

## Test results

**32 [Android-view tests](../tests/views/ViewsTest.java) passed in 88.149 s** including all 25 prior tests. The seven Termux cases cover the following paths.

- The keyboard gear launched Settings. The test opened that activity, checked the default-off switch and confirmed persistence after enabling it. Neither opt-in nor switching pages started audio. Disabled and protected fields, wrong packages, altered flags, clipboard restrictions and Unicode normalization were checked.
- Public English speech passed through the mic, rolling preview, live and paused page switches, warm resume, finish, final review and Insert. The connection observed no interim writes, composition, snapshot queries, deletion, editor actions, key events or composing flushes. It saw exactly one reviewed line after Insert. The recorder was released and keep-awake cleared by review. Public Persian speech exercised the alternative classless signature, RTL review, a page switch and discard without insertion.
- Scripted recognizer callbacks in a separate test forced several partials, a changed final, controls and stale results. The displayed sanitized string matched the single write. Duplicate, reentrant, rejected and throwing commits never retried. Empty input was rejected and a long review scrolled in both directions.
- Sixteen review interruptions included input replacement, restart, privacy and field mutations, focus changes, screen off, selection changes, memory pressure, unbind, opt-out and revoked microphone permission. Additional capture cases checked lock, permission loss, cancel, finish and connection replacement with stopped reads. Existing ordinary editor tests cover live and deferred EN/FA, Auto, ownership, one final commit, no Send, Space gestures and the Android picker request.
- All 94 timed root touch checks showed changed pressed pixels. In one Termux run Pause and Resume took 0.754 and 0.951 ms from UP to handler completion. Finish to Finishing took 1.254 ms and Insert took 5.802 ms. These are JVM measurements excluding hardware and final inference. The regular English test saw the first injected PCM 98.850 ms after Start UP and 0.762 ms after Resume UP.

**Native tests and variance.** The 22 keyboard, 13 planner/layout, speech-mode, nine catalog/manifest/privacy and router checks passed. Host JNI decoded 11 s of JFK audio in 0.836 s and rejected empty input, unsupported language and missing model. Streaming passed 25 checks each for English and Persian. First drafts appeared after 0.90 and 3.40 s of input respectively. Quiet recovery helped at 1/1000 amplitude. At 1/300 and 1/600 the expected word was missing from nonempty output.

The first strict paused-versus-uninterrupted run failed on the JFK route/result comparison. The assertion prints no word diff. An unchanged rerun matched all four samples and routes. [Repeated outputs have varied previously](VALIDATION-v05.md#host-timing). This remains unresolved. No recognizer or routing changes were made. Isolated foreign words remain unreliable.

| Rerun · first 100 ms block after each pause | n | Median push, ms | Max, ms |
| --- | ---: | ---: | ---: |
| JFK · EN | 7 | 146.304 | 221.010 |
| FLEURS · FA | 13 | 11.369 | 245.866 |
| Perle-ai 92 · FA → EN → FA | 13 | 0.006 | 300.240 |
| Perle-ai 163 · EN → FA | 9 | 0.003 | 135.525 |

These times measure the route, including buffering between detector hops. They exclude UI and microphone startup.

## Reproduction and device limits

Use the [same fixture preparation and commands as v0.7](VALIDATION-v07.md#repeat) with the [current build](../README.md#build-and-tests). Run `scripts/test-views.sh` after the native router tests. Captures go to `build/v08/screenshots/`. This run reused verified public fixtures and local dependency caches. The [standalone instrumentation APK](../tests/device/README.md) was built and its signer verified. It tests ordinary editor replay only.

No Android emulator executable, system image, AVD or KVM device was available. No phone was accessed. Actual installation, device upgrade, hardware microphone, touch timing, OEM lifecycle and official Termux integration still need device verification. A future emulator check should use a disposable session with an empty ordinary prompt, no modifiers and innocuous test words. Verify no change until Insert, no Return on Insert, and no insertion after dismissing the IME. Never use a real secret for testing.
