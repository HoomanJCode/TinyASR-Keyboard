# User guide

## Set up speech

On first launch, follow **Keyboard setup**. Enable TinyASR in Android’s input method settings, choose it as the active keyboard, and grant microphone permission when requested. Open **Speech languages**, select one or more languages, save, then review the file sizes and confirm **Download missing files**. Each transfer is checked against its pinned size and digest. Speech files are also checked before use. Under **Languages → Manage model files**, open an installed file to Repair or Remove it. Repair asks before re-downloading. Removing a shared component can make several speech languages unavailable until it is downloaded again.

The catalog contains 38 speech packs and 94 language, script or dialect codes. The available set and model size vary by selection. Selecting a language does not download it. A missing selected pack is reported when you tap the microphone.

## Dictate and type

The voice pad opens by default. Use **Preferences → Open on Keyboard** to start on letters. Neither choice starts recording. Tap the microphone to record. Stop finalizes text without calling the editor’s Send action. Enter while recording finalizes and then may call the editor’s configured action. Check the editor before using Enter.

With **Voice typing → Live typing** on, revisions are sent to the focused editor during dictation. Turn it off to keep the draft in the keyboard until Stop. Hold Stop to discard. Hiding the keyboard, locking the screen or switching editors interrupts a take. Text already delivered in live mode can remain in the editor.

On the voice row, Delete sits between the period and 123. **Preferences → Left-handed voice row** reverses just this row. **Keep ?123 open** is on by default. Tap ABC to return to letters. With the setting off, Space also returns to letters.

Swipe sideways in Tools or tap the page dots. Hold a tile and drag it to a toolbar position to pin it. Use the keyboard key beside Enter to switch to letters. The wave key returns to the voice pad. Switching views does not stop recording. The 123 key opens the number pad. Numeric and PIN fields route to dedicated pads. Swipe the spacebar to move the cursor. Hold it to open Android’s keyboard picker. Hold the globe for the picker or use **Tools → System**.

Use **Languages → Typing layouts** to choose layouts. Available layouts are defined in `TypingLayouts.java`; the language catalog is separate from the speech packs. Persian has چ and ژ beside Delete, a held ا for hamza, and a held period for نیم‌فاصله. Arabic and Persian remain separate layouts. See [layout details](TYPING-LAYOUTS.md).

## Speech language modes

The speech chip cycles through the selected languages and Auto. Auto recognizes among the selected language packs and uses the shared language detector. A single selected language uses its recognizer directly. Code switching can lag or miss short borrowed words. Results also depend on the microphone, room noise and device. Check the final text.

Downloaded speech models are app-private. They are not included in the APK. The recognizer runs on the device. It is not a cloud speech service.

## Optional writing tools

**Settings → On-device AI** lists the two optional writing models. Select one, tap Download, and confirm its terms to start the transfer. The screen shows exact bytes, transfer progress and the result of the automatic integrity check. **Repair** asks before re-downloading. **Remove** deletes the local file. Only one selected AI model is kept.

### Typing assistance

Open **Settings → On-device AI** to choose which typing aids you want. Each starts off.

- **Word suggestions** shows up to three candidates on the typing page. Local completions and common letter swaps appear while you type. A verified local model can fill an empty slot with a completion or suggest next words after Space. Tap a candidate to complete the current word or insert the next one. Some contexts have fewer candidates or none.
- **Word autocorrection** fixes clear letter swaps when you press Space. **Adjacent key correction** can correct an edge tap when the actual neighboring key and current prefix support one common word. Most taps stay literal. Backspace immediately after a correction restores what you typed or the key you tapped.
- **Persian dictionary aid** adds bundled word pairs labeled **واژه‌نامه** after Space on the Persian layout. It works with Word suggestions even while the model is missing, closing, or too large for available memory.

The local word lists cover the eleven built-in letter layouts. Coverage is limited for rare terms, names, and mixed-language input. Model suggestions and writing quality vary by language. The keyboard does not learn from your typing and excludes private fields and Termux from typing assistance. See the [evaluation and model limits](TYPING-CANDIDATES.md).

### Writing tools

Tools → Writing offers continuation, spelling and grammar correction, concise and formal rewrites, and translation into English or Spanish. Select text or use an eligible short line before the cursor. Review the proposal. Use Replace or Insert to apply, or Cancel to leave the field unchanged. Undo is available while the editor snapshot still matches. These models may change meaning, names or numbers. Translation into Persian is disabled after poor evaluation results. Persian correction and casual next-word suggestions remain limited.

AI inference reads eligible editor text only while the feature is active. It does not access SMS or clipboard APIs, save prompts, or send text to a service. It is excluded from password, PIN, numeric, private-learning and Termux fields. The focused editor receives a change only after you tap to apply it and may store the inserted text itself.

Keeping weights in memory can use hundreds of megabytes. It is off by default. Low-memory devices may not run these models. Voice capture cancels AI work and uses the shared decoder worker. New fields, keyboard dismissal, model changes and memory pressure release weights. A model load or cancellation may still take time. See [host measurements and known limits](LOCAL-WRITING.md).

## Termux

Termux voice typing is off by default. It is intended only for a visible, ordinary line prompt that you understand. The keyboard cannot detect a hidden password prompt or interactive program. A printable character may cause an action. Do not use it for passwords, secrets, raw input or interactive confirmation.

Enable **Voice typing → Termux voice typing**. Check the active session and prompt before recording. Stop to review the final line. Check the entire line and confirm that the same prompt is active. Tap Insert to send one line. TinyASR does not press Enter. If insertion status is uncertain, inspect the terminal before acting again. See [the supported terminal input description](VALIDATION-v08.md#supported-input).

## Clipboard and privacy

A recent text copy can show a one-line preview for one minute. Tap it to paste or use × to dismiss. Switching from Voice to typing clears the ordinary preview. Sensitive clips, likely codes, card numbers and password fields show four dots. Android does not expose other keyboards’ history.

**Tools → Clipboard** offers optional recent history. When enabled, the keyboard remembers up to four short single-line text copies made while it is visible and idle in eligible fields. They stay in memory for up to three minutes. Use × beside a saved entry to remove it, or **Clear** to remove all saved entries. This leaves Android’s current copy alone. **Settings → Clipboard** can disable history or all clipboard actions. Unmarked secrets cannot always be recognized. Leave history off when working with confidential material.

Number and phone fields can show an earlier compatible saved number when the latest copy is unsuitable. Formatting is preserved. Images require an app that accepts the image type. Current text uses the app’s own Paste action once. An app may reject characters, trim a grouped number or fill just the first box of a code. Use the app’s own autofill or enter the rest manually. The keyboard never advances through OTP fields or submits a code. It does not read SMS.

Android password fields and editors that request no personalized learning disable dictation. In password fields the masked chip can ask the active editor to paste after you tap it. The keyboard does not read the clipboard payload in those fields. The keyboard requests microphone and internet permissions. Internet is used for downloads you request. Audio and drafts are processed locally. Developer mode can retain local signal measurements, but not audio or transcripts.

## Troubleshooting

If a language yields no words, verify that its speech files are installed, test in the built-in field, and check Android’s global microphone access. Developer mode has a local signal summary and an alternate microphone option. Share only a summary, never a private recording or transcript.

A battery optimization exemption is optional. Android may stop transfers while idle, and it can reclaim memory even when the keyboard is open. Removing a required speech file disables its language until reinstalled. A development APK signed with a different key cannot update an existing installation. Avoid uninstalling if you need to retain downloaded packs and settings.

See [privacy architecture](DESIGN.md), [validation reports](VALIDATION-v092.md), and [language-model evaluation](PERSIAN.md).
