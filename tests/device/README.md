# Optional Android replay instrumentation

Only run this on a test emulator/device you control. No microphone or third-party app is used. It runs the shipping TinyASR JNI, stream event parser and composing controller on Android with a real BaseInputConnection. It checks editable contents and a single final insertion, not audio capture hardware.

1. `scripts/prepare-test-audio.py` obtains the same public speech fixtures and pinned model/VAD, rejecting unexpected SHA-256 values.
2. Build the release APK with `scripts/build.sh`, then build the small, separate, test-only `scripts/build-test-apk.sh`. Never distribute the test package as the keyboard.
3. Install both APKs on the selected test device using its serial. Deploy only the public fixtures:

    adb -s SERIAL shell mkdir -p /data/local/tmp/tinyasr-qa
    adb -s SERIAL push .deps/smoke/jfk.pcm .deps/smoke/fa-sample.pcm .deps/smoke/en-fa.tzf .deps/smoke/silero_vad.onnx /data/local/tmp/tinyasr-qa/

4. Run:

    adb -s SERIAL shell am instrument -w -r io.github.hoomanjcode.tinyasrkeyboard.tests/io.github.hoomanjcode.tinyasrkeyboard.ReplayInstrumentation

The test-only runner copies verified model files into the target application's private model store. It streams up to eight seconds of each fixed public sample through native inference and actual Android Editable composition, requiring an early nonempty draft, more than one revision, the expected phrase, and one final insertion without erasing the original prefix. Only test code has access to the shell fixture reader; the installed keyboard has neither instrumentation entry points nor shell access. No Play Protect settings are changed.

For v0.6.0 the keyboard APK is in `build/` and the separate test APK is `build/v06/device-test/instrumentation.apk`. This older runner still exercises the standalone composing controller. The IME also checks ownership in the focused editor. Use `scripts/test-views.sh` for its actual acceptance, cancellation, pause and focus paths on a host JVM.
