# Typing candidates and model limits

The horizontal suggestion bar holds up to ten words and scrolls in either layout direction. For an editor snapshot, local choices start at 94 for a contextual personal pair, 92 for a bundled contextual pair, 88 for a word-list match, and 82 for a learned prefix match. The source rank subtracts four points per position. A confirmed spelling or accepted word adds up to ten points. A matching personal bigram or trigram adds up to fourteen contextual points. The rank normalizes spelling for deduplication.

The same evidence can raise a model candidate. A model answer starts at 75 and receives a bounded word-list frequency adjustment and the same learned and contextual adjustments. These scores express relative priority. A prefix completion must match the literal prefix and the active word list. An attested answer can take the third position when it scores at least as high as the held local candidate. A weaker answer can appear in overflow. If the answer takes longer than 900 milliseconds, the held local candidate can take the early position and a later answer can fill an available overflow slot. Displayed chips and their touch targets stay in place. A tap must still match the originating connection, field, selection, and surrounding text.

A successful, explicit selection can record the chosen word under the current language. Nearby editor text can contribute to a persisted word pair only when it matches words typed by TinyASR in that session. Manual corrections retain their existing confirmation and privacy checks. Protected editors, practice text, clipboard-originated edits and untapped suggestions do not enter this learning path. Android apps are responsible for marking confidential fields.

The [wordfreq tables](../app/src/main/assets/Typing-NOTICE.txt) cover [28 layouts](TYPING-LAYOUTS.md). Local word-pair learning stores up to 256 pairs and counts by layout. Turn it off or clear it in Preferences. Developer mode distinguishes dictionaries, personal memory and model output by color and accessibility labels. The bundled Leipzig table supplies Persian word pairs automatically with Word suggestions. The model's prefix continuations must form a complete word in the active list. Both learned pairs and model predictions can be wrong. The two automatic correction settings run local geometry and dictionary checks independently of suggestions. A ready local model can optionally veto a Space correction within 600 ms if the exact post-edit snapshot still matches. That review chooses only between the original and corrected forms. A neighbor correction uses physically adjacent keys and a strong dictionary match. A clear edge tap can be corrected immediately. A normal tap can keep geometry evidence until the word ends. The dictionary correction path requires a token of four through 24 letters. The keyboard requests the enabled layout’s bundled dictionary on the worker when the input service starts, when an eligible editor opens, and when a layout changes. A word that ends before the dictionary is ready is left literal. Loading never revises committed text. A real cursor or selection change invalidates the associated touch evidence. Word autocorrection also considers nonadjacent substitutions, missing or extra characters, and swaps at word boundaries. Both preserve known words and plausible prefixes and skip protected fields, URL fields and tokens shaped like identifiers. Ordinary words in unmarked fields can still be ambiguous. Backspace can undo the most recent correction.

## Budgets

| Operation | Maximum input | Maximum output |
| --- | ---: | --- |
| Prefix and next-word candidates | 48 tokens | 36 decoded tokens across branches, up to six per branch and three complete candidates |
| Continue writing | 256 tokens | 36 tokens |
| Correct, rewrite and Compose | 256 tokens | 80 tokens |
| Translate | 256 tokens | 96 tokens |

Candidates use at most 96 UTF-16 code units from the editor. The native tokenizer can discard earlier words if the input exceeds the token budget. It discards at whitespace and retokenizes the remaining text. Explicit writing rejects an over-budget prompt or an output that stops mid-proposal. The Gemma role markers are preserved. The model weights may stay warm when opted in and memory permits. The token cache belongs to one request and is released after it, including on cancellation.

## Historical cloud host results

The same short synthetic fixtures from `tests/LanguageBench.java` ran on the AMD EPYC cloud CPU before and after the change. Timings are single-run medians in milliseconds with weights already loaded for the warm rows. The host was also running build work. These figures do not measure phone latency or prove a speedup for short prompts.

| Model | Warm next-word input / decode tokens | Warm next-word prefill before → after | Warm next-word wall time before → after | Writing wall time before → after | Peak process RSS after |
| --- | --- | ---: | ---: | ---: | ---: |
| Gemma 3 270M IT Q8_0 | 4 / 3 | 22 → 21 | 76 → 67 | 200 → 147 | 375 MiB |
| Qwen3 0.6B Q4_K_M | 4 / 3 | 31 → 30 | 131 → 158 | 368 → 275 | 729 MiB |

Top-three results were unchanged on the 30 next-word fixtures. Gemma matched 8/12 English, 3/12 Persian and 2/6 mixed targets. Qwen matched 6/12 English, 0/12 Persian and 1/6 mixed. Both corrected the English spelling and grammar fixture. Neither returned an accepted correction for the Persian one. Each returned a reasonable English translation of one Persian sentence. The Qwen Spanish smoke output retained a grammatical error and one Persian continuation changed language. These are examples, with no broad translation accuracy claim. Translation to Persian remains unavailable.

In two stress prompts, Gemma input counts dropped from 69 to 48 and from 75 to 3. Qwen dropped from 112 to 46 and from 56 to 2. The shortest retained context can remove useful material. On six exploratory prefix fixtures, real model completions included invented forms and some unrelated but valid words. The app keeps the faster local candidates in place and filters model prefix answers against the word list before showing them.

For the host benchmark, supply only the pinned model files as described in [LOCAL-WRITING.md](LOCAL-WRITING.md). Run `TINYASR_LANGUAGE_PROFILE=1 scripts/benchmark-language.sh` for input, decode, prefill and elapsed counters. The counters are compiled only into the host benchmark build. Remove that flag when rebuilding normal host libraries.
