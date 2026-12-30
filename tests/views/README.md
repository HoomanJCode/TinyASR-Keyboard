# Android view checks for 0.9

Run from the repository root on Linux with the existing SDK, Java 17, host compiler, cached test dependencies and public replay fixtures. Use the [build, host JNI and replay commands](../../docs/VALIDATION-v07.md#repeat) through the last routing check. Set `VIEW_DEPS` to the populated Robolectric cache. Confirm the catalog, JNI libraries and signing certificate match 0.8.0, the manifest says 0.9.0 (9), both ABIs are present and `zipalign -c -P 16 4` passes.

## One view run

`scripts/test-views.sh` runs the Android-view suite and draws each fixture into a temporary bitmap. The default path recycles every bitmap without writing any screenshots. To inspect the fixtures during the same suite, use the following in a local Python process **in place of** the standalone view command.

```python
from runpy import run_path

render = run_path("tests/views/preview.py")["render"]
frames = render("""
    type-360-en-dark borders-fa-light type-393-fa-light type-432-en-dark
    compact-fa numbers-fa tools-360-en-dark clipboard clipboard-dark clipboard-rtl
    settings-home-dark settings-voice-typing-dark settings-theme-light settings-theme-rtl
    settings-languages-light settings-models-light settings-missing-files
    settings-clipboard-dark settings-preferences-light settings-about-dark
    voice-360-en-light live-fa paused-en-dark termux-review termux-review-fa
""".split())
```

`frames` maps fixture names to PNG bytes in memory. Inspect locally and discard after review. The optional reader uses a private Linux FIFO. Only the host test process emits fixture frames. It uses generated fields, simulated editor actions and public audio, with no desktop, phone or clipboard capture.

## What to check

- Compare with the [vector study](../../docs/design/manual-v09.md) using proportions and visual hierarchy. Inspect 360, 393 and 432 dp in English and Persian. Verify number hints, readable glyphs, distinct modifiers, Space, globe, wave, accent Enter and independent borders. Check the smallest one-handed Persian layout. Hold an accented letter to reach both the variant and the digit. With Number row enabled the hints disappear.
- Check the four-column tray, pin and swap actions, pressed feedback, RTL arrows and Back. Review home groups, the Theme sample and permission and missing-file destinations. Check that navigating pages never starts a recording or download. Check Developer mode on and off.
- Clipboard opens cards without an editor action. Only an explicit tap requests Paste, Copy or Cut. Test opt-out across the panel and Text editing, plus private fields and Termux. No clipboard contents are needed.
- Check voice-first reopening, page switches while listening and paused, Space tap, hold, slide and cancel, ordinary composition and review mode, permissions, lock, focus loss and keep-awake cleanup. Termux requires opt-in, an IME-only preview and separate one-line Insert. Check for zero interim writes, no automatic Enter, duplicate suppression and interruption safety.

Report host view timings separately from device behavior. The simulated terminal does not exercise a real shell. Record any inconsistent speech replays separately from visual findings.
