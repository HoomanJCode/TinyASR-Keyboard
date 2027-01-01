# Android view checks for 0.10.7

Run from the repository root on Linux with the existing SDK, Java 17, host compiler, cached test dependencies and public replay fixtures. Use the [build, host JNI and replay commands](../../docs/VALIDATION-v07.md#repeat) through the last routing check. Set `VIEW_DEPS` to the populated Robolectric cache. Confirm the catalog is unchanged, verify the new JNI libraries, compare the certificate before attempting any update, and check the manifest says 0.10.16-parallel-cloud (28), both ABIs are present and `zipalign -c -P 16 4` passes.

## One view run

`scripts/test-views.sh` runs the Android-view suite and draws each fixture into a temporary bitmap. The default path recycles every bitmap without writing any screenshots. To inspect the fixtures during the same suite, use the following in a local Python process **in place of** the standalone view command.

```python
from runpy import run_path

render = run_path("tests/views/preview.py")["render"]
pitch = [f"pitch-{width}-{lang}-{style}" for width in (320, 360, 393, 420)
         for lang in ("en", "fa") for style in ("plain", "outlined")]
frames = render(pitch + """
    pitch-hand-1-en pitch-hand-2-en pitch-hand-1-fa pitch-hand-2-fa
    pitch-land-en pitch-land-fa hold-a
    type-360-en-dark borders-fa-light type-393-fa-light type-432-en-dark
    compact-fa numbers-fa tools-360-en-dark clipboard clipboard-dark clipboard-rtl
    number-pin number-signed clipboard-recent preview-preferences-fa
    setup-first-launch settings-home-dark settings-voice-typing-dark settings-theme-light settings-theme-rtl
    settings-languages-light settings-models-light settings-missing-files
    settings-clipboard-dark settings-preferences-light settings-about-dark
    voice-360-en-light voice-live-en-light live-fa listening-en-dark termux-review termux-review-fa
""".split())
```

`frames` maps fixture names to PNG bytes in memory. Inspect locally and discard after review. The optional reader uses a private Linux FIFO. Only the host test process emits fixture frames. It uses generated fields, simulated editor actions and public audio, with no desktop, phone or clipboard capture.

## What to check

- Launch from the app icon. **Keyboard setup** should reflect the current Android keyboard and microphone state, selected speech languages and missing download size. Check the picker, microphone denial, a language change and a download. **Finish later** should take you to settings and leave setup reachable. Verify the keyboard gear and permission shortcuts still open their intended pages.
- Tap **Battery optimization · Optional**. Check that Android opens the list with no change made automatically. Return without changing anything, then exempt the app and return. The row should disappear. Revoke the exemption and return to check that it reappears. Repeat on Android 10 and 14 or newer. The optional choice must never affect the four-step progress.

- Compare with the [vector study](../../docs/design/manual-v09.md) using proportions and visual hierarchy. Inspect 320, 360, 393, 420 and 432 dp in English and Persian. Verify number hints, readable glyphs, distinct modifiers, Space, globe, wave, accent Enter and independent borders. Check the smallest one-handed Persian layout. Hold an accented letter to reach both the variant and the digit. With Number row enabled the hints disappear.
- `pitchAndEdgeHits`, `oneHandHits` and `landscapeLetterHits` measure painted faces and native view rectangles. They dispatch root events at centers, shared boundaries and gutters and check exact editor output. In English, check the visual A/L inset and alignment of Z through M below S through K. In Persian, check eleven columns on every row, with چ and ژ directly before Delete.
- `rapidLetterTouches`, `driftCancelHoldAndDelete`, `rootSpaceGestures` and `persianDirectAndHeldLetters` cover two fingers, Shift, adjacent cells, jitter and cancellation, held variants, repeated deletion, punctuation and mixed letter/Space release order. These are deterministic synthetic coordinates. They do not measure a person's error rate.
- Check the four-column tray, pin and swap actions, pressed feedback, RTL arrows and Back. Review home groups, the Theme sample and permission and missing-file destinations. Check that navigating pages never starts a recording or download. Check Developer mode on and off.
- Clipboard opens cards without an editor action. Only an explicit tap requests Paste, Copy or Cut. Test opt-out across the panel and Text editing, plus private fields and Termux. No clipboard contents are needed.
- Check both Android entry points and their different opening panels, page switches while listening, Space tap, hold, slide and cancel, ordinary composition and review mode, permissions, lock, focus loss and keep-awake cleanup. Termux requires opt-in, an IME-only preview and separate one-line Insert. Check for zero interim writes, no automatic Enter, duplicate suppression and interruption safety.

- Stop during live corrections and check a single final commit with zero editor actions. Repeat with Enter and verify commit before one action or newline. Switch editors before delivery to check cancellation. Immediately restart recording and confirm a fresh recorder, one model, a distinct composing anchor and no residual reads from the old recorder.
- Check keyboard and PIN routing, decimal and signed flags, phone and date symbols and the optional 123 shortcut. Change Theme and Preferences and inspect the inert sample. Use only synthetic clips to verify the clipboard toolbar, redaction, expiry, image permissions and private-field suppression.

Report host view timings separately from device behavior. The simulated terminal does not exercise a real shell. Record any inconsistent speech replays separately from visual findings.

Run `python3 tests/views/web_paste.py` with Python Playwright and Chromium to check grouped numbers and four- and six-digit codes in ordinary, paste-aware and restrictive web inputs. This isolated receiving-app fixture uses synthetic data. Test actual Android browser dispatch and OEM behavior separately.

## Synthetic Compose fixture

With the host speech fixtures, host language JNI library and verified Gemma file prepared as described in [Development](../../docs/DEVELOPMENT.md), run the following before the view suite. The spoken-command test skips when this optional file is absent.

    ffmpeg -f lavfi -i "flite=text='Please write a short message to thank my friend for helping me with my new project.':voice=slt" -af "adelay=300,apad=pad_dur=0.6" -ar 16000 -ac 1 -f s16le .deps/smoke/command.pcm

The test runs an English voice request through the Android service, checks the editor before and after Insert, then checks Undo and zero send actions. A shorter synthetic request produced no recognized words in host testing. Test real microphones, short requests, multilingual output and Android keyboard selection separately on hardware.
