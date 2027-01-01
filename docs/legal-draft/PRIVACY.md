# Draft privacy notice

- Effective date [date]
- Operator [owner or legal name]
- Privacy contact: [address reviewed for publication]

This draft describes the reviewed source. Verify it against the release binary and distribution channel before adopting it.

## Keyboard input and microphone

TinyASR activates the microphone when you tap the microphone or start Voice Compose. Speech recognition and optional writing inference run on the device. Capture and inference input are held in memory for processing. The reviewed code does not save raw recordings or send audio, keystrokes, editor text, prompts, or model output to a server. The optional voice note stores a transcript as private app text; see the separate [voice note privacy disclosure draft](../VOICE-NOTE-PRIVACY.md) for its overlay permission, visible capture controls, retention and explicit paste behavior.

During live dictation the focused app receives text before you finish speaking. Other modes can show a preview inside the keyboard before insertion. The focused app controls storage, synchronization, and sending for any text it receives. Android can also provide an editor action such as Send. The editor controls what that action does.

The app can retain up to 256 local learned entries for word pairs, selected suggestions, and corrections when **Learn word pairs** is enabled. This preference starts on. Disable it to stop learning and using entries. Use **Clear learned words** to delete them. The keyboard excludes recognized protected and no-personalization fields, Termux, and the practice field from learning. Apps sometimes fail to mark sensitive fields. Disable learning before entering confidential text in an ordinary field.

## Clipboard and local files

When Android makes a current copy available to the visible keyboard, the app can show an eligible preview or useful extracted values. It keeps sensitive previews masked. In password fields, the preview checks the clip description without reading the payload. An explicit paste can ask the receiving editor to handle Android’s paste action.

Optional **Recent history** starts off. It can hold four eligible short text copies in memory for up to three minutes. Opening Clipboard can include the current compatible copy. Screen-off, turning history off, or clearing it removes those entries. The app excludes marked sensitive copies and detected verification codes and credentials from history. Heuristics cannot identify every unmarked secret. Android manages the system clipboard separately.

The app stores settings and downloaded models in app-private storage. You can clear learned words, remove models, disable clipboard actions, revoke microphone and notification access, switch keyboards, or uninstall. User-initiated backup uses Android’s file picker. Depending on your choice it can include readable settings and learned entries. The chosen storage provider handles that file. Copies exported outside the app remain until you remove them.

## Network and diagnostics

Confirmed downloads contact GitHub’s raw file host for speech files and optional typing dictionaries, and Hugging Face or its delivery hosts for optional writing models. These hosts can receive your IP address, the requested file and ordinary connection metadata. Opening an upstream or license link uses Android’s link handler. Those sites have their own policies. Speech and writing can run offline after the required downloads.

Optional developer diagnostics show local status, timings and signal-level information. The inspected app manifest declares microphone, Internet, foreground-service and notification permissions. Notification permission supports background transfer progress on supported Android versions. Local operating system and app storage controls apply.

## Release verification

- Confirm the release revision, APK manifest, bundled libraries and assets. Check both keyboard services after fresh installation and upgrade.
- Verify microphone activation and shutdown on an actual device. Inspect app-private files and logs after dictation, AI, clipboard use, and use in protected fields with synthetic samples.
- Check network traffic during typing, dictation, a confirmed download, and opening a model link. Record actual hosts.
- Check default settings, retention, clear and removal controls, backup content and what remains after uninstall.
- Confirm operator, contact, date and wording before publishing. Reconcile with store policy only when that distribution channel applies.

[Android clipboard privacy](https://developer.android.com/about/versions/10/privacy/changes#clipboard-data) · [ClipboardManager API](https://developer.android.com/reference/android/content/ClipboardManager) · [Google Play user data policy](https://support.google.com/googleplay/android-developer/answer/10144311)
