# TinyASR Keyboard 0.4.0 · validation

Base commit `9d44a1fed76dd1d77b4014c271ce3915ce79e283`. The [wireframes](design/speech-chip-v04.svg) preceded the UI changes. They show the intended hierarchy. The implemented toolbar puts discard in the settings slot during a take to separate it from Stop, with a dedicated line for active recording status. Toolbar buttons and chip are 48 dp tall. The physical key order stays fixed across RTL and LTR locales. Labels fit available space, with full action names for screen readers.

## Local results

| Check | Result |
| --- | --- |
| Host JVM and catalog | 22 keyboard checks, 13 pack/layout checks, speech mode tests and 8 catalog/manifest tests passed. |
| Public JNI streaming | 25 checks each for JFK English and FLEURS Persian, including silence, drafts and final insertion. First drafts at 0.90 and 3.40 seconds of audio respectively. |
| Changes during replay | English produced 17 previews, then one final. Persian produced 23 previews, then one final. The first change queued Persian. The next queued Auto, which stayed Auto on a layout change. Uses a host editor double. |
| Sustained routing | Router invariants passed. Public Perle-ai rows 92 and 163 repeated the v0.3 FA → EN → FA and EN → FA routes. First Auto previews at 4.0 and 4.4 seconds of audio. |
| Short switches | [Held-out word experiment](WORD-PROBE-v04.md). The APK has no automatic word replacement option. |
| Android packaging | Built the keyboard and separate replay instrumentation APK locally. Verified v3 signing, package `io.github.hoomanjcode.tinyasrkeyboard`, version 0.4.0 (4), min API 29, target 34 and 16 KiB native load segment alignment for arm64-v8a and x86_64. |

Local build inputs were JDK 17, Android platform 34, Build Tools 36.0.0, NDK r27c and distribution Rust 1.93.1 with its matching cached standard library sources for Android. The existing SDK tools were referenced from the ignored build directory. No emulator, Android system image or KVM device was available. APK installation, Android rendering, TalkBack, live microphone input, on-device downloads and hardware performance remain unverified. No private audio was used.

## Repeat on a prepared Linux builder

Use the [build prerequisites](../README.md#build-and-tests). A fresh builder can use `scripts/setup-android.sh` for the project's pinned toolchain. Skip setup when it is already provisioned. A clean build without the local signing key creates its own development identity and cannot update an installation signed by a different key.

```sh
scripts/test.sh
scripts/build.sh
scripts/build-test-apk.sh
scripts/prepare-test-audio.py
scripts/test-stream.sh .deps/smoke/en-fa.tzf .deps/smoke/silero_vad.onnx .deps/smoke/jfk.pcm en country
scripts/test-stream.sh .deps/smoke/en-fa.tzf .deps/smoke/silero_vad.onnx .deps/smoke/fa-sample.pcm fa این
scripts/test-routing.sh
scripts/test-routing.sh .deps/smoke
```

Use `scripts/benchmark-routing.py` to fetch the sustained-switch fixtures and repeat the full bilingual benchmark. The [separate Android runner](../tests/device/README.md) uses only public clips.

## Android UI checklist for a test emulator

1. Install the keyboard APK. Launch TinyASR Keyboard, enable and select the IME, allow the microphone, select English and Persian, and download missing files. Confirm shared-file reuse. Check **Manage model files → Verify / repair**.
2. Focus **Try your keyboard**. Cycle the speech chip, switch layouts with the globe and the Space chooser, and repeat with three selected speech languages. Check a missing or unselected layout, a single voice without the detector, and an unchanged Auto route. Long-press the chip to return to speech selection.
3. With public test input, change the chip and layout during a draft and again during finishing. Confirm the current transcript replaces its own draft once and the next take uses the queued choice. Check explicit cancel, cursor movement and field changes.
4. Check Voice Only, the layout picker, tools, editing, return to letters and Android's picker. Verify disabled mic, cut and copy in a password field. Inspect light/dark, Persian RTL, small portrait and landscape widths, increased font scale and screen reader labels.
