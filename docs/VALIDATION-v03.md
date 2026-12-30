# Language switching: v0.3.0 evidence

The Android microphone worker and Linux test replay exercise the same Java router and C/JNI entry points from pinned TinyASR / TinyLID, not a cloud API. The causal strategy follows [TinyASR-Switch, c5cfb21](https://github.com/HoomanJCode/TinyASR-Switch/tree/c5cfb217a3ce127cff7d2f58b6c14a817aecadf1). A 2.4-second window advances every 0.4 seconds. Two matching votes of at least 0.20 select a language. The router holds back at most one window, prefers nearby pauses, sends strictly disjoint PCM regions to one recognizer at a time, and rolls native sessions at 60 seconds. Finalized regions are prepended only once; one Android composing span remains replaceable until Stop. Single-language mode bypasses TinyLID and the lookback. Silence does not create a multilingual recognizer. An explicit cancel discards pending audio without flushing it.

## Speech comparison on the cloud CPU, using production JNI

Two naturalistic examples from the [Perle-ai Persian–English corpus](https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch). Fixed = same live recognizer forced to Persian. The rows, compressed speech, metadata, model files and detector used by the repeat command below are hash-pinned.

| Recording | Fixed → auto routes | Word edits / reference words, fixed → auto | English reference tokens recovered, fixed → auto | Input before first draft, fixed → auto |
|---|---|---|---|---|
| 92 (17.02 s) | fa → fa / en / fa | 16/37 → 3/37 | 0/13 → 13/13 | 1.4 → 4.0 s |
| 163 (13.06 s) | fa → en / fa | 10/30 → 1/30 | 0/9 → 9/9 | 1.0 → 4.4 s |

English matches use the intersection of token counts; word edits use normalized-word Levenshtein distance. Two selected examples do not establish population accuracy. The duration above is audio received, not wall-clock handset latency.

**Different pair:** the [French and German test recordings](https://github.com/wudale/whisper-asr-server/tree/f86a51a04e5c9e6b82dc9f22c01ada4cb8c40c5f/samples) were concatenated FR–DE–FR with 0.4-second gaps (15.47 s total). Auto returned FR / DE / FR with the expected German sentence in the middle; fixed French produced incorrect words there. First drafts occurred after 2.8 and 0.4 seconds respectively. This is a concatenated-clips smoke check, not an organic bilingual conversation or a scored accuracy benchmark.

**Limits:** very fast/short switches, accented speech, languages outside the selected set, and acoustically indistinguishable writing variants remain limitations. More than one language costs compute and delays early drafts. There is no single-word detection guarantee. Selecting a single speech code disables routing and does not require the detector. Android support is ARM64 and x86_64, API 29+. No real Samsung microphone, end-to-end live handset timing or production Play approval is established.

## Repeat

1. Build the APK with `scripts/setup-android.sh` and `scripts/build.sh`.
2. Run `scripts/prepare-test-audio.py`, `scripts/test.sh`, then `scripts/test-stream.sh .deps/smoke/en-fa.tzf .deps/smoke/silero_vad.onnx .deps/smoke/jfk.pcm en country`.
3. With Python 3 and FFmpeg, run `scripts/benchmark-routing.py`. Only publicly hosted test speech and pinned model bytes are fetched into the ignored test directory. Nothing from a user's phone is requested.
4. For handset verification: allow the microphone; select **fa + en**, download the listed files, then use airplane mode. In the test field dictate a Persian clause, an English sentence and a Persian clause; wait for the mic to listen, observe drafts, stop, and expect one final insertion. Repeat with a single spoken language, no speech, cancel, switching fields, and Voice only's editing row. Check that changing typing layouts does not alter speech selection. Diagnostics are opt-in under **Advanced → Developer mode**.
