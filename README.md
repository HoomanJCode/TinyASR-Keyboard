# TinyASR Keyboard · 0.9.2

**Offline voice typing for Android 10 and later.** Tap a text field to open the voice pad. Only a tap on the microphone starts recording. Switch to letters and back without leaving the editor.

See the [0.9.2 Cloud checks and screenshots](docs/VALIDATION-v092.md), the [manual keyboard and settings study](docs/design/manual-v09.md) for layout targets and the [Android view checklist](tests/views/README.md) for verification. The [0.8.0 report](docs/VALIDATION-v08.md) covers the earlier Termux integration.

## Install or update

The 0.9.2 build targets ARM64 and x86_64 devices and uses version code 11. After verifying the signature and build, open **TinyASR-Keyboard-v0.9.2.apk** on Android. Local builds go under `build/`. Speech models are separate.

- **Updating an existing installation** — first verify the development signing certificate matches the installed build. A fresh Cloud builder without the original test key creates a different development signer. Android cannot install that build over the previous one. Keep the existing installation and app data so Android can retain downloaded files, layouts and preferences. If Android reports a signature conflict, stop and check the file and signer. Uninstalling or clearing storage removes the local packs. Keep Play Protect enabled.
- **First launch** — open the app icon to see **Keyboard setup**. The four steps show your current progress, including any settings and files you already have. Tap **Enable keyboard** and enable TinyASR in Android’s list. Return, tap **Active keyboard** and choose TinyASR. Tap **Allow microphone** if needed.
- **Prepare speech** — on the same screen, open **Speech languages**, choose one or more and tap **Save**. Check the download size and tap **Download missing files**. Once ready, tap **Try your keyboard** and speak after tapping the microphone. **Finish later** skips setup. You can reopen **Keyboard setup** from the top of settings.
- **Battery optimization is optional.** If downloads stall while the phone is idle, tap **Battery optimization · Optional** to open [Android’s battery settings](https://developer.android.com/training/monitoring-device-state/doze-standby). You can leave the default in place or find TinyASR Keyboard in the list and exempt it. This may use more battery. The row hides when Android reports an exemption. Android can still reclaim memory. Hiding the keyboard ends recording.

## Quick start

These steps apply to ordinary text fields. The Termux terminal always requires a separate review and insertion step.

1. **Speak.** Place the cursor without selecting text. Tap the far-right microphone on either view. Start speaking when the waveform appears. The focused app shows and corrects words as you speak.
2. **Stop or Enter.** Tap the red square in the microphone position to stop and finalize the text. Stop never sends it. To finish **and** use the app’s Enter action, tap the far-right Enter key while speaking. This may send a message. The keyboard waits for the final correction and a successful commit to the same field first. Empty audio, cancellation and an uncertain commit suppress the action. At two minutes, recording stops automatically without an editor action.
3. **Restart or switch views.** Tap the microphone again for a new phrase. One new recording can start while the previous result finishes. Use the keyboard key just left of Enter for letters, or **123** beside it for the number pad. Tap the wave beside Space to return. You can switch these views during recording. Finish before other manual edits or switching input methods.
4. **Show key outlines.** Tap the grid at the left, then **Theme → Key borders · Off → Done**. Tap **Key borders · On** to turn them off again. Or open **TinyASR Keyboard → Theme → Key borders** to preview the change. The switch applies to both views in light and dark themes and starts off. Version 0.5 did not include it.

**Prefer to review first?** Turn off **Settings → Voice typing → Live typing**. Only the keyboard shows the draft until **Stop** inserts the result. Hold Stop to discard a private draft. In the default live mode the app may already have saved intermediate text. Hiding the keyboard, switching fields or locking the screen interrupts dictation and any text already visible can remain. If the app changes the draft, moves the cursor or cannot confirm ownership, dictation stops. For limited composing support, try review mode.

## Termux voice typing

**Off by default.** Use this only at a normal, visible line prompt you understand. The keyboard cannot tell when a shell is asking for a password or has switched to an interactive program. Even one printable character can trigger an action. Avoid passwords, secrets, raw input, interactive confirmations and programs that act on keystrokes. Release Ctrl, Alt and other modifiers first.

1. In **TinyASR Keyboard → Voice typing**, turn on **Termux voice typing**. Return to the official Termux app (`com.termux`). No Termux setting changes are needed.
2. Check the active terminal session and prompt. Tap the microphone and speak. The corrected preview stays in the keyboard regardless of **Live typing**. Switch views without interrupting capture. Enter stays disabled during terminal dictation.
3. Tap **Stop** to review. The final words may differ from the preview. Scroll to check the entire line, including punctuation and shell syntax. **×** discards the draft.
4. Confirm that the same prompt is still active. Tap **Insert** once to send the displayed text as one line. TinyASR sends no Enter. At a normal shell prompt, check the resulting line before manually pressing Enter. If delivery is uncertain, inspect the terminal before doing anything else.

The terminal can change sessions or prompt state without notifying Android. See [supported input types and limits of the host simulation](docs/VALIDATION-v08.md#supported-input).

## راهنمای سریع

با اولین اجرای برنامه، صفحهٔ **Keyboard setup** وضعیت فعال‌سازی، انتخاب صفحه‌کلید، دسترسی میکروفون و فایل‌های زبان را نشان می‌دهد. با **Finish later** می‌توانید بعداً از تنظیمات به همین صفحه برگردید. گزینهٔ **Battery optimization** اختیاری است. اگر دانلود در زمان بیکاری گوشی متوقف می‌شود، از این بخش تنظیمات باتری اندروید را باز کنید. پس از معاف کردن برنامه از بهینه‌سازی، این گزینه پنهان می‌شود. ضبط فقط وقتی صفحه‌کلید باز است انجام می‌شود.

برای فارسی، در **Languages → Speech languages** گزینهٔ **Persian (fa)** را انتخاب کنید، **Save** را بزنید و فایل‌های لازم را با **Download missing files** بگیرید. با باز کردن صفحه‌کلید، اول پنل صوتی را می‌بینید. ضبط فقط با زدن میکروفون سمت راست شروع می‌شود. متن هم‌زمان در برنامه نوشته و اصلاح می‌شود. مربع قرمز ضبط را متوقف و متن را نهایی می‌کند، بدون ارسال پیام. اگر در حین ضبط **Enter** را بزنید، پس از ثبت متن نهایی، عمل کادر مانند ارسال پیام یا رفتن به خط بعد انجام می‌شود.

برای تایپ، دکمهٔ صفحه‌کلید کنار **Enter** را بزنید. دکمهٔ **۱۲۳** صفحهٔ اعداد را باز می‌کند. با دکمهٔ موج کنار فاصله به پنل صوتی برگردید. جابه‌جایی ضبط را متوقف نمی‌کند. برای ویرایش دستی اول مربع قرمز را بزنید. نگه داشتن فاصله فهرست صفحه‌کلیدهای اندروید را باز می‌کند. اگر می‌خواهید متن تا زمان تأیید فقط در پنل بماند، **Voice typing → Live typing** را خاموش کنید. در این حالت نگه داشتن دکمهٔ توقف پیش‌نویس را کنار می‌گذارد.

در چیدمان فارسی، «چ» و «ژ» در انتهای ردیف سوم کنار کلید حذف هستند. برای همزه، «ا» را نگه دارید. برای نیم‌فاصله، نقطه را نگه دارید.

برای کادر دور کلیدها، در برنامه به بخش **Theme** بروید و **Key borders** را روشن کنید. از منوی چهارخانهٔ صفحه‌کلید هم به **Theme** دسترسی دارید. نسخهٔ ۰٫۵ این گزینه را نداشت.

**ترموکس** — گزینهٔ **Termux voice typing** در بخش **Voice typing** به‌طور پیش‌فرض خاموش است. پس از روشن کردن آن، میکروفون را بزنید. متن فقط در صفحه‌کلید نمایش داده می‌شود. برای بازبینی متن نهایی مربع قرمز را بزنید. بعد از بررسی متن و اطمینان از اینکه هنوز در همان خط فرمان هستید، **Insert** را بزنید. متن در یک خط وارد می‌شود و صفحه‌کلید Enter نمی‌زند. ضربدر پیش‌نویس را حذف می‌کند. صفحه‌کلید نمی‌تواند درخواست رمز مخفی را تشخیص دهد. برای رمز، اطلاعات حساس یا برنامه‌های تعاملی استفاده نکنید. حتی یک حرف ممکن است عملی را اجرا کند.

## Speech languages and model files

Tap the small pill beside the microphone to cycle **EN → FA → EN+FA Auto**. For other sets the chip cycles through the selected codes alphabetically, then Auto. Larger sets and long pairs show **Auto · count**. Hold the chip or choose **Tools → Speech** to manage languages. With one language selected, a tap opens the list. Saving a changed multilingual selection resets speech to Auto.

- **Single language** uses one recognizer and a shared voice activity detection file. Selecting several languages also requires a shared language detector for Auto. Changing the typing layout follows an installed, selected voice when there is an unambiguous match. An unavailable match leaves the current voice in place. If you explicitly select a missing voice, tapping the mic opens **Languages** once microphone permission is granted.
- **Auto** keeps all selected speech languages active across typing layout changes. TinyLID uses 2.4-second windows every 0.4 seconds. Two matching votes switch the single active decoder. An isolated borrowed word may stay in the surrounding script. The [word experiment](docs/WORD-PROBE-v04.md) remains outside the app.
- Choose your speech mode before starting. While recording, the dictation controls replace the entire shortcuts row. Each take gets a fresh recognition session. When possible, one set of model weights stays in RAM for up to 30 seconds between takes in the same visible editor. Hiding, changing fields or settings, memory pressure and errors can release it sooner. Android can reclaim the process.

**Languages → Manage model files** lists installed and missing files. Select a file to see its languages and sizes. Use **Verify / repair** to check an installed file or **Download** for a missing one. **Remove** asks for confirmation, including a warning for a required file. Removing a shared pack affects every language using it. Cancelling a download keeps completed files. The catalog covers 38 packs and 94 language, script or dialect codes. Some spoken variants can only be selected separately. Each download is checked against pinned sizes and SHA-256 values before and after decompression.

## Typing and customization

- Number, phone, date and time fields start on a dedicated keypad. Signed and decimal flags control extra keys. The decimal separator follows the editor or device locale, with a period fallback. PIN fields stay on a digits-only pad with cursor, Delete and Enter controls. The app handles password masking.
- **Preferences → Number pad shortcut** controls the optional **123** key and the typing keyboard’s **?123** hold shortcut. It starts on and never disables numeric field routing. **Theme** and **Preferences** show a live, non-interactive sample of the active layout, key height, borders, digits and voice controls.
- A recent clipboard item can replace the shortcuts beside the microphone for up to one minute. Tap it to paste or tap **×** to dismiss. Short plain phrases can show a snippet. Sensitive items, numbers and single tokens use a generic label. To enter a verification code, copy it yourself, check the field and tap Paste. TinyASR has no SMS reader or direct SMS suggestions. Image paste requires a compatible editor and a readable content URI. Disable **Clipboard actions** to turn off these suggestions and the manual clipboard tools.

- Tap **Space** to insert one space. Slide left or right on the typing keyboard’s spacebar to move the cursor. Hold **Space** to open Android’s keyboard picker directly. Finish first, or discard a review draft. **Tools → System** also opens Android’s picker.
- Choose **Languages → Typing layouts** to set the list. Tap the globe to cycle TinyASR [typing layouts](docs/TYPING-LAYOUTS.md), including Persian and Arabic. Choose **Tools → Layouts** to select one by name. Holding the globe also opens Android’s picker. Hold comma for emoji and Persian period for نیم‌فاصله. Use **?123** for numbers and symbols, then **ABC** to return.
- In English, the side gaps beside A and L belong to those keys. In Persian, **چ** and **ژ** have their own keys before Delete. Hold **ا** for hamza.
- In English and Persian, hold a letter with a small number to type that digit. When a letter also has variants, choose the digit or variant from the alternate row. **Preferences → Number row** replaces the hints with a separate row.
- Tap the grid for tools. Hold a tile and drag it over a top shortcut to pin it, or drag one shortcut over another to swap them. Screen readers have pin actions. The Back arrow closes the tray. Narrow keyboards fit fewer pins.
- **Clipboard** opens action cards. Tap **Paste** to ask the editor to paste, or use **Copy** or **Cut** on a selection. Turn off **Settings → Clipboard → Clipboard actions** to disable all three across the keyboard. **Text editing** offers arrows, select all, cut, copy, paste, undo and redo. Editors decide which actions they support. The keyboard keeps no clipboard history.
- **Tools → Theme** offers System, Light and Dark. Turn on **Key borders** there or under **Settings → Theme** for individual outlines on typing and voice pad keys. Borders are off by default. **One-handed** cycles left, right and full width. **Resize** adjusts key height. Tap the height value to reset. **Preferences** also offers key height and touch feedback.

## Optional on-device AI · experimental work branch

Open **Settings → On-device AI**. Writing, next-word suggestions and keeping weights in memory all start off. Pick one model, review its terms, tap **Download** and confirm. Choosing a model or enabling a feature never triggers a transfer. The app shows progress, cancellation, verification, repair and removal. A successful installation replaces the other AI model. Leave enough temporary storage for both files when switching.

| Instruction model | GGUF download | Terms |
| --- | ---: | --- |
| [Qwen3 0.6B](https://huggingface.co/Qwen/Qwen3-0.6B) · [Unsloth Q4_K_M](https://huggingface.co/unsloth/Qwen3-0.6B-GGUF) | 396,705,472 bytes | [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| [Gemma 3 270M IT](https://huggingface.co/google/gemma-3-270m-it) · [ggml-org Q8_0](https://huggingface.co/ggml-org/gemma-3-270m-it-GGUF) | 291,545,600 bytes | [Gemma Terms](https://gemma.ai/resources/terms/) and [use restrictions](https://gemma.ai/resources/prohibited_use_policy/) |

- Turn on **Next-word suggestions** to see up to three suggestions in place of pins after a space on the letter keyboard. Tap a word to insert it. No result or a slow model leaves normal typing available. Recent paste prompts take priority.
- **Persian dictionary aid** starts off. It needs an installed, selected AI model, Next-word suggestions and the Persian typing layout. After a Persian word and space, up to two suggestions marked **واژه‌نامه** can appear first, followed by distinct model words. The total stays at three or fewer. The bundled 242,615-byte [Leipzig word-pair table](app/src/main/assets/Persian-NOTICE.txt) needs no extra download and learns nothing from typing. It helped formal phrases in [held-out checks](docs/PERSIAN.md), with little help for everyday chat.
- Turn on **Writing tools** and choose **Tools → Writing**. Select up to 192 UTF-16 units, or use the current line before the cursor within the same limit. Check the source, then choose Continue, Correct, Concise, Formal or translation into English or Spanish. Check names, numbers, times and meaning. **Insert** appends a continuation. **Replace** changes the displayed passage. **Cancel** leaves the editor alone. Use **Undo** immediately while the editor still matches. Neither action sends text. Some editors cannot provide a reliable snapshot or support undo.
- Both models can produce errors or return nothing. Persian prediction and editing were weak in [cloud tests](docs/LOCAL-WRITING.md). Translation into Persian is omitted after failed tests. For these small fixtures Gemma scored better on next words and used less memory. Results on a phone will vary.
- Inference stays on the device. AI reads eligible editor text only. It never uses SMS, clipboard APIs, logs, saved histories or remote inference. Passwords, PINs, numeric fields, private-learning opt-outs and the Termux terminal are excluded. The app receiving a confirmed edit may store it.
- **Keep model in memory** retains weights after use while the keyboard stays visible. It can cost hundreds of MiB. Low-memory devices may be unable to run either model. Turning it off trades slower starts for earlier release. Voice capture cancels AI. A new field, dismissal, model change or memory pressure releases the cache.

## Privacy and troubleshooting

- The manifest requests **microphone** and **internet**. The keyboard processes audio and drafts in memory. With Live typing on, the focused app receives revisions. There is no server speech provider, analytics, account, update installer or background audio recording. The app downloads only requested speech, detector and optional AI files. Explicit model card and terms links open a browser. No transcription runs on a server. The app hosting the editor controls how it handles text it receives.
- Android password fields and editors requesting no personalized learning disable dictation and clipboard actions. Clipboard actions stay blocked in the Termux terminal even with voice enabled. Only a visible, listening keyboard requests that the screen stay on. Stopping clears that request. TinyASR logs no microphone audio or transcript. A terminal or its programs may keep their own input history. Enable **About → Developer mode** if needed to collect **local signal measurements** covering input source, rate, duration, levels and event counts.
- In single-language mode, very quiet audio with no streaming result may get one bounded, locally amplified second pass. True silence and utterances longer than the recovery window are not replayed. Failure messages distinguish missing input, muted input, low level, missing model, unsupported language and an editor refusing insertion.
- If a downloaded pack gives no words, first verify **Languages → Speech languages**, test in the built-in field, check the device's global microphone access, then under **Developer mode** try **Use alternate microphone source** and repeat. Share only the diagnostic summary if needed, not private recordings.
- Recognition can vary on repeated audio. Very quiet speech and short language switches can be wrong. Check the final text before sending.

See [architecture and privacy boundaries](docs/DESIGN.md), the [placement study](docs/design/voice-first-v07.md), [v0.8 validation](docs/VALIDATION-v08.md), [sustained switching measurements](docs/VALIDATION-v03.md) and [typing layouts](docs/TYPING-LAYOUTS.md).

## Build and tests

Linux x86_64 builds use Bash, Python 3, Git, curl, unzip, zip, tar, a host C/C++ toolchain, CMake and Ninja. Audio and view tests also use ffmpeg and Maven. No Android Studio required.

- `scripts/setup-android.sh`: installs verified build tools privately under .deps (JDK17, SDK 34, Build Tools 34.0.0, NDK r29 and Rust 1.101.0).
- `scripts/build-language.sh` compiles the MIT-licensed llama.cpp CPU runtime from a checksum-pinned b7300 archive with no model downloads. The [local writing report](docs/LOCAL-WRITING.md) explains the separate AI tests.
- `scripts/build.sh`: restores 25 pinned TinyASR source files by digest, builds native ARM64 and x86_64 libraries, verifies 16 KiB ELF alignment, builds and signs `build/TinyASR-Keyboard-v0.9.2.apk` (version code 11). The development key stays outside Git. Updates require the matching signing certificate. Keep development keys out of Play releases.
- `scripts/test.sh`: host typing logic, model planner, layout and catalog/manifest tests.
- `scripts/test-routing.sh`: deterministic router checks using the same router class as the microphone. With public replay fixtures prepared, `scripts/test-routing.sh .deps/smoke` exercises changes during live drafts. `scripts/benchmark-routing.py` compares fixed and automatic recognition on hash-pinned public speech without adding audio or models to Git.
- `scripts/test-stream.sh MODEL.tzf VAD.onnx AUDIO.pcm [language [expectedWord]]`: production JNI and transcript classes with public prerecorded 16 kHz PCM16 mono. This tests early drafts, final replay, silence, invalid-language rejection, composing updates and rate conversion. See the [0.8.0 report](docs/VALIDATION-v08.md) for previous results.
- `scripts/test-routing.sh --pause .deps/smoke` retains the historical decoder interruption benchmark on four public clips. The keyboard has no Pause control. `scripts/test-views.sh` exercises the real IME views and host JNI using Robolectric. See the [view checklist](tests/views/README.md) for the memory-only fixture reader and checks.

TinyASR [pinned source](https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84) is Apache-2.0. Its license is bundled. Downloadable models are not redistributed in the APK. [Model card](https://huggingface.co/TelegramMessenger/TinyASR) · [Silero VAD](https://github.com/snakers4/silero-vad).
