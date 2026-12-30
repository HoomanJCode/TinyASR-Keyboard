# TinyASR Keyboard

**Offline voice typing for Android 10 and later.** Type normally or use a small Voice Only pad. Download your packs once, then dictate on the device without a connection or an API key. This independent keyboard uses TinyASR for speech recognition.

[![English live correction in an Android editor with key borders enabled](docs/screens/v06/live-en.png)](docs/VALIDATION-v06.md)

## Start here

1. Open **TinyASR Keyboard**, enable it in Android's keyboard list, then select it with **Active keyboard**.
2. Choose **Allow microphone**. Under **Speech languages**, select one or more languages. Review the files, then choose **Download missing files**. Multilingual mode adds a shared language detector.
3. Tap the test field, then the rightmost microphone. Speak when the waveform appears. Words appear in the app and change as recognition improves. **Ⅱ** stops the microphone and keeps your place. **▶** resumes the same take. **✓** finishes the text once. Send remains a separate action in your app.
4. Tap the grid at the left for **Voice only**. The small row has delete, space, comma, period, Enter and a keyboard button. Tap the keyboard button to restore letters. Hold **Space** or the keyboard button to open Android's keyboard picker.

**Live typing** is on by default. Apps can see and save the developing text, including words that may change. For a private preview, turn off **Settings → Speech · on this device → Live typing**. In that mode the keyboard holds the draft until **✓** inserts it, and **×** discards it.

The waveform uses microphone samples. Keys stay in place during dictation. A two-minute audio limit pauses the take. Hiding the keyboard, locking the screen or changing fields stops dictation. Words already shown in the app can remain there. The keyboard avoids deleting them on interruption. Place the cursor without selecting text before starting. If the app changes the draft or cannot confirm its location, dictation stops. For editors with limited composing support, try turning off Live typing.

برای فارسی، **Speech languages → Persian (fa)** را انتخاب و بسته را دانلود کنید. میکروفون سمت راست را بزنید و وقتی موج صدا ظاهر شد صحبت کنید. به‌طور پیش‌فرض متن هم‌زمان در برنامه نوشته و اصلاح می‌شود. دکمهٔ مکث ضبط را متوقف می‌کند و با دکمهٔ پخش می‌توانید ادامه دهید. تیک متن را نهایی می‌کند و پیام را نمی‌فرستد. اگر می‌خواهید متن تا قبل از تأیید فقط در صفحه‌کلید بماند، **Live typing** را در تنظیمات خاموش کنید. در این حالت با ضربدر می‌توانید پیش‌نویس را کنار بگذارید. برای نمایش کادر دور کلیدها، گزینهٔ **Key borders** را در بخش **Theme** روشن کنید.

## Speech languages

Tap the small pill beside the microphone to cycle **EN → FA → EN+FA Auto**. For other sets the chip cycles through the selected codes alphabetically, then Auto. Larger sets and long pairs show **Auto · count**. Hold the chip or choose **Tools → Speech** to manage languages. With one language selected, a tap opens the list. Changing the selected set starts a new multilingual set in Auto.

- **Single language** uses one recognizer and the speech activity file. Changing the typing layout follows an installed, selected voice when there is an unambiguous match. An unavailable match leaves the current voice in place. If you explicitly select a missing voice, tapping the mic opens setup.
- **Auto** keeps all selected speech languages active across typing layout changes. TinyLID uses 2.4-second windows every 0.4 seconds. Two matching votes switch the single active decoder. An isolated borrowed word may stay in the surrounding script. The [word experiment](docs/WORD-PROBE-v04.md) remains outside the app.
- Choose your speech mode before starting. While recording, the dictation controls replace the entire shortcuts row. Pause preserves the current language route and pending audio. Ending a take frees the recognizer.

## Typing and customization

- Tap **Space** to insert one space. Slide left or right on the typing keyboard’s spacebar to move the cursor. Hold **Space** to open Android’s keyboard picker directly. Finish or cancel dictation before switching keyboards.
- Tap the globe to cycle TinyASR [typing layouts](docs/TYPING-LAYOUTS.md), including Persian and Arabic. Choose **Tools → Layouts** to select one by name. Holding the globe also opens Android’s picker. Hold comma for emoji and Persian period for نیم‌فاصله. Use **?123** for numbers and symbols, then **ABC** to return.
- Tap the grid for tools. Hold a tile and drag it over a top shortcut to pin it, or drag one shortcut over another to swap them. Screen readers have pin actions. The left arrow closes the tray. Narrow keyboards fit fewer pins.
- **Clipboard** asks the editor to paste. **Text editing** offers arrows, select all, cut, copy, paste, undo and redo. Editors decide which actions they support. The keyboard keeps no clipboard history.
- **Tools → Theme** offers System, Light and Dark. Turn on **Key borders** there or under **Settings → Theme** for individual outlines on typing and Voice Only keys. Borders are off by default. **One-handed** cycles left, right and full width. **Resize** adjusts key height. Tap the height value to reset. Settings also offers a number row and touch feedback.
- The download manager covers 38 packs and 94 language, script or dialect codes. Several packs support multiple codes. Indistinguishable spoken variants must be used one at a time. Files are verified against pinned compressed and decompressed SHA-256 hashes and sizes.

## Privacy and troubleshooting

- The manifest requests **microphone** and **internet**. The keyboard processes audio and drafts in memory. With Live typing on, the focused app receives revisions. There is no server speech provider, analytics, account, update installer or background audio recording. The only network feature is your explicitly requested recognizer, VAD and language detector downloads. No transcription runs on a server. Select **Manage model files** to inspect, verify, repair or remove a file. The app warns before removing a required shared file.
- Password fields and editors requesting no personalized learning disable dictation and clipboard actions. Only a visible, listening keyboard requests that the screen stay on. Pausing clears that request. No microphone audio or transcript is logged. Enable **Advanced → Developer mode** if needed to collect **local signal measurements only**: input source/rate, duration, signal level and event count.
- In single-language mode, very quiet audio with no streaming result may get one bounded, locally amplified second pass. True silence and utterances longer than the recovery window are not replayed. Failure messages distinguish missing input, muted input, low level, missing model, unsupported language and an editor refusing insertion.
- If a downloaded pack gives no words, first verify **Speech languages**, test in the built-in field, check the device's global microphone access, then under **Developer mode** try **Use alternate microphone source** and repeat. Share only the diagnostic summary if needed, not private recordings.
- This is a development build. Keep Play Protect enabled; do not override a harmful-app block. A source build or matching signature alone does not establish safety.

See the [v0.6 design review](docs/design/live-v06.md), [captures, timings and validation](docs/VALIDATION-v06.md), [sustained switching measurements](docs/VALIDATION-v03.md) and [typing layouts](docs/TYPING-LAYOUTS.md).

## Build and tests

Linux x86_64 prerequisites: Bash, Python 3, Git, curl, unzip, zip, tar and a host C/C++ toolchain. No Android Studio required.

- `scripts/setup-android.sh`: installs verified build tools privately under .deps (JDK17, SDK 34, Build Tools 34.0.0, NDK r29 and Rust 1.101.0).
- `scripts/build.sh`: restores 25 pinned TinyASR source files by digest, builds native ARM64 and x86_64 libraries, verifies 16 KiB ELF alignment, builds and signs `build/TinyASR-Keyboard-v0.6.0.apk` (version code 6). The development key stays outside Git. Updates require the matching signing certificate. Keep development keys out of Play releases.
- `scripts/test.sh`: host typing logic, model planner, layout and catalog/manifest tests.
- `scripts/test-routing.sh`: deterministic router checks using the same router class as the microphone. With public replay fixtures prepared, `scripts/test-routing.sh .deps/smoke` exercises changes during live drafts. `scripts/benchmark-routing.py` compares fixed and automatic recognition on hash-pinned public speech without adding audio or models to Git.
- `scripts/test-stream.sh MODEL.tzf VAD.onnx AUDIO.pcm [language [expectedWord]]`: production JNI and transcript classes with public prerecorded 16 kHz PCM16 mono. This tests early drafts, final replay, silence, invalid-language rejection, composing updates and rate conversion. See [validation](docs/VALIDATION-v06.md) for the current results.
- `scripts/test-routing.sh --pause .deps/smoke` compares paused and uninterrupted routes on four public clips. `scripts/test-views.sh` exercises the real IME views and host JNI using Robolectric. See the [validation steps](docs/VALIDATION-v06.md) for prerequisites and limits.

TinyASR [pinned source](https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84) is Apache-2.0; its license is bundled. Downloadable models are not redistributed in the APK. [Model card](https://huggingface.co/TelegramMessenger/TinyASR) · [Silero VAD](https://github.com/snakers4/silero-vad).
