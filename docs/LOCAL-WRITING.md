# Local writing and predictions · work branch

See the [initial wireframe](design/local-writing.md) and [user guide](../README.md#optional-on-device-ai--experimental-work-branch). The input view still starts with voice. The final Writing tile offers two output languages. The proposed Persian target failed smoke testing.

See the [follow-up Persian checks](PERSIAN.md) for the optional word-pair aid, updated correction safeguards and separate held-out results. The original run below used only model predictions.

## Weights and execution

The APK contains an MIT-licensed [llama.cpp b7300](https://github.com/ggml-org/llama.cpp/tree/b7300) CPU bridge. [Build instructions upstream](https://github.com/ggml-org/llama.cpp/blob/b7300/docs/android.md). Each GGUF contains the corresponding tokenizer. The app uses that vocabulary for actual tokenization and detokenization. Writing uses Qwen chat markers with an empty thinking block or Gemma user/model turns. Untrusted input is kept out of special-token syntax. Word inference uses a plain prefix without a chat template.

- [Qwen3 0.6B](https://huggingface.co/Qwen/Qwen3-0.6B) · [Unsloth Q4_K_M file](https://huggingface.co/unsloth/Qwen3-0.6B-GGUF/blob/50968a4468ef4233ed78cd7c3de230dd1d61a56b/Qwen3-0.6B-Q4_K_M.gguf) · 396,705,472 bytes · [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0). SHA-256 `ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a`.
- [Gemma 3 270M IT](https://huggingface.co/google/gemma-3-270m-it) · [ggml-org Q8_0 file](https://huggingface.co/ggml-org/gemma-3-270m-it-GGUF/blob/e7647be17ae1108f2f605ed061ca0608b171afff/gemma-3-270m-it-Q8_0.gguf) · 291,545,600 bytes · [Gemma terms](https://gemma.ai/resources/terms/) including [use restrictions](https://gemma.ai/resources/prohibited_use_policy/). SHA-256 `0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3`.

These are third-party conversions of instruction models. Weights are fetched directly from the named repositories only after confirmation, with HTTPS host restrictions, length and SHA-256 verification before an atomic move. No weights are redistributed here. A file's size and modification time identify a previously verified installation. Verify / repair recomputes its digest. The downloader has no editor input. The inference path has no network or clipboard interface and no prompt cache on disk.

One serial worker serves voice and language decoding. Starting AI releases warm speech weights. Starting voice invalidates AI callbacks, requests native cancellation and queues model release before speech decode. Cancellation is cooperative at loading and CPU graph boundaries. A slow model load can still delay decoding. Only weights can be kept warm. A fresh context per inference limits prompts to 384 tokens, responses to 96 tokens, context to 512 and CPU threads to three. Predictions expire after four seconds and writing after 30 seconds at the next cancellation check. Low-RAM devices and those with less than 3 GiB total memory are excluded. The free-memory check reserves the system threshold plus the file size and 512 MiB. This heuristic cannot guarantee survival under Android memory pressure.

The prediction request waits 180 ms after editing and uses at most 96 UTF-16 units before a space. The decoder ranks first-token candidates and extends up to six pieces to a word boundary. It can return fewer than three. This approximates whole-word ranking and may miss words that share an initial fragment. No prediction is committed without a tap. Writing snapshots guard editor identity, connection, selection, local text and visible state. Unsupported editors and composing spans fail closed. For an accepted change, Undo checks a fresh matching snapshot. Remote editors may transform or reject a commit. Android cannot make the cross-process check and write atomic.

## Synthetic comparison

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
