# TinyASR Keyboard

**Offline voice typing for Android.** An independent keyboard with a standard text layout and a voice-only pad. After downloading a language pack, no connection or API key is needed to dictate. Speech recognition uses only TinyASR on your device. This project is not affiliated with Google, Gboard or Telegram.

## Start here (Android 10+)

1. Open **TinyASR Keyboard**. Enable it in Android's list of keyboards, then use **Active keyboard** to select it.
2. Choose **Allow microphone** if prompted; it disappears once granted. Choose one or more **Speech languages**. Review the required files and choose **Download missing files**. Multilingual mode adds a shared language detector; files are verified once and reused.
3. Tap the test field. Tap the microphone, wait until it says **Listening**, and speak. The active field shows a changing draft. Tap **Stop** to replace the draft with the final transcript. Only one dictation session writes to the editor at a time.
4. For microphone-only use, turn on **Keyboard → Voice only** or open the keyboard toolbar's tools. The voice pad has a dedicated stop/cancel and a way back to text or to the system keyboard picker.

برای فارسی، **Speech languages → Persian (fa)** را انتخاب و بسته را دانلود کنید. زبان گفتار با چیدمان تایپ جداست. در کادر آزمایش میکروفون را لمس کنید، بعد از ظاهر شدن **Listening** بگویید «امروز هوا خوب است». متن در همان کادر تغییر می‌کند؛ با دکمهٔ توقف نهایی می‌شود. برای تایپ فقط با صدا، **Voice only** را روشن کنید.

## Typing and customization

- Eleven bundled typing layouts, independent of the speech languages, including Persian, Arabic, QWERTY, AZERTY and QWERTZ; staggered keys, shift/caps, optional number row, symbols, emoji and repeat delete.
- Globe switches typing language; hold Space for the in-keyboard layout chooser; hold the globe for Android's system keyboard picker. Voice-only mode includes delete, space, comma, full stop, enter and cursor arrows. Hold comma for emoji or the Persian period key for نیم‌فاصله.
- Tools: cursor arrows, select all, cut/copy/paste and undo/redo when the current editor supports them. The clipboard is not monitored in the background.
- System/light/dark appearance, key height and haptic feedback.
- 38 downloadable packs contain 94 distinct language/script/dialect codes. Several packs support multiple codes. Select one language for the quickest first draft. Select multiple languages to identify and switch on sustained speech, entirely offline. TinyLID uses 2.4-second windows every 0.4 seconds; two matching votes switch the single active decoder. An isolated borrowed word may stay in the surrounding language. Indistinguishable spoken variants must be used one at a time. Never assume every listed code has a distinct detection class. Each file is verified against pinned compressed AND decompressed SHA-256 digests and sizes before use.

## Privacy and troubleshooting

- The manifest requests **microphone** and **internet**. Audio and temporary text remain in memory. There is no server speech provider, analytics, account, update installer or background audio recording. The only network feature is your explicitly requested recognizer, VAD and language detector downloads. No transcription runs on a server. Select **Manage model files** to inspect size, verify/repair or remove a file; shared required files warn before removal.
- Protected fields disable dictation; changing editors, hiding the keyboard or cancelling stops capture. No microphone audio or transcript is logged. Enable **Advanced → Developer mode** if needed to collect **local signal measurements only**: input source/rate, duration, signal level and event count.
- In single-language mode, very quiet audio with no streaming result may get one bounded, locally amplified second pass. True silence and utterances longer than the recovery window are not replayed. Failure messages distinguish missing input, muted input, low level, missing model, unsupported language and an editor refusing insertion.
- If a downloaded pack gives no words, first verify **Speech languages**, test in the built-in field, check the device's global microphone access, then under **Developer mode** try **Use alternate microphone source** and repeat. Share only the diagnostic summary if needed, not private recordings.
- This is a development build. Keep Play Protect enabled; do not override a harmful-app block. A source build or matching signature alone does not establish safety.

See [measured language-switch results and limits](docs/VALIDATION-v03.md), [typing layouts](docs/TYPING-LAYOUTS.md) and [the v0.3 design study](docs/design/language-first-v03.svg).

## Build and tests

Linux x86_64 prerequisites: Bash, Python 3, Git, curl, unzip, zip, tar and a host C/C++ toolchain. No Android Studio required.

- `scripts/setup-android.sh`: installs verified build tools privately under .deps (JDK17, SDK 34, Build Tools 34.0.0, NDK r29 and Rust 1.101.0).
- `scripts/build.sh`: restores 25 pinned TinyASR source files by digest, builds native ARM64 and x86_64 libraries, verifies 16 KiB ELF alignment, builds and signs the test APK. The development key stays outside Git. Updates require the matching signing certificate; do not use a development key for Play publication.
- `scripts/test.sh`: host typing logic, model planner, layout and catalog/manifest tests.
- `scripts/test-routing.sh`: deterministic router checks using the same router class as the microphone. `scripts/benchmark-routing.py` compares fixed and automatic recognition on hash-pinned public speech without adding audio or models to Git.
- `scripts/test-stream.sh MODEL.tzf VAD.onnx AUDIO.pcm [language [expectedWord]]`: production JNI and transcript classes with public prerecorded 16 kHz PCM16 mono. This tests early drafts, final replay, silence, invalid-language rejection, composing updates and rate conversion. See [validation](docs/VALIDATION-v02.md) for what actually ran.
- [Design concept](docs/concept/input-v02.svg). Only the functionality described here is implemented: no swipe typing, learned predictions or Gboard feature-parity claim.

TinyASR [pinned source](https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84) is Apache-2.0; its license is bundled. Downloadable models are not redistributed in the APK. [Model card](https://huggingface.co/TelegramMessenger/TinyASR) · [Silero VAD](https://github.com/snakers4/silero-vad).
