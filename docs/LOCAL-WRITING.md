# Local writing and predictions · work branch

See the [initial wireframe](design/local-writing.md) and [user guide](../README.md#optional-on-device-writing). The Android picker selects the initial panel. The final Writing tile offers two output languages. The proposed Persian target failed smoke testing.

See the [follow-up Persian checks](PERSIAN.md) for the optional word-pair aid, updated correction safeguards and separate held-out results. The original run below used only model predictions.

## Weights and execution

The APK contains an MIT-licensed [llama.cpp b7300](https://github.com/ggml-org/llama.cpp/tree/b7300) CPU bridge. [Build instructions upstream](https://github.com/ggml-org/llama.cpp/blob/b7300/docs/android.md). Each GGUF contains the corresponding tokenizer. The app uses that vocabulary for actual tokenization and detokenization. Writing uses Gemma user/model turns. Untrusted input is kept out of special-token syntax. Word inference uses a plain prefix without a chat template.

- [Gemma 3 1B IT](https://huggingface.co/google/gemma-3-1b-it) · [Pinned ggml-org Q4_K_M file](https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/blob/f9c28bcd85737ffc5aef028638d3341d49869c27/gemma-3-1b-it-Q4_K_M.gguf) · 806,058,240 bytes · [Gemma terms](https://gemma.ai/resources/terms/). SHA-256 `8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135`. Requires more storage and working memory than the 270M file.
- [Gemma 3 270M IT](https://huggingface.co/google/gemma-3-270m-it) · [ggml-org Q8_0 file](https://huggingface.co/ggml-org/gemma-3-270m-it-GGUF/blob/e7647be17ae1108f2f605ed061ca0608b171afff/gemma-3-270m-it-Q8_0.gguf) · 291,545,600 bytes · [Gemma terms](https://gemma.ai/resources/terms/) including [use restrictions](https://gemma.ai/resources/prohibited_use_policy/). SHA-256 `0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3`.

These are third-party conversions of instruction models. Weights are fetched directly from the named repositories only after confirmation, with HTTPS host restrictions, length and SHA-256 verification before an atomic move. No weights are redistributed here. A file's size and modification time identify a previously verified installation. Verification is automatic after changes. Repair downloads a fresh copy. The downloader has no editor input. The inference path has no network or clipboard interface and no prompt cache on disk.

A serial worker schedules voice and writing. Since 0.10.11 a private bound Android process owns the writing JNI runtime. A failed binding or disconnected runtime pauses automatic inference for that model while local typing continues. A successful explicit Writing request allows automatic inference again. Starting AI releases warm speech weights. Starting voice invalidates AI callbacks, requests native cancellation and queues model release before speech decode. Cancellation is cooperative at loading and CPU graph boundaries. A slow model load can still delay decoding. Only weights can be kept warm. A fresh context per inference limits prompts to at most 256 tokens, responses to 96 tokens, context to 512 and CPU threads to three. Predictions expire after four seconds and writing after 30 seconds at the next cancellation check. Low-RAM devices and those with less than 3 GiB total memory are excluded. The free-memory check reserves the system threshold plus the file size and 512 MiB. This heuristic cannot guarantee survival under Android memory pressure.

The optional model request waits 150 ms after editing and uses at most 96 UTF-16 units from the current prefix or recent context. Local candidates can appear immediately. The decoder ranks first-token candidates and extends up to six pieces to a word boundary. It can return fewer than three. This approximates whole-word ranking and may miss words that share an initial fragment. No prediction is committed without a tap. Writing snapshots guard editor identity, connection, selection, local text and visible state. Unsupported editors and composing spans fail closed. For an accepted change, Undo checks a fresh matching snapshot. Remote editors may transform or reject a commit. Android cannot make the cross-process check and write atomic.

## Historical synthetic comparison

The measurements below predate v0.10.9. Qwen is no longer a selectable model. Upgrades leave its downloaded file intact. Activation requires a verified Gemma file and an explicit **Use model** action, except when migrating a legacy Qwen selection to an already verified Gemma.

[Raw run](local-writing-results.txt) · [fixtures and runner](../tests/LanguageBench.java). One Linux x86_64 cloud run on AMD EPYC 9V45, JDK 17, CPU JNI, one JVM per model. The six independently written prompts per group withhold the last word. A hit means case-insensitive exact match in up to three filtered chips. Empty rows count as misses. These prompts are small and often ambiguous. They measure neither population accuracy nor semantic acceptability.

| Group | Qwen hits | Gemma hits |
| --- | ---: | ---: |
| English casual | 4/6 | 5/6 |
| English formal | 2/6 | 3/6 |
| Persian casual | 0/6 | 2/6 |
| Persian formal | 0/6 | 1/6 |
| Mixed | 1/6 | 2/6 |
| Total | 7/30 | 13/30 |

| Host measurement | Qwen | Gemma |
| --- | ---: | ---: |
| First prediction including load | 1,657 ms | 838 ms |
| Next 29, median / nearest-rank p95 | 289 / 1,322 ms | 373 / 740 ms |
| Peak process RSS including JVM and mappings | 747,092 KiB | 384,128 KiB |

Timings exclude debounce, Android IPC and UI. The benchmark reuses weights, unlike the default off setting. OS file caches, CPU contention and device architecture matter. Multiple warm requests exceeded a second. Avoid enabling predictions where repeated cold starts are disruptive.

| Writing smoke input | Qwen outcome | Gemma outcome |
| --- | --- | --- |
| She go to schol every day. | Corrected spelling and agreement | Same correction |
| من دیروز به مدرسه رفتمم. | No usable correction | No usable correction |
| See you tomorrow at | the park. | whispering trees. |
| فردا صبح برای | Arabic place name | No usable change |
| جلسه ساعت سه شروع می‌شود. → English | Added PM | Added PM |
| The train leaves at noon. → Spanish | Incorrect article | Changed the verb meaning |
| El tren sale al mediodía. → English | Correct | Correct |
| Concise work update | Shortened | Shortened |
| Formal file request | Polite rewrite | Polite rewrite |

The writing prompts were tuned with these examples, so treat them as functionality checks. Both models made material mistakes. Exploratory English-to-Persian trials on a train departure, a greeting and a file request yielded nonsense, echoes or explanations. The UI omits Persian output. Always review before applying.

## Reproduction and limits

1. Install CMake and Ninja alongside the project prerequisites. Cloud checks used CMake 4.5.2, Ninja 1.13.2, SDK 34 and NDK r29. The build downloads only the pinned runtime source for this feature.
2. To repeat host checks, review terms and manually place the two verified files in `.deps/` under their original names. Run `scripts/benchmark-language.sh`. The app and build never fetch these test inputs automatically.
3. Run `bash scripts/test.sh`. With the pinned Robolectric dependencies from `scripts/test-views.sh`, run `scripts/test-language-views.sh`. This compiles unsigned resources and drives the real Settings and keyboard classes with synthetic text, host JNI and simulated available memory.
4. Production Java transfers were separately exercised in isolated scratch for both models, including a second local hash verification and removal. Android Java compilation, D8 at minimum API 29, ARM64 and x86_64 NDK compilation and 16 KiB ELF alignment passed. Neither desktop performance nor resource-only view tests establish real phone latency, memory behavior or compatibility with every editor.

Pending release checks include a signed install with the existing key, live microphone overlap under pressure, low-RAM handling on a physical device, real download cancellation during connectivity loss and long-session battery impact. Preserve the existing development signing identity when preparing an update.

## v0.10.8 follow-up

The comparison used the same two digest-verified GGUFs and CPU JNI bridge. It exercised synthetic English, Persian, mixed Persian–English and Spanish prompts for next-word prediction, correction, continuation, rewriting, translation and Voice Compose instructions. A smaller French-to-Spanish probe checked behavior outside the main fixture languages. The output stayed local. The quantizations differ between models, so these runs cannot isolate the effect of quantization.

| Expected next word in top three | Gemma | Qwen |
| --- | ---: | ---: |
| English | 4/5 | 4/5 |
| Persian | 1/5 | 0/5 |
| Mixed | 1/5 | 2/5 |
| Spanish | 2/5 | 1/5 |

Median warm prediction latency ranged from about 56–86 ms for Gemma and 103–267 ms for Qwen across these small groups. The isolated host processes peaked at about 371 MiB and 633 MiB RSS including JNI and JVM. A separate Qwen keyboard UI run hit the cloud resource limit. These figures exclude Android UI and do not measure phone latency or usable peak device RAM.

Reviewed samples still exposed meaningful errors. Both models changed the Friday deadline in «لطفاً فایل PDF را تا جمعه بفرست.» or invented details. Gemma added PM to an ambiguous Persian time. On Spanish completions Qwen produced a coherent suffix more often in this small probe. Spanish Compose worked on a ten-minute arrival note with both models. Gemma's Persian thank-you draft contained unrelated script, and the mixed-language request to ask Ali for a PDF still produced unusable output. The tested alternative source-neutral translation and localized Persian instructions did not consistently improve these tasks.

The retained correction change is limited to Latin-script input with Gemma. It kept the existing school sentence correction, fixed “Two book are on my desk” and “I dont have the adress” on separate fixtures, and corrected “Mis amigo viven aquí”. It also changed “receives” to “received” on one fixture and left a Spanish missing accent untouched. Warm median correction time was 116 ms before and 117 ms after for Gemma on these fixtures. The Qwen prompt is unchanged. The existing verified delimiters are still used, including Qwen’s empty thinking block, Gemma’s turn markers, vocabulary-based end-of-generation and whole-word candidate checks. The 48-token prediction prompt and 256-token writing prompt ceilings remain in place. An unfinished generation is discarded. The GGUF metadata identifies Qwen’s BPE tokenizer and Gemma’s SentencePiece tokenizer, with beginning-of-sequence enabled only for Gemma. A profiled Gemma correction used 37 input tokens and decoded the single invalid token before the prompt change. The revised prompt used 34 input tokens and decoded seven for the usable correction. The extra decode time reflects the complete result.

Correction proposals now reject large edits and changes to decimal digits across scripts. Same-language rewrites reject script switches, and Compose rejects unexpected writing systems. Translation previews reject changed explicit digits and echoed source text after removing common translation labels. These safeguards catch obvious unusable proposals. A preview can still alter tense, names, facts, the language within a shared writing system, or numbers written as words. Apply only after reading the preview. Persian as a translation destination remains unavailable.

For practical Persian typing, keep local dictionary and learned-word suggestions available independently of the language model. For dependable Persian–English translation, a dedicated bidirectional setup is a better candidate to evaluate separately. HPLT publishes separate CC BY 4.0 Marian checkpoints for [Persian to English](https://huggingface.co/HPLT/translate-fa-en-v2.0-hplt) and [English to Persian](https://huggingface.co/HPLT/translate-en-fa-v2.0-hplt). A compatible mobile build, quality on casual and mixed text, model footprint and phone latency would need validation. [CTranslate2 documents Marian conversion](https://opennmt.net/CTranslate2/guides/marian.html). Those checkpoints were not downloaded or added.


## Gemma 3 1B verification

The pinned 806,058,240-byte Q4_K_M file loaded in the app's native bridge on the Linux host. Keyboard tests used an Android host editor and synthetic text. English prediction and correction, a mixed Persian–English message translated to English, and a short English Compose draft worked through preview and explicit insertion. The mixed translation kept Friday and the PDF request. Some correction requests in Persian and Spanish returned English and were rejected by the script guard. Spanish Compose could still return English. Model outputs can also change details within the same writing system. The app keeps those outputs in a reviewable draft and rejects multi-line explanations in sentence continuations.

A cold English next-word request took about 0.73 seconds. Warm next-word requests on these examples took about 0.17–0.29 seconds. The isolated Java/native test peaked at about 942 MiB RSS including the model mapping and runtime. The earlier 270M measurements used the same native bridge on a separate host run and were about 0.44 seconds cold with a peak around 371 MiB. These are small host probes. They do not establish Android phone latency or memory requirements.

Downloaded files remain in the app's persistent private storage when changing models. Switching keeps each artifact's verification state separate and releases the previous runtime from memory when appropriate. If local metadata changes, the app checks the existing file before activation. Repair and Remove require explicit actions.
