# Manual typing and settings study · 0.9

![Original 360 dp placement study of English and Persian keys, clipboard actions, settings, theme and the tools tray](manual-v09.svg)

This is a vector layout study with synthetic labels. It illustrates target proportions. Android uses the system typeface and TinyASR glyphs.

## Typing

- Preserve the 48 dp toolbar, compact speech chip, pinned actions and rightmost mic. Keep the voice pad, recording controls and Termux review intact.
- Use existing board colors with charcoal #393f49 or white key faces, softer blue-grey modifiers and the current blue accent. Default keys have 10 dp corners with 4 dp gaps across and 6 dp down. Draw gaps inside touch targets. Give Space a pill profile and Enter a more rounded accent face. Outlines are independent of fill and shape.
- Use the first ten letter keys for number hints (1–0 or ۱–۰) when the separate number row is hidden. A hold inserts the digit or offers it alongside letter variants. Leave Space gestures and the 48 dp default row height in place.
- Keep all twelve tools in four columns with short labels below pill backgrounds. Reuse pin and reorder gestures. Keep language, globe and voice navigation distinct.

## Letter positions and touch areas

Use the physical left edge of the active keyboard as the origin. The letter faces share a 3 dp outer gutter on each side. At 360 dp the interior width is 354 dp. Round shared boundaries once in pixels. Each cell owns its left and top boundary. Taps exactly on a divider go to the key on the right or below. A small drift stays with the original press. A cancelled press or drag well outside the cell produces no letter. The inactive one-handed margin stays empty.

| English row | Face positions in 35.4 dp units | Touch area |
| --- | --- | --- |
| Q through P | Ten equal units | The outer keys also cover the gutters |
| A through L | Nine units starting at 0.5 | A covers x = 0 up to 56.1 dp, L starts at 303.9 dp. S through K keep their exact cells |
| Shift, Z through M, Delete | 1.5 + 7 + 1.5 | Z begins directly below S, M below K. Shift and Delete reach the outside edges |

Persian uses eleven equal columns (about 32.2 dp here). Keep the physical left-to-right key positions fixed under RTL. The first row ends in ج and the middle in گ. The last row starts with ظ and has ten letters, ending in چ and ژ before Delete. Hold ا for hamza variants. The [Unicode Persian charts](https://www.unicode.org/cldr/charts/42/keyboards/layouts/fa.html) show different Android and ISIRI layouts. This mobile adaptation keeps Persian ی and ک and the ISIRI lower-row sequence through و. The [AOSP Farsi row](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/fd1267e/java/res/xml/rowkeys_farsi3.xml) pairs ز with ژ. Retain that hold option as well. No layout files or assets are imported.

## Settings and clipboard

- Lead with Voice typing and Languages. Use a 16 dp outside gutter, generous space between sections, 20 dp outer corners, 5 dp inner corners and 2 dp separators. Target 16 sp titles and 13 sp descriptions with flexible height. Mirror navigation and directional icons in RTL locales. Use 48 dp or larger action targets.
- Give appearance, key borders and a sample strip their own page. Put language selection and model controls together. Keep setup, test typing, microphone permission and developer-only diagnostics reachable. Omit unsupported dictionary and cloud tools.
- Clipboard shows action cards with an explicit editor paste request, selection controls and privacy settings. Use no content previews or history. An off switch can restrict editor clipboard actions further. Retain existing private-field and terminal restrictions.

Review at 360 dp leaves about 101 dp for Space, 48 dp for the wave and 53 dp for each English side modifier before the outside gutter. Persian letters occupy all three rows at the same pitch. Verify glyphs at minimum height and in one-handed mode. Check 320, 393, 420 and 432 dp, both brightness settings, active dictation, larger text and RTL navigation with synthetic fixtures.
