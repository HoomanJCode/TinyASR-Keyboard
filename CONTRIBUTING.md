# Contributing

Thanks for helping improve TinyASR Keyboard. Contributions to documentation, Android UI, speech routing, layouts, language data and tests are welcome. Please open an issue to discuss a large feature or a new data source before investing in implementation.

## Before you start

Read the [user guide](docs/USER-GUIDE.md), [development notes](docs/DEVELOPMENT.md), [privacy design](docs/DESIGN.md) and the relevant validation report. Use a current checkout and a feature branch. Keep each commit focused and explain the user-visible change or the reason for a test or documentation change.

The documented build environment is Linux x86_64 with JDK 17, Android SDK 34, Build Tools 34.0.0, NDK r29 and Rust 1.101.0 for both Android targets. `scripts/setup-android.sh` installs the pinned Android and Rust tools under ignored `.deps/`. The host also needs a C/C++ compiler, CMake, Ninja, Bash, Python 3 and standard archive/network tools. Maven and ffmpeg are used by some test paths. See [development setup and commands](docs/DEVELOPMENT.md).

## Make a change

- Preserve the voice-first flow. Recording begins from a visible microphone tap. Keep speech downloads explicit and preserve current selection, protected-field and privacy checks.
- Use the existing source structure and Java conventions. Keep UI labels short and accessible. Do not introduce libraries or background work without documenting their size, lifecycle and network behavior.
- For Android changes, consider Android 10 through the current supported SDK, both ARM64 and x86_64, RTL layouts, narrow screens, keyboard visibility and memory pressure.
- For speech languages, identify the actual available catalog codes and shared detector requirements. Add model source, license, checksum and size through the catalog workflow. Do not claim untested languages work equally well.
- For typing layouts, keep the layout definition in `TypingLayouts.java` and update layout documentation. Test glyph placement, RTL behavior, key alternates and number routing.
- For language-model or dictionary data, keep weights out of Git and the APK. Add only assets whose terms permit the intended distribution. Include attribution and modification details. Distinguish tested language pairs from unsupported or untested ones. Keep model downloads explicit and verify exact size and digest.
- Keep sample text synthetic or use clearly licensed public fixtures. Never add private recordings, transcripts, editor content, credentials, signing keys or machine-specific paths.

## Run checks

Start with:

```bash
bash scripts/test.sh
```

For Android views, prepare the build and test dependencies, then run `scripts/test-views.sh`. Use the narrower checks documented in [DEVELOPMENT.md](docs/DEVELOPMENT.md) when changing routing, native inference, the dictionary or UI. Run the Android build when changes affect app code, resources, native libraries or packaging. If a required input is unavailable, state which check could not run and why.

For language features, report the language and script, exact test prompts and scoring rule, model or data revision, device/host, latency, memory and limitations. Keep development and held-out examples separate. A small sample is useful for regression checks, not a broad quality claim.

Before committing, review the diff, run `git diff --check`, confirm generated files and secrets are absent, and update relevant documentation. Tests should not access a developer’s clipboard, account or private editor content.

## Language data and licenses

The speech catalog, manual keyboard layouts, optional word-pair data and optional language models have separate sources and terms. Verify each source independently. Record exact upstream revision, file name, size and digest for downloaded assets. Keep license and attribution notices next to redistributed data. Check whether a source permits modification and redistribution, and whether attribution or share-alike obligations apply. Do not infer a corpus license from the keyboard app’s license.

The bundled Persian pair table is derived from the WM Keyboard data repository’s Leipzig Corpora Collection counts and includes its CC BY 4.0 attribution in `app/src/main/assets/Persian-NOTICE.txt`. Follow that notice if changing or regenerating it. The English-to-Persian writing target remains disabled based on the current evaluation. A contribution should not enable it without independent evidence that changes the existing quality conclusion.

## Pull requests and issues

A pull request should include:

1. What changed and who benefits.
2. The exact tests and build commands run, with outcomes.
3. Screenshots only when a UI change needs them, using synthetic content.
4. Any new download, asset, permission, license or compatibility impact.
5. Known limitations and follow-up work.

Use a clear title, link the relevant issue and keep unrelated cleanup separate. Be kind and specific in review. Report reproducible problems with Android version, device class, selected languages and steps. Do not include private text or audio in issues.
