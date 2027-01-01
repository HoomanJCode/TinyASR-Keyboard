# Typing layouts and speech mode

Android’s keyboard picker offers two entries. **TinyASR Keyboard** opens letters and **TinyASR Voice Typing** opens the voice panel. They share settings and downloads.

Select **Languages → Typing layouts** separately from speech. The 32 layouts include English (US and UK), French (AZERTY and Canadian QWERTY), Persian, Arabic, German, Spanish, Italian, Portuguese, Turkish, Russian, Greek, Dutch, Polish, Romanian, Indonesian, Malay, Filipino, Swahili, Catalan, Afrikaans, Hebrew, Ukrainian, Czech, Croatian, Hungarian, Finnish, Swedish, Danish, Norwegian and Chinese Pinyin. The bundled word lists cover all except Swahili, Afrikaans, Croatian and Pinyin. UK English and Canadian French reuse their base word lists. Norwegian uses Bokmål frequencies.

## Speech selection

Manual mode follows an installed, enabled match. Exact codes win. UK English and Canadian French can use their base language. A base layout can use a single unambiguous selected variant. An unsupported, ambiguous or unavailable match leaves the previous route intact. A layout change cannot download files. Auto starts with all available selected languages. With three or more selected, a layout change keeps a usable pair containing the target or looks for an installed companion in order of English, current group, then selection order. Tap through the chip back to Auto for the whole available group. Settings preserves the enabled set. The detector must be able to distinguish the chosen codes. Without the shared detector, only a single ready voice can run. A recording keeps its starting route.

## Typing

Select any nonempty subset. Tap the globe to cycle through TinyASR layouts or open **Tools → Layouts** to choose one by name. In English and Persian, holding a numbered letter inserts its digit. Holding a letter with variants opens an alternate row including its digit, if shown. Choose **Preferences → Number row** for a separate row of digits. Persian includes the half-space (hold Period).

English letters use a common ten-column pitch. A and L extend to the active keyboard edges. Their visible centers stay halfway between the keys above them. Shift and Delete each occupy one and a half columns. A small movement keeps the initial key. Dragging well outside cancels the letter. Key borders change only the outline. See the [placement and touch study](design/manual-v09.md#letter-positions-and-touch-areas).

Persian uses eleven columns. The bottom letter row ends with **چ**, **ژ** and Delete. Hold **ج** or **ز** to reach the related letter from its base form. Hold **ا** to choose a hamza, including the combining mark displayed on a dotted circle. Only the mark is inserted. Hold **ی** for **ئ**. The Persian comma is on the bottom bar. Use the second symbols page for **؟**. Key positions stay fixed when the interface is RTL.

Tap Space for one space. Swipe Space horizontally to move the cursor in either view. Tap the typing globe to change typing language. Hold it to open Android’s input-method picker, or use **Tools → System**. The keyboard shortcut stays inside TinyASR. Releasing after a hold, swipe or cancelled touch inserts nothing. Finish dictation before switching. With Live typing off you can also cancel a pending take.

For local word-pair storage and opt-out, see [typing assistance](USER-GUIDE.md#typing-assistance). Backspace uses Android ICU character boundaries in ordinary fields and avoids reading password fields.

The [Unicode CLDR keyboard charts](https://unicode.org/cldr/charts/40/keyboards/index.html) and [UTS #35 keyboards](https://www.unicode.org/reports/tr35/tr35-keyboards.html) illustrate the difference between locale, script and layout. The [Unicode license](https://www.unicode.org/license.txt) applies to their data. The maps use no CLDR XML or imported keyboard assets. These compact maps were authored for this project; they are not certified national layouts, prediction engines, or a full replacement for specialist IMEs.

## Chinese Pinyin

Type one lowercase syllable without tones, using v for ü. Tap a Hanzi to replace that syllable. Use › to page through alternates. For 你好 type ni, choose 你, then type hao and choose 好. The editor sees the Latin letters until conversion. This requires an eligible editor with a readable cursor context. Conversion uses primary Mandarin readings, without phrase segmentation, exhaustive polyphonic readings or a simplified-only character filter.

The index uses Unicode 16.0.0 Unihan kMandarin and kHanyuPinlu for U+4E00–U+9FFF, with a short common-character priority list. See [Unicode License v3](../app/src/main/assets/Unicode-LICENSE.txt). Place the [archive](https://www.unicode.org/Public/16.0.0/ucd/Unihan.zip) under .deps and run python3 scripts/pinyin.py .deps/Unihan.zip to regenerate the table. The script verifies the archive digest.

See the [keyboard layout and change guide](keyboard-layout-architecture.md) for profile composition and regression checks.
