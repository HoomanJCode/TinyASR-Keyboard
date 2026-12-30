# Keyboard architecture and privacy

See the [voice-first placement study](design/voice-first-v07.md), [live composition design](design/live-v06.md), [setup guide](../README.md), [manual keyboard study](design/manual-v09.md) and [view checks](../tests/views/README.md). Android renders the keyboard with native Views and locally drawn glyphs. The app runs on API 29 and later.

## The visible keyboard

[KeyboardService](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/KeyboardService.java) owns the IME surface on the main thread. Three choices have separate lifetimes.

| Choice | Lifetime | What changes it |
| --- | --- | --- |
| Voice pad or typing | Current visible editor | Bottom-right keyboard, wave beside Space, or the corresponding Tools shortcut |
| Typing layout and speech mode | Saved in app preferences | Globe or Layouts, speech chip, and speech selection in Settings |
| Dictation | One explicit microphone tap through finish or interruption | Pause, resume, accept, review cancellation and lifecycle safeguards |

A new input, a fresh view or a return after hiding starts with the voice pad. Repeated layout, width changes, panel closures and a restart in a still-visible editor preserve the page. An input restart still invalidates the old recording for safety. The old `voiceOnly` preference is ignored. The navigation keys never invoke the microphone or the system picker. Holding Space requests the Android input-method picker on either page when idle.

Page changes replace the lower rows. The recording bar stays attached with the same PCM history. Two sets of key rows and one tool grid can be reused in the same editor. Centered rows skip baseline measurement. The view cache contains static keys, excludes editor text and drops disabled rows at the end of dictation. A saved pin for the old mode action now offers the other view. Theme and key outlines are persistent. Both Settings and the keyboard observe the borders preference so changing it inside the test field keeps the switch in sync.

Manual keys and the Theme sample share `KeyFace`. The inset key surface, optional outline and number hint are drawn within one clickable cell. The voice pad keeps its own key treatment. [LetterRow](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/LetterRow.java) rounds common boundaries within the active keyboard width. Side cells own the gutters. Android dispatches each pointer to its starting key and applies movement slop. Valid English and Persian letter releases use the same click action as accessibility. English Shift updates the labels in place to preserve other fingers’ targets. No touch history, prediction or text correction model is involved in manual typing.

The toolbar and four-column tray use the saved shortcut IDs. The Clipboard shortcut opens a local action panel. Paste, Copy and Cut check the field and the Clipboard actions preference again at dispatch.

`SettingsActivity` uses native, scrollable groups from `SettingsUi`. Back returns from Model files to Languages and from each top-level page to home. The launcher and IME gear use the same home. The speech chip opens the language picker, and missing microphone permission or missing model files lead to the page where the user can resolve them. No permission is requested by page navigation.

## Recording and recognition

1. The microphone action checks permission, a visible interactive and unlocked window, an eligible editor, a collapsed cursor and available files. It captures the connection, editor identity, generation, speech route and live/review choice for this take. The main thread handles controls and editor writes. Manual editing and switching Android keyboards are blocked during a take.
2. [LiveDictation](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/LiveDictation.java) verifies the selected files and runs the recognizer on a single worker. A separate audio thread reads Android AudioRecord, converts to 16 kHz mono and sends 100 ms blocks through a bounded 60-block queue. Microphone levels drive a smoothed 192-sample display history with updates at most every 40 ms. The bar generates no synthetic signal.
3. [DictationState](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/DictationState.java) moves from Idle to Listening, optionally between Listening and Paused, then through Finishing back to Idle. Pausing invalidates the capture ticket and releases the recorder. Previously captured audio can finish decoding. A resume opens a new recorder and keeps the same pending samples, route and decoder. The two-minute audio limit permits finishing only. Finishing releases capture and native resources. The Termux path keeps a review step before returning to Idle.
4. [SpeechRoute](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/SpeechRoute.java) combines finished segments and the current revision. Fixed mode uses the selected language. Auto uses TinyLID votes over up to 2.4 seconds every 400 ms. The [router](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/LanguageRouter.java) looks for sustained changes, assigns disjoint ranges to one open recognizer at a time and bounds each segment to 60 seconds. Model changes can cost time. Isolated borrowed words and exact repeated output remain unreliable. The experimental word probe is excluded.
5. [EditorDraft](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/EditorDraft.java) checks the original insertion point, up to 32 UTF-16 units on each side, pending text, selection and evidence of the composing span. Live typing coalesces pending updates and calls `setComposingText` on the verified draft. Review mode keeps partials in the keyboard. Acceptance claims one terminal result before calling `commitText`. It never invokes an editor action. Ambiguous writes are not retried.

## Termux terminal exception

[TermuxInput](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/TermuxInput.java) gates a separate path on explicit opt-in, the Android-reported package `com.termux`, and two narrow [TerminalView signatures](VALIDATION-v08.md#supported-input). Password-class fields and no-personalized-learning requests remain blocked. The general protected-field rule still governs clipboard and editing tools.

- A terminal never starts EditorDraft. No surrounding text is queried. Revisions update only RecordingBar. A Termux terminal can forward even `finishComposingText` to the session, so the service also skips the default framework flush for this endpoint when finishing input, the input view or the candidates view.
- The checkmark changes Listening or Paused to Finishing. Once the worker closes the recorder and route, a nonempty sanitized result enters Review. A scrollable, read-only [review view](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/TermuxReview.java) holds that exact line. The same header survives page navigation. The guard stays active and keep-awake stays off.
- Insert verifies the opt-in, generation, identical editor and connection, original field ID, type and options, microphone permission, visibility and lock state. It consumes Review before the sole `commitText(line, 1)` attempt. A rejection or exception is treated as uncertain delivery. There is no retry, Enter, editor action, shell command handler or clipboard fallback. Interrupted reviews are cleared.
- The binding identifies an Android input endpoint. It cannot identify a shell process, detect a hidden prompt, guarantee delivery, or detect internal terminal session switches on a reused connection. The user must review both the displayed line and the current prompt.

## Interruption and data handling

- Service lifecycle callbacks, the screen-off receiver, editor selection callbacks and a 200 ms ownership check invalidate stale work. A changed connection, input restart, lost visibility, lock, permission loss, memory pressure or a relevant model or speech setting change can interrupt dictation. Late callbacks must match the current generation. A live draft may remain in its original editor. The keyboard never deletes a character count to undo an interruption.
- Only visible Listening sets `View.setKeepScreenOn`. Pause, finishing, hiding, errors and cleanup clear it. The app changes no global timeout and acquires no wake lock.
- The app declares RECORD_AUDIO and INTERNET. Network use is limited to user-requested downloads of pinned models, voice activity detection and language identification files. [ModelStore](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/ModelStore.java) checks the catalog revision and file hashes. The no-backup model directory and preferences are app-private. Android backup is disabled. Changing pages never downloads files.
- The keyboard keeps audio and drafts in memory. Developer mode can retain the last signal and processing summary locally. Live typing gives the focused app each applied revision, which that app can store. Password and no-personalized-learning fields disable dictation and clipboard tools. Classless inputs block both by default, with only the opt-in voice exception above. Paste delegates to the editor. There is no clipboard history, telemetry or cloud recognizer.
- Tools expose local actions. Editor support determines cut, copy, paste, undo and redo. There is no translation, GIF search, sticker service, text scanning, floating window, gesture-word prediction or external writing assistant.
