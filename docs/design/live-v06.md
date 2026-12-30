# Live typing and optional outlines

![360 dp keyboard concepts in light and dark](live-v06.svg)

Concept before implementation. The field, glyphs and trace above are illustrative. Starting points were the [English keyboard](../screens/v05/type-360-en-light.png), [Persian voice strip](../screens/v05/voice-listening-fa-dark.png) and the [community guide to key boundaries](https://support.google.com/gboard/community-guide/446920986/?hl=en).

## Review

- Keep the 48 dp recording row and both 48 dp targets on the right. The same pause position becomes resume. The check finishes text in the field. It never sends. Live typing defaults on. The editor shows one correcting composing span, leaving room for a full-height PCM trace. Editors control underline styling. Turning live typing off in Speech restores the private bar preview, left cancel button and insertion on acceptance.
- The 360 dp study leaves space for the narrowest letters with the existing 2 dp side and 5 dp vertical insets. Keep system type, 22 sp preferred letters and the existing 360/393/432 dp proportions. Draw the optional 1 dp stroke inside a 9 dp rounded key. Use #64788d over the light surface and #a0b4cb over dark. Preserve distinct modifier and return fills. Check the return outline against its accent. Keep the toolbar clear of extra outlines.
- Settings → Theme → Key borders defaults off. Apply to typing, symbols and Voice Only. The accent and existing shapes stay unchanged when off. Use a pressed fill from touch down without moving the label or changing the hit area. Preserve Android long press, cancellation and Space swipes.
- Compare actual editor and keyboard renders against this layout in both directions. Confirm that external edits end ownership, late events cannot change the target and pause preserves the live span and decoder.
