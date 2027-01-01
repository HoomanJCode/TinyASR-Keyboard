# Adjacent key strictness and optional AI

Switch on **Adjacent key correction** to reveal **Strictness** and **AI assist for adjacent keys**. The options remain saved when you switch off their parent. **Word autocorrection** has its own AI assist toggle. These AI controls also work with Word suggestions off. Both AI controls default to off. The old dependency on Word suggestions no longer enables an AI correction review by itself.

| Strictness | Boundary behavior | Touch evidence |
| --- | --- | --- |
| Low | Allows strong, unambiguous two- or three-letter matches. Short words require more dictionary support and a larger lead over alternatives. | Considers actual physical neighbors even from a center tap. |
| Balanced | Preserves the previous default of four or more letters and the previous frequency and lead thresholds. | Prioritizes nearby shared-edge evidence when present and otherwise checks physical neighbors. |
| High | Checks four or more letters with a higher frequency threshold and larger margin. | Requires a closer shared-edge tap. Center taps remain literal in adjacent-only mode. |

Thresholds are relative to real measured hit cells in the active layout. Physical neighbors require at least 30 percent overlap along one axis, with at most 15 percent gap along the other axis. Balanced edge detection uses 14 percent of the shorter normalized distance to an edge and 17 percent of relative distance to a neighbor. High uses 9 and 12 percent. Low considers all physical neighbors at the boundary. The same measurements apply when key spacing, RTL, width or layout profile changes.

The algorithm preserves known words, plausible prefixes and explicitly kept spellings. Adjacent-only mode can substitute a letter from the actual neighbor set. Full Word autocorrection can independently check a single insertion, deletion, swap or substitution in longer words. With a Persian layout, typing «سلاک» and pressing Space can produce «سلام » under Balanced when «ک» and «م» share a boundary in the active profile. An ordinary center tap with High keeps «سلاک ». With the English layout, Low can recognize «uw» as «us» from the adjacent keys and a strong two-letter dictionary match.

## Assisted correction

The optional assistant works after Space and only with a ready local model. It can do one of two things for the same word:

- Review a deterministic correction. The model may keep the applied spelling or restore the original.
- Choose from up to three dictionary-attested alternatives when the deterministic confidence threshold produces no correction. In adjacent-only mode each option changes one letter and comes from the recorded key geometry. If full-spelling assist is enabled, separate spelling rules can supply the options. A reply must contain one exact choice.

The keyboard writes the literal Space immediately when the algorithm has no confident correction. The response has 600 milliseconds and must still match the exact text, selection and editor connection. Any new touch, editor change, timeout, unavailable model, malformed answer or undecided output leaves the current text alone. A successful correction can be undone with Backspace. The current word must have been typed through TinyASR in the same editor. The model can see up to two preceding words from the same typing session when those words still match. Clipboard and first-party note contents and protected fields are excluded from this review. When there is no ranked dictionary evidence, the assistant keeps the typed spelling.
