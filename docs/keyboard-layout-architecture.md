# Keyboard layout and change guide

Use this guide whenever a change can move a key, change what it emits, or affect its touch or accessibility target. The Original geometry and Classic style remain the regression references.

## What composes the keyboard today

| Layer | Source and responsibility |
| --- | --- |
| Language | `TypingLayouts` registers a typing layout ID, visible label, row order, script direction and long-press variants. A typing ID selects its lexicon. `KeyboardLogic` supplies shared symbol modes, and the renderer handles language-specific differences. Speech language and model selection are independent. |
| Geometry | `KeyboardDesign.Geometry` supplies Original, Spacious and Compact dimensions. It changes typing row height, side inset and key gaps while keeping the language’s character order. `LetterRow` measures the cells used by English and Persian. Other supported layouts use measured weighted rows. One-handed padding and optional controls constrain the available width. |
| Appearance | `KeyboardDesign.Style` and `KeyFace` apply Classic, Soft, Minimal and High Contrast independently of geometry. Classic follows the selected base theme. A style can change color, borders and rounding while keeping the same measured hit cell. |
| Editor and mode | `KeyboardService` chooses the surface from the editor and active mode. A numeric or PIN editor uses the number pad. A text password uses the typing surface with private input restrictions. Voice, number and tools surfaces retain their own controls and geometry. Ordinary typing uses the selected language and geometry. Optional controls apply after the mode has been selected. |

The visible key and its hit area come from the same Android view. Padding can inset the painted face without reducing the full cell’s click area. The adjacent-key check reads the current view bounds after Android has measured and positioned the keys. It accepts eligible letters within those measured relationships. It must never consult a separate, stale map copied from another profile or screenshot. Accessibility labels attach to those same key views. The Settings preview uses the shared layout and appearance data in a display-only view. Use live input to verify touch and hit detection.

The registry currently includes specific locales and variants, including English UK and French Canada. It does not currently provide an alternate-layout chooser for every language. If a language gains an alternate layout, give it a stable ID and a label, declare the row differences in the registry, and share the language’s lexicon where appropriate. Keep existing IDs mapped to their previous default. Add a new geometry or style to its respective enum and Settings list, rather than forking the full keyboard for each language combination. Check defaults for missing or invalid profiles. The current defaults are Original and Classic.

## Input contracts to preserve

- Space tap inserts one space. A horizontal Space swipe sends cursor movements to the focused editor. The editor handles visual direction, grapheme boundaries and selection. A vertical, cancelled, multi-pointer or stationary held Space gesture can end without inserting.
- Tap the typing globe for the existing language switch. A single enabled typing language opens the language chooser. Hold the typing globe to request Android’s input-method picker. **Tools → System** remains available where the globe is absent. The speech language control keeps its separate role.
- A queued action during ordinary recording follows finalization and requires the same editor connection. Selection or cursor changes invalidate suggestion work and pending model review. Terminal and protected fields keep their own input safeguards.
- In Persian, preserve **ک** U+06A9 and **ی** U+06CC, **آ** in the hold menu for **ا**, U+200C on hold of Period, and **؟** U+061F on the Persian symbol page. Verify what is emitted as well as what is drawn. Avoid mirroring the row order merely because the app locale changes.
- In Latin fields, preserve letters, symbols and exact typed text in URLs, addresses and identifiers. Correction needs real neighbor evidence or the enabled word correction setting. Verify that Space and Undo preserve the original word and caret when an editor rejects a replacement.

## Required checklist for a layout change

1. **Describe the reason and scope.** List the affected language IDs, geometry profiles, styles, field types, optional controls and widths. Record the problem to solve and the expected tap result. A new key must earn its tap space. Review replacements, a hold variant or Tools access first.
2. **Record the baseline.** Capture the affected keyboard in an ordinary field before editing, using a synthetic editor and no private text. Record view bounds and key order at the changed widths. Include the Original profile and the affected optional-control on/off state. Label host renders and phone screenshots separately.
3. **Change the smallest relevant layer.** Keep the change in a reversible data or rendering commit. Preserve default language and profile IDs, existing preferences, base themes and optional key behavior. If a setting ID must change, document its migration, fallback and how to revert it.
4. **Verify the measured result.** Compare ordered characters and their code points, rendered and touch bounds, edge reaches, neighbor and non-neighbor cases, and accessibility names and hold actions. Check that Space, number controls, globe and Enter remain accessible, that typing and voice modes stay distinguishable, and that RTL app locales do not mirror an ordered key row by mistake.
5. **Run the regression matrix.** Compare before and after at narrow and typical phone widths, one-handed margins and landscape. Exercise actual touch sequences, cancellation, repeated keys, cursor selection, and rejected corrections in a host Android input connection. When a real device is available, test using the same editor and width where possible. Record which rows are host-only and which were repeated on a phone.
6. **Review risks and record approval.** Show the smallest before/after comparison covering the change. Ask the reviewer to check changed muscle memory, wrong taps, hidden keys, mode confusion, RTL order, readability, contrast and Android accessibility. Record the expected migration or fallback and the commit that reverts the change. Keep a measurable behavior change separate from a visual-only change when practical.

## Regression matrix

Keep a default snapshot and measured bounds for Original and Classic. For other combinations, use pairwise coverage across language, geometry, style, width and optional controls. Add a complete set for the affected language and axis when a change has known interaction risk.

| Language and mode | Profile and width | Exercise |
| --- | --- | --- |
| English and Persian letters | Original and Classic at 320 and 360 dp | Compare default row order, face positions and edge hits. Check neighbor and non-neighbor word correction, Space, Undo and exact caret. |
| English and Persian letters | Spacious or Compact at 360 and 393 dp, with Soft, Minimal and High Contrast spread across the pairs | Check measured versus drawn bounds, color contrast, labels, long-press variants, touch at shared boundaries and rapid input. |
| Persian and one additional RTL layout | Original and one alternate geometry at 320 dp, RTL and LTR Android locales | Check letter order and variants, Space swipe direction, globe tap and hold, one-handed insets and voice switch visibility. |
| English and a non-QWERTY Latin layout | Compact in landscape, number row on, quick switch off | Preserve row substitutions, optional controls and symbol-page access. Try identifiers and URLs with no destructive correction. |
| Numeric, PIN and text password | Compare Original and an alternate typing geometry, at 320 dp | Numeric/PIN controls remain usable. Confirm protected input suppresses key previews and personalized suggestions where required. |
| Voice and standard editor | Original and an alternate typing profile, left-handed control on/off | Compare voice key sizes. Test queued actions after dictation finalizes, editor switching, and Space and globe behavior on return to letters. |

Host tests exercise the native IME view hierarchy and input connections. They cannot establish thumb comfort, OEM behavior, TalkBack announcements or editor-specific cursor rules on real hardware. Treat those as pending unless they are checked on a device. Use generic names for the profiles and independent artwork in the application.
