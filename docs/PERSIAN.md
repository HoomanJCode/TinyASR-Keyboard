# Persian suggestions and writing

## What changed

Turn on **Settings → On-device AI → Persian dictionary aid** together with **Next-word suggestions**, a verified local instruction model and the Persian letter layout. Only a prefix ending in Arabic script qualifies. The keyboard normalizes NFC and Arabic forms of kaf and yeh on the lookup and prediction copy. It retains Persian half spaces (U+200C). This never changes the source editor text.

The aid takes up to two candidates from the last two words or, on a miss, the last word. Chips marked **واژه‌نامه** are dictionary results. They can be tapped before model inference completes. Distinct model suggestions fill the remaining positions, up to three total. Existing results stay in place. All chips use the same stale-editor and visibility checks. The index is immutable, loaded on the decoder worker after memory and model checks, and released alongside the model on voice use, disable, dismissal, input change or memory pressure. No user history, remote lookup or additional model is involved.

The feature defaults off. The data favors formal usage. Ordinary conversation still has poor results and a model can choose a word from another language. The model correction preview now rejects large changes to Persian input (more than 20% character distance, allowing one edit), changes to digits and loss of the script. Small mistakes can still get through. Review every proposal. Translation **into** Persian stays disabled.

## Tokenizer and prompt checks

The [token probe](../tests/persian/tokens.cpp) opened both exact, hash-checked [GGUF files](LOCAL-WRITING.md#weights-and-execution) in vocabulary-only mode with the production llama.cpp library. Role markers and the Persian string `می‌روم که کتاب بخوانم.` round-tripped, including U+200C. The turn terminators were recognized as end-of-generation tokens. The inference code tests this before emitting a token.

- [Qwen template](https://huggingface.co/Qwen/Qwen3-0.6B/blob/main/tokenizer_config.json) uses no automatic BOS or EOS, user and assistant markers 151644/151645 for turn start/end, and the empty thinking block with two newlines inside and after it. This is the no-thinking generation prefix. It uses tokens 151667 and 151668.
- [Gemma template](https://huggingface.co/unsloth/gemma-3-270m-it/blob/main/tokenizer_config.json) uses one automatic BOS (2), user/model turn markers 105/106 and no automatic trailing EOS. The GGUF lists EOS 1 and also recognizes 106 as an end-of-generation token.

Prediction consumes the raw preceding text with special-token parsing disabled. Writing uses instruction turns. The development comparison kept greedy decoding fixed. On ten prompts the raw prefix and the Persian label cue both hit 3/10 with Gemma and 3/10 with Qwen. Asking for one word in Persian yielded echoes, explanations or blanks. On two development corrections, Gemma fixed one with the English instruction. The Persian instruction fixed neither for either model. Neither instruction yielded useful Persian translations. See [Gemma](../tests/persian/gemma-development.txt) and [Qwen](../tests/persian/qwen-development.txt).

## Held-out results

The [fixtures and protocol](../tests/persian/plan.md) were committed before evaluation. All 36 synthetic next-word prompts are counted. A hit requires the actual held-out word in the first three chips after normalization. Mixed prompts end in Latin text, so the dictionary intentionally did not activate. This small sample measures exact matches and includes common expressions. It cannot predict general accuracy.

| Group | Gemma alone | Gemma with aid | Qwen alone | Qwen with aid | Dictionary alone |
| --- | ---: | ---: | ---: | ---: | ---: |
| Persian casual | 1/10 | 1/10 | 1/10 | 1/10 | 0/10 |
| Persian formal | 4/10 | 8/10 | 2/10 | 8/10 | 8/10 |
| English | 6/8 | 6/8 | 5/8 | 5/8 | Inactive |
| Mixed | 4/8 | 4/8 | 3/8 | 3/8 | Inactive |
| All | 15/36 | 19/36 | 11/36 | 17/36 | 8/36 |

The gains on formal Persian came from the dictionary. For example, both models missed the expected last word of «با عرض سلام» and the table offered «سلام». Both missed «مراقب خودت باش» even with assistance. For Persian correction, Gemma repaired one of two errors, Qwen neither. On the third, already-correct sentence Gemma dropped punctuation and Qwen abstained. One Qwen proposal removed a half space while leaving the grammar error. All four English-to-Persian probes failed on each model, including the prohibition against sending a message. No translation was applied.

| Host measurement | Gemma | Qwen |
| --- | ---: | ---: |
| First prediction with weights loading | 707 ms | 1,251 ms |
| Next 35, median / nearest-rank p95 | 87 / 323 ms | 362 / 1,424 ms |
| Index load separately | 54.4 ms | 29.3 ms |
| 20 index lookups, median | 116 µs | 111 µs |
| Peak JVM process RSS | 391,376 KiB | 754,644 KiB |

One x86_64 Linux cloud run, JDK 17, AMD EPYC 9V45 CPU, three inference threads, fresh JVM per model with weights reused between prompts. The timing includes predictions and candidate merging, excludes the 180 ms debounce, UI and IPC. Default cold starts can be much slower than repeats. This is not a phone benchmark.

## Reproduce and verify

- After [the host setup](LOCAL-WRITING.md#reproduction-and-limits), run `scripts/benchmark-persian.sh --development` for variants and `scripts/benchmark-persian.sh` for the held-out set. [Raw held-out output and token IDs](../tests/persian/held-out.txt).
- The optional table ships as `fa-pairs.gzip`. [WM Keyboard's source and licensing notes](https://github.com/wasi-master/wmkeyboard-data/blob/ab9ae3129bc074e602ae0ab42fe3859ca7664748/data/README.md) attribute the original Persian pair counts to the Leipzig Corpora Collection, Iranian Persian web 2019 (×3) and Persian news 2024 (×1), under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Attribution and changes are in [the packaged notice](../app/src/main/assets/Persian-NOTICE.txt) and in Settings. The separate frequency dictionary and v2 lists are excluded.
- To rebuild the table, place [fa_bigrams.txt.gz](https://github.com/wasi-master/wmkeyboard-data/blob/ab9ae3129bc074e602ae0ab42fe3859ca7664748/data/fa/fa_bigrams.txt.gz) (876,953 bytes) and [fa_trigrams.txt.gz](https://github.com/wasi-master/wmkeyboard-data/blob/ab9ae3129bc074e602ae0ab42fe3859ca7664748/data/fa/fa_trigrams.txt.gz) (519,428 bytes) under `.deps/fa`. Run `python3 scripts/persian-index.py`. The script verifies both SHA-256 values and counts of 150,000 and 75,000 rows before conversion. The compressed output is 242,615 bytes and expands to 1,022,965 UTF-8 bytes.
- `bash scripts/test.sh` verifies all 39,583 keys and safeguards. `scripts/test-language-views.sh` drives the real Settings and input views on Robolectric API 34 with host JNI, including dictionary attribution on chips, stable slots, switching layouts, tapping, stale cursor rejection, missing model and protected fields. SDK 34 Java compilation and D8 with minimum API 29 passed. Signed installation, physical device performance and microphone overlap still require device checks.
