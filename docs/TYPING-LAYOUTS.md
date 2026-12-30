# Typing layouts and speech mode

Each fresh text field opens the compact voice pad. Tap its bottom-right keyboard key for letters. Tap the wave to the right of Space to return. Both switches preserve active or paused dictation. Neither starts recording. Finish your take before editing or choosing a different keyboard.

Choose **Settings → Languages → Typing layouts** separately from speech languages. A change of layout follows an installed voice only in single-language mode. Exact codes take priority. When there is no exact code, a unique selected regional or script variant can match its base language. Ambiguous, missing or unselected matches keep the previous mode. Auto keeps the original speech selection and route order. Switching layouts never downloads a pack or changes the selection in Settings.

The keyboard ships eleven letter layouts. Select any nonempty subset. Tap the globe to cycle through TinyASR layouts or open **Tools → Layouts** to choose one by name. In English and Persian, holding a numbered letter inserts its digit. Holding a letter with variants opens an alternate row including its digit, if shown. Choose **Preferences → Number row** for a separate row of digits. Persian includes the half-space (hold Period).

Tap Space for one space. Hold Space on either view to open Android's input-method picker directly. You can also hold the globe or tap **Tools → System**. The bottom-right keyboard key always stays inside TinyASR. Sliding horizontally on the typing spacebar moves the cursor. Releasing after a hold, swipe or cancelled touch inserts nothing. Finish dictation before switching. With Live typing off you can also cancel a pending take.

The text, symbols and voice pad controls generate ordinary editor actions without storing typed text. Backspace uses Android ICU character boundaries in ordinary fields and avoids reading password fields.

The [Unicode CLDR keyboard charts](https://unicode.org/cldr/charts/40/keyboards/index.html) and [UTS #35 keyboards](https://www.unicode.org/reports/tr35/tr35-keyboards.html) illustrate the difference between locale, script and layout. The [Unicode license](https://www.unicode.org/license.txt) applies to their data. No CLDR XML, Gboard assets, dictionaries, or keyboard code were imported. These compact maps were authored for this project; they are not certified national layouts, prediction engines, or a full replacement for specialist IMEs.
