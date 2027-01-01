# User guide

## Set up speech

A clean installation starts with English alone for typing and speech. Add languages separately under **Languages → Typing layouts** and **Languages → Speech languages**. Updates preserve existing choices and downloaded models.

On first launch, follow **Keyboard setup**. Enable TinyASR in Android’s input method settings, choose it as the active keyboard, and grant microphone permission when requested. Open **Speech languages**, select one or more languages, save, then review the file sizes and confirm **Download missing files**. Each transfer is checked against its pinned size and digest. Speech files are also checked before use. Under **Languages → Manage model files**, open an installed file to Repair or Remove it. Repair asks before re-downloading. Removing a shared component can make several speech languages unavailable until it is downloaded again.

The catalog contains 38 speech packs and 94 language, script or dialect codes. The available set and model size vary by selection. Selecting a language does not download it. A missing manual language requires a download. Auto can continue on available languages.

## Download progress and recovery

Confirmed speech and writing downloads continue when you close Settings. On Android 13 and later, allow notifications to see progress outside the app. If you decline, use Settings to check progress. Tap **Pause** in the notification or **Pause download** in Settings. Return to the original page and tap **Resume download**. Cancel keeps partial bytes for a later request. The service retries temporary network failures. A server that ignores byte ranges may require a restart. Android can still suspend or stop the app. After a force-stop, reopen Settings and resume manually.

Installed files remain available until replacements pass size and checksum checks. A partial file cannot become active. Switching writing models keeps both downloads on disk. Use **Remove** only when you want to delete a file.

## Dictate and type

Android’s keyboard picker offers two entries. **TinyASR Keyboard** opens letters and **TinyASR Voice Typing** opens the voice panel. They share settings and downloads. Upgrading retains the original Keyboard component, which now starts on letters. Enable Voice Typing separately in Android and select it to start on voice. Neither choice starts recording. Tap the microphone to record. A key pressed during ordinary dictation first stops recording and finalizes the current text, then runs the key action. Stop only finalizes. Enter can invoke the editor’s configured Send or Next action after finalization. Check the field before using Enter.

With **Voice typing → Live typing** on, the keyboard commits short chunks continuously. It prefers a quiet gap after six seconds and finalizes a chunk by 20 seconds. Only the current chunk can change. Turn Live typing off for a preview kept in the keyboard until Stop. Hold Stop to discard that preview. Preview-only recording in ordinary editors and Voice Compose still have a two-minute limit. In Voice Compose, an editing key cancels the command. Termux always requires its separate Insert confirmation.

Hiding the keyboard, locking the screen or switching editors interrupts capture. Text already delivered can remain. If finalization takes too long, TinyASR uses the last available draft in the same field. If the editor rejects text, the keyboard stops and shows a message. Some apps enforce their own field length.

**Preferences → Keys → Keypress preview** shows a larger character above a touched key. It is on by default and stays hidden in password fields, editors that request no personalized learning, and Termux. Modifier keys and Space keep their normal touch feedback.

Choose **Theme → Typing layout** for Original, Spacious, or Compact. Choose **Key style** separately for Classic, Soft, Minimal, or High Contrast. Classic keeps the selected base theme. The English and Persian preview switches leave your typing language unchanged. Spacious and Compact change the typing rows and their touch targets. Voice and numeric key sizes stay separate.

Choose **Theme → Blue** for a light blue surface, white keys and a compact speech control. **Key borders** works with every theme. The speech globe changes recognition language. The globe beside the typing spacebar changes the typing layout.

On the voice panel, Delete sits above Enter. **Preferences → Left-handed voice panel** mirrors both shortcut rows. The letter keys keep their positions. **Keep ?123 open** is on by default. Tap ABC to return to letters. With the setting off, Space also returns to letters.

Drag sideways in Tools to move between pages. Release to settle the page, tap a dot or use accessibility scroll actions. Hold a tile and drag it to a toolbar position to pin it. Use the keyboard key beside Space for letters and the wave to return. **Preferences → Quick switch** hides or shows these keys. Tools still offers the other panel. Panel changes leave the Android keyboard selection alone. The 123 key opens the number pad. Numeric and PIN fields route to dedicated pads. Tap Space for one space. Swipe Space horizontally to move the cursor. Tap the typing globe to switch language. Hold it to open Android’s keyboard picker, or use **Tools → System**.

Use **Languages → Typing layouts** to choose layouts. Available layouts are defined in `TypingLayouts.java`; the language catalog is separate from the speech packs. Persian has چ and ژ beside Delete. Hold ا for a small alternate-character popup with آ first, plus hamza and other variants. Slide to a character and release, or hold, lift in place, and tap it. Slide away and release to cancel. Hold period for نیم‌فاصله. Arabic and Persian remain separate layouts. See [layout details](TYPING-LAYOUTS.md).

Under **Languages → Offline typing dictionaries**, check the dictionary for each layout. The layout picker automatically verifies the bundled or installed file before enabling a new language. English and Persian, the other ranked layouts, and Pinyin have bundled files. Afrikaans and Croatian can be downloaded. If any required file is unavailable, confirm its download to finish the selection. See the [typing dictionary catalog](TYPING-DICTIONARIES.md).

## Transcribe a local audio file

In a normal text field, open **Tools → Transcribe audio file** on the second page, or the third page on narrow layouts with Writing enabled. Choose one local audio document. Keep the progress panel open. Tap **Cancel** to stop. This uses your installed speech language and requires no microphone or storage permission. For the most predictable input, use a mono or stereo 16-bit PCM WAV. Other decoders vary by device.

If the same editor and cursor can still be verified, the keyboard attempts one insertion. Otherwise place the cursor at the destination and choose **Tools → Review transcript** within five minutes. Choose **Insert**, **Copy** or **Clear**. Only Copy writes to Android's clipboard. Clear does not erase a copy already shared with the system. Closing or locking the app can interrupt processing. See [limits and device checks](AUDIO-FILES.md).

## Speech language modes

Tap the speech chip to cycle through the selected languages and Auto. With at least three selected, changing layouts can focus Auto on an installed pair. For example, changing from Persian to Arabic can switch EN+FA to EN+AR when all three are enabled and ready. Cycle back to Auto for all ready languages. The [routing rules](TYPING-LAYOUTS.md) describe missing downloads and regional matches. Auto recognizes among the selected language packs and uses the shared language detector. A single selected language uses its recognizer directly. Code switching can lag or miss short borrowed words. Results also depend on the microphone, room noise and device. Check the final text.

**Audio preprocessing** in Voice typing is independently off by default. Enable it before starting a take to reduce DC offset and very low rumble. No speech is trimmed by the filter. The actual benefit depends on the microphone and environment.

**Parallel speech recognition** is off by default under Voice typing. Its switch appears after the selected Persian and English speech files and any one extra selected voice are verified. If older speech files still need checking, use voice typing once in full Auto. Use Auto for parallel recognition. The extra recognition sessions use more CPU, memory and battery. Optionally, select a verified Gemma model in On-device AI to let the keyboard compare aligned English candidates inside Persian speech. With or without Gemma, a completed English or Persian alternate can fill an empty segment if it covered the same audio. When an alternate arrives late or cannot be aligned, the primary decoder supplies the transcript. Other base languages keep their primary transcript. If there is insufficient memory or CPU for the extra speech sessions, normal Auto continues. The previous speech glossary and acronym options no longer change dictation. Stored personal vocabulary and typing dictionaries are untouched.

Downloaded speech models are app-private. They are not included in the APK. The recognizer runs on the device. It is not a cloud speech service.

## Try your keyboard

Open **Settings → Try your keyboard**. Choose or enable TinyASR through Android, then tap **Open keyboard**. Enter sample text or tap **Use sample text**. Try the microphone, suggestions or Tools → Writing as you would in another app. **Clear** empties the field. TinyASR does not save the sample or learn word pairs from this field.

## Optional writing tools

**Settings → On-device AI** lists the two optional writing models. Select one, tap Download, and confirm its terms to start the transfer. The screen shows exact bytes, transfer progress and the result of the automatic integrity check. **Repair** asks before re-downloading. **Remove** deletes the local file. One writing model can be active at a time. Writing information shows the latest prediction and writing status for that model during this app session. File integrity, available memory and a usable model response are separate checks.

### Compose by voice

Enable **Writing tools**, place the cursor in an ordinary text field and tap **Compose** on the voice panel. Say a request such as “Please write a short message to thank my friend for helping me with my new project.” Tap Stop. Check the draft, then choose Insert or Cancel. Undo is available immediately after insertion. Compose keeps interim speech out of the editor and never sends a message. Use the ordinary microphone for literal dictation. A very short recording may yield no words. A model may also return an unusable draft.

### Typing assistance

Open **Settings → On-device AI** to choose which typing aids you want. Each starts off.

- **Word suggestions** shows up to ten ranked candidates on the typing page. Swipe the entire suggestion bar to see more. Contextual learned pairs and dictionary matches can appear first. A verified local model can fill an early available position while displayed candidates stay put. Tap a candidate to complete the current word or insert the next one. The keyboard adds a trailing space at the end of ordinary text. Some contexts have fewer candidates or none.
- **Word autocorrection** uses strong dictionary matches to fix a single missing, added, swapped or wrong letter when you end a word. **Adjacent key correction** uses nearby keys for possible mistaps, including earlier in the current word. An ASCII period can be part of an address, so the keyboard waits for Space or Enter before correcting across it. Most taps stay literal. Backspace immediately after a correction restores what you typed.
- The Persian layout uses its bundled word pairs after Space whenever Word suggestions are on. See **Writing information** for the dictionary credits.

Enable the optional **AI assist** under the applicable correction setting to let a ready local model review a Space correction or choose from a bounded set of plausible alternatives. The original stays in place if the request fails, times out or becomes stale. See the [strictness and AI guide](ADJACENT-KEY-SETTINGS.md).

Hold a learned suggestion and choose **Forget this word** to remove it from the learned entries for that typing language. The bundled dictionary stays available.

Under **Preferences → Backup and restore**, choose a local JSON file to save settings or restore a backup. Learned words are optional on export and readable in the exported file. Clipboard contents, model files and recognition diagnostics are excluded. Restore reviews the settings and learned entries before applying them. Merge keeps the larger existing or incoming count. **Replace matching counts** uses the backup count for matching rows. Both choices preserve entries missing from the file and skip new entries when the learned table is full.

**Preferences → Learn word pairs** is on by default. Up to 256 learned word pairs and corrections share the same app-private table. Turn it off to stop learning and using both. **Clear learned words** erases the table. An explicitly selected or manually corrected candidate can improve future local ranking. Leaving a suggestion untouched does not count as rejection. Displaying suggestions requires Word suggestions.

On Android 12 or later, select and rewrite a word or correct it with Backspace and letters. Press Space or move the cursor beyond the word to confirm the edit. When you type its prefix again, TinyASR can offer the corrected word. The editor must provide a usable local text window. TinyASR skips ambiguous edits, protected fields, the sample field and edits in fields where TinyASR recently pasted clipboard content.

A learned next word can appear as soon as you finish typing a known word, after Space or after punctuation. Learning excludes numeric input, passwords, recognized OTP and card fields, private-learning fields, Termux, paste and dictation. Apps can leave confidential fields unmarked. Disable learning before entering sensitive text in ordinary fields.

Bundled word lists cover 28 of 32 layouts. Rare names, mixed text and model output can be unreliable. Developer mode shows dictionary results in green, personal memory in blue, and model results in purple, with the source in the accessibility label. See the [evaluation and model limits](TYPING-CANDIDATES.md).

### Writing tools

Use **On-device AI → Download** and choose **Use model** after verification. Writing tools, model retention and AI correction switches appear only while the selected file is verified. Enabling the corresponding correction exposes its assist switch. Local word suggestions, word autocorrection and adjacent key correction can work with dictionaries alone. The strictness slider appears when adjacent key correction is on. High contrast always outlines keys and hides the separate border toggle.

See [Voice note](VOICE-NOTE.md) for the optional floating shortcut, saving on close and explicit deletion.

Tools → Writing offers continuation, spelling and grammar correction, concise and formal rewrites, and translation into English or Spanish. Select text or use an eligible short line before the cursor. Review the proposal. Use Replace or Insert to apply, or Cancel to leave the field unchanged. Undo is available while the editor snapshot still matches. These models may change meaning, names or numbers. Translation into Persian is disabled after poor evaluation results. Persian correction and casual next-word suggestions remain limited.

AI inference reads eligible editor text only while the feature is active. It does not access SMS or clipboard APIs, save prompts, or send text to a service. It is excluded from password, PIN, numeric, private-learning and Termux fields. The focused editor receives a change only after you tap to apply it and may store the inserted text itself.

Keeping weights in memory can use hundreds of megabytes. It is off by default. Low-memory devices may not run these models. A private app process runs writing inference. If it fails, typing and dictionary suggestions remain available. Retry from Writing tools. Voice capture cancels AI work. New fields, keyboard dismissal, model changes and memory pressure release weights. A model load or cancellation may still take time. See [host measurements and known limits](LOCAL-WRITING.md).

When you copy ordinary plain text, eligible fields can show a compact row of useful parts such as a labeled verification code, phone number, or amount. Tap a part to insert only that value. Rounded clipboard chips share the scrollable suggestion bar with word candidates. Tap the one-line preview to paste the full item when the editor supports it. Clipboard chips expire with the current copy. Protected fields and copies marked sensitive do not show extracted values. Parsed values stay out of learned pairs and clipboard history.

## Termux

Termux voice typing is off by default. It is intended only for a visible, ordinary line prompt that you understand. The keyboard cannot detect a hidden password prompt or interactive program. A printable character may cause an action. Do not use it for passwords, secrets, raw input or interactive confirmation.

**Paste in Termux.** When Android exposes a recent plain-text copy, the keyboard can show a tappable one-line preview in an eligible Termux field. Tapping it sends the exact single line once, including leading, trailing, and repeated spaces. It skips multiline and control-character copies and never presses Enter. Clipboard history and extraction stay disabled in Termux. The keyboard cannot identify hidden prompts or how interactive programs interpret printable input.

Enable **Voice typing → Termux voice typing**. Check the active session and prompt before recording. Stop to review the final line. Recording can run past two minutes. A 4,096-unit review buffer holds whole decoded chunks in memory and stops the take if another chunk will not fit. Review messages indicate when a chunk was omitted. Check the entire line and confirm that the same prompt is active. Tap Insert to send one line. TinyASR does not press Enter. If insertion status is uncertain, inspect the terminal before acting again. See [the supported terminal input description](VALIDATION-v08.md#supported-input).

## Clipboard and privacy

A recent text copy can show a one-line preview for one minute. Tap it to paste or use × to dismiss. Sensitive clips, likely codes, card numbers and password fields show four dots. Android does not expose other keyboards’ history.

**Tools → Clipboard** offers optional recent history. Turn on **Recent history** to remember up to four short single-line copies while the keyboard is visible and idle in eligible fields. Reopening the Clipboard panel can include Android’s current copy even if it was copied elsewhere. Copies stay in memory for up to three minutes. Android supplies its current clipboard item. Use × beside a saved entry to remove it, or **Clear** to remove all saved entries. This leaves Android’s current copy alone. **Settings → Clipboard** can disable history or all clipboard actions. Unmarked secrets cannot always be recognized. Leave history off when working with confidential material.

Number and phone fields can show an earlier compatible saved number when the latest copy is unsuitable. Formatting is preserved. Images require an app that accepts the image type. Current text uses the app’s own Paste action once. An app may reject characters, trim a grouped number or fill just the first box of a code. Use the app’s own autofill or enter the rest manually. The keyboard never advances through OTP fields or submits a code. It does not read SMS.

Android password fields and editors that request no personalized learning disable dictation. In password fields the masked chip can ask the active editor to paste after you tap it. The keyboard does not read the clipboard payload in those fields. The keyboard requests microphone, internet and foreground data transfer permissions. Download notifications are optional. Internet is used for downloads you request. Audio and drafts are processed locally. Developer mode can retain local signal measurements, but not audio or transcripts.

## Troubleshooting

If a language yields no words, verify that its speech files are installed, test in the built-in field, and check Android’s global microphone access. Developer mode has a local signal summary and an alternate microphone option. Share only a summary, never a private recording or transcript.

A battery optimization exemption is optional. Android may stop transfers while idle, and it can reclaim memory even when the keyboard is open. Removing a required speech file disables its language until reinstalled. A development APK signed with a different key cannot update an existing installation. Avoid uninstalling if you need to retain downloaded packs and settings.

See [privacy architecture](DESIGN.md), [validation reports](VALIDATION-v092.md), and [language-model evaluation](PERSIAN.md).
