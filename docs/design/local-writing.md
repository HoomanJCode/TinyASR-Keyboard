# Optional on-device writing · placement study

360 dp, physical left to right. Keep the existing voice pad, tap-to-record, recording controls and 48 dp toolbar. Nothing new appears on first run except the settings entry. All three switches initially off.

```
Settings / On-device AI
  [ ] Writing tools             local only
  [ ] Next-word suggestions
  [ ] Keep model in memory       visible IME only
  ○ Qwen3 0.6B         quant • exact bytes
  ○ Gemma 3 270M IT    quant • exact bytes
  Model card • terms             [Download]
  Download progress              [Cancel]
  Ready                [Verify / repair] [Remove]

Letters after a space, eligible editor only
  [Grid] [you] [the] [it] [Speech] [Mic]
  q w e r t y u i o p     … existing rows

Tools tray when enabled
  … existing tiles …            [Writing]
  ↓
  [Back] …                     [Speech] [Mic]
  Selected text / text before cursor
  [Continue] [Correct] [Concise] [Formal]
  [Translate to English] [ترجمه به فارسی]
  ↓
  Working locally …                    [Cancel]
  ↓
  Scrollable proposal · check before using
  [Cancel]             [Replace / Insert]
  ↓
  Applied                      [Undo] [Done]
```

A model choice never starts a transfer. Show terms and size before requesting one. Suppress predictions for pasted-item prompts, panels, protected fields, recording and unsupported editors. Never move the mic for suggestions. Manual generation uses a small selection or a bounded preceding passage identified on screen. Reject stale actions when focus, text, cursor or selection has changed. Voice takes priority over inference and either warm cache. No draft should survive keyboard dismissal.
