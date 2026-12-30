# v0.2.0 validation

## What changed

The earlier build collected audio via a single 16 kHz VOICE_RECOGNITION source and only decoded after Stop. A failed or silenced microphone and a genuine empty recognition looked the same. This release streams bounded PCM chunks to native TinyASR session_push while listening and session_finish on Stop. The IME replaces only its own composing span as previews change, then inserts the confirmed result once. It checks the current input connection, session generation, visibility and protected-field status before any write. The default capture source is MIC; a settings switch prefers VOICE_RECOGNITION instead. Capture tries 16, 48, and 44.1 kHz inputs, converts the *actual* rate to native 16 kHz with continuous phase, and reports local signal measurements.

The download-success/no-text report came from a real Samsung device. Its exact microphone or editor state was not available; the tests below do not establish that device's specific cause. An independent sign-and-build is not a Play Protect approval. No credentials, voice recordings or test models are included in Git.

## Repeatable cloud checks

- **Native engine:** pinned Apache-2.0 TinyASR `c2e03f26442ab2e4b9e14c3919a85eede2f86d84`, ABI 10. Verified 25 source entries, model and VAD SHA-256. The actual APK contains only the two expected permissions (microphone, Internet), IME declaration and 16 KiB aligned native libraries for ARM64 and x86_64.
- **Source checks:** 22 typing logic cases and 7 catalog/manifest tests passed. Streaming tests exercise actual C API/JNI, app-side event parsing, correction of provisional words, deduplication, one final insert, cancellation, rejecting stale/changed/hidden/protected editors, explicit queue overload, clearing abandoned audio, continuous 16/44.1/48 kHz resampling, zero signal, silenced clients and unsupported languages. Each English/Persian replay runs 25 checks; many checks overlap, so they are not 50 distinct scenarios.
- **English:** public-domain JFK speech sample from [whisper.cpp](https://github.com/ggml-org/whisper.cpp/blob/master/samples/jfk.wav), 11.00 seconds, selected en on the pinned en-fa pack. First nonempty text after 0.90 seconds of input, 19 distinct draft updates. On the instrumented Linux run, 17 updates revised earlier text rather than simply appending characters. End result contained the expected “ask not what your country can do for you” and was inserted once; 2 seconds of zero PCM inserted nothing.
- **Persian:** [Google FLEURS](https://huggingface.co/datasets/google/fleurs) test split fa_ir, row ID 1665, filename 10039392309700583023.wav (not distributed). Selected fa on the identical downloaded en-fa pack. 16.98 seconds; first draft after 3.40 seconds of input, 29–31 updates in repeat runs. One instrumented run revised earlier text 20 times. Confirmed words matched the reference phrase including «این سند بر اساس این درز اطلاعاتی است». This is a functional check, not a population-wide accuracy benchmark.
- **What “latency” means:** the clip was supplied in 100 ms blocks, faster than live playback. Time of first draft is the *amount of input required*, not a measurement of a Galaxy microphone, phone CPU, or network.
- **Quiet audio:** attenuating the same Persian clip by 50–1,000× did not deterministically reproduce empty output in the old file decoder. It sometimes degraded words. The new fallback is explicitly limited to otherwise-empty, non-silent, low-level input, at most 20 seconds, with a gain cap. No claim that attenuation alone caused Hooman's report. Long/true-silent recordings do not trigger recovery.

## Phone acceptance

Install the update over 0.1.0; it uses the same package and development signing certificate. Keep Play Protect on. The app preserves existing model files, because the pinned revision and storage layout are unchanged.

1. Choose voice language **fa**, verify the downloaded pack, and check microphone permission/device-wide access.
2. In the built-in test field, tap the mic, wait for **Listening**, then say an ordinary 5–10 second Persian phrase. Look for an underlined draft changing before Stop; the finished sentence must appear once.
3. Repeat with airplane mode and Voice only enabled. Test cancellation, switching fields, and typing manually. Voice must not start in a password field. The system IME picker must still be reachable.
4. If there are no words, capture the **last capture diagnostics** screen. Source/rate/duration, peak, RMS, Android silencing and event counts should distinguish no input from a decoder or editor problem. The diagnostic does not contain audio or transcript.

## Android installation and test scope

The signed release, package `io.github.hoomanjcode.tinyasrkeyboard`, version `0.2.0` (code 2), installed on an Android 11 (API 30) x86_64 software emulator. We pulled the installed base.apk and compared it byte-for-byte with the release file; both have SHA-256 `a3d590657a86d2bed39213e3216feb2d27dcc405c9ef1d4b8f2340bb9a1bced7`. Android listed, enabled and selected the package as an input method. This confirms installability and registration, not real microphone behavior.

For reproducible Android replay on a test phone or emulator see [test instructions](../tests/device/README.md). Never install the instrumentation APK as your ordinary keyboard. No Play Protect settings were modified, and no Samsung hardware or personal audio was available for these tests.
