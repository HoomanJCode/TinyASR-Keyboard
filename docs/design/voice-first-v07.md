# Voice-first navigation study

![360 dp placement mockup with the same toolbar on both views](voice-first-v07.svg)

Starting points are the [existing voice strip](../screens/v06/voice-360-en-light.png) and [English keyboard](../screens/v06/type-360-en-light.png). This is a placement study. Production keys keep the system typeface, existing glyphs, height controls and both themes.

- Keep the 100 dp compact view and the bottom-right keyboard icon. Tapping it opens TinyASR letters without starting audio. This key handles in-app navigation only. Hold Space on either view for Android’s picker.
- Use the existing five-bar wave, 19 dp in a modifier key just right of Space. It returns to the compact strip. Keep the same toolbar, mic, language chip, pins and Enter. The wave stays available while dictating, including when the recording bar replaces the toolbar.
- Split the previous 4.2 bottom-row units into 2.84 for Space and 1.36 for the wave. At 360 dp the targets are about 101 and 48 dp, respectively. At 393 and 432 dp the letter-layout spacebar grows to 110 and 121 dp. Sliding from inside Space remains a cursor gesture even across the divider. Keep the return target separate from the spacebar’s long press.
- The grid's existing view shortcut should indicate the destination. Give the system picker a distinct label. Keep Theme in its existing tile and spell out the Key borders path in Settings.
- The same editor keeps its draft, speech route, waveform and capture state while switching. Only the view switch remains enabled among the lower keys during a take. New fields and reopening start in compact view. A normal redraw preserves the current choice.

## Render review

The [voice pad](../screens/v07/voice-360-en-light.png) and [typing keyboard](../screens/v07/type-360-en-light.png) show the implemented 360 dp placement. At xhdpi, the English light and Persian dark bordered samples match their v0.6 counterparts across the entire pad and the toolbar and letter rows of the typing view. In the typing bottom row the extra weighted key produces a one-pixel rounding shift at the period and Enter edges. Both remain in their original order. See the [paired captures](../VALIDATION-v07.md#rendered-views) for live, paused, tools and theme states.
