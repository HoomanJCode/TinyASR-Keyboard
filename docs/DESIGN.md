# TinyASR Keyboard — design before implementation

Independent Android IME, not a reskin or fork of Voice Keyboard or Gboard. Familiar key spacing, native Android controls, rounded keys, accessible labels, light/dark theme. No branding or extracted assets from other keyboards.

```
Setup / settings                    Keyboard
╭────────────────────────╮         ╭───────────────────────────╮
│ TinyASR Keyboard       │         │ ⚙  EN  • Model ready  🎙   │
│ Offline • Private      │         │ q w e r t y u i o p       │
│ 1 Enable keyboard      │         │  a s d f g h j k l        │
│ 2 Select keyboard      │         │ ⇧ z x c v b n m ⌫         │
│ Voice language [▼]     │         │ 123 🌐  [ space ] .  ↵     │
│ Model [Download]       │         ╰───────────────────────────╯
│ Appearance [System]    │         Long-press space/globe → IME picker
│ Key size / vibration    │         Mic → explicit record → stop → insert
╰────────────────────────╯         Cancel, model missing and error states visible
```

First target: ARM64 Android 10+, language pack selection from verified official catalog; Persian and English text layouts; ordinary typing, shift, symbols/number/emoji panel, cursor movement, delete/long hold, Enter respects editor action; switch text language and Android IME independently. Local model downloads with pinned integrity, deletion and status; native decoder on bounded worker; no online speech provider or API key. No audio saved or transmitted. Password fields disable microphone; do not read external clipboard or collect text. Cancel on editor focus change or keyboard hidden. Only INTERNET (model downloads) and RECORD_AUDIO. Do not fetch code at runtime. Accessible controls and no brand impersonation.

Gboard parity is a long-term goal, not a version-1 promise: dictionary suggestions/autocorrect, gesture typing, multilingual layout breadth, predictive emoji, floating/one-handed layouts, personalized suggestions, and live code-switching require further validated development. No telemetry, contacts, SMS, Accessibility service, overlay, package installation permission, or background recording.
