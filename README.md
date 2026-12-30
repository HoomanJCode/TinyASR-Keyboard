# TinyASR Keyboard

**Offline voice typing for Android.** An independent keyboard with a standard text layout and a voice-only pad. After downloading a language pack, no connection or API key is needed to dictate. Speech recognition uses only TinyASR on your device. This project is not affiliated with Google, Gboard or Telegram.

## Start here (Android 10+)

1. Open **TinyASR Keyboard**. Enable it in Android's list of keyboards, then use **Active keyboard** to select it.
2. Allow the microphone. Choose **Voice language** and a **Model pack**. Download it once and wait for **Downloaded · ready offline**.
3. Tap the test field. Tap the microphone, wait until it says **Listening**, and speak. The active field shows a changing draft. Tap **Stop** to replace the draft with the final transcript. Only one dictation session writes to the editor at a time.
4. For microphone-only use, turn on **Keyboard → Voice only** or open the keyboard toolbar's tools. The voice pad has a dedicated stop/cancel and a way back to text or to the system keyboard picker.

برای فارسی، **Voice language → Persian (fa)** را انتخاب و بسته را دانلود کنید. زبان گفتار با چیدمان تایپ جداست. در کادر آزمایش میکروفون را لمس کنید، بعد از ظاهر شدن **Listening** بگویید «امروز هوا خوب است». متن در همان کادر تغییر می‌کند؛ با دکمهٔ توقف نهایی می‌شود. برای تایپ فقط با صدا، **Voice only** را روشن کنید.

## Typing and customization

- English QWERTY and Persian letter layouts, staggered keys, shift/caps, optional number row, symbols, emoji and repeat delete.
- Globe switches typing language; hold globe or space for Android's keyboard picker. Hold comma for emoji or the Persian period key for نیم‌فاصله.
- Tools: cursor arrows, select all, cut/copy/paste and undo/redo when the current editor supports them. The clipboard is not monitored in the background.
- System/light/dark appearance, key height and haptic feedback.
- 38 downloadable packs contain 94 distinct language/script/dialect codes. Several packs support multiple codes. Select one voice language per recording; no automatic mid-utterance switching. Each file is verified against pinned compressed AND decompressed SHA-256 digests and sizes before use.

## Privacy and troubleshooting

- The manifest requests **microphone** and **internet**. Audio and temporary text remain in memory. There is no server speech provider, analytics, account, update installer or background audio recording. The only network feature is downloading selected model/VAD files.
- Protected fields disable dictation; changing editors, hiding the keyboard or cancelling stops capture. No microphone audio or transcript is logged. Settings can show **local signal measurements only**: input source/rate, duration, signal level and event count.
- Very quiet audio with no streaming result may get one bounded, locally amplified second pass. True silence and utterances longer than the recovery window are not replayed. Failure messages distinguish missing input, muted input, low level, missing model, unsupported language and an editor refusing insertion.
- If a downloaded pack gives no words, first verify **Voice language**, test in the built-in field, check the device's global microphone access, then try **Use alternate microphone source** and repeat. Share only the diagnostic summary if needed, not private recordings.
- This is a development build. Keep Play Protect enabled; do not override a harmful-app block. A source build or matching signature alone does not establish safety.

## Build and tests

Linux x86_64 prerequisites: Bash, Python 3, Git, curl, unzip, zip, tar and a host C/C++ toolchain. No Android Studio required.

- `scripts/setup-android.sh`: installs verified build tools privately under .deps (JDK17, SDK 34, Build Tools 34.0.0, NDK r29 and Rust 1.101.0).
- `scripts/build.sh`: restores 25 pinned TinyASR source files by digest, builds native ARM64 and x86_64 libraries, verifies 16 KiB ELF alignment, builds and signs the test APK. The development key stays outside Git. Updates require the matching signing certificate; do not use a development key for Play publication.
- `scripts/test.sh`: host typing logic plus catalog/manifest tests.
- `scripts/test-stream.sh MODEL.tzf VAD.onnx AUDIO.pcm [language [expectedWord]]`: production JNI and transcript classes with public prerecorded 16 kHz PCM16 mono. This tests early drafts, final replay, silence, invalid-language rejection, composing updates and rate conversion. See [validation](docs/VALIDATION-v02.md) for what actually ran.
- [Design concept](docs/concept/input-v02.svg). Only the functionality described here is implemented: no swipe typing, learned predictions or Gboard feature-parity claim.

TinyASR [pinned source](https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84) is Apache-2.0; its license is bundled. Downloadable models are not redistributed in the APK. [Model card](https://huggingface.co/TelegramMessenger/TinyASR) · [Silero VAD](https://github.com/snakers4/silero-vad).
