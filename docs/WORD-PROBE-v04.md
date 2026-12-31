# Isolated English words in Persian speech

**Decision for v0.4.0** — Keep the experiment in host tests. The only held-out success was a word also seen in development. Two matching English passes sometimes misheard a correctly recognized Persian word in the same way. There is no setting or extra decode in the keyboard.

## Evidence

The sample uses the first 20 rows without adjacent Latin words in the pinned [Perle-ai Persian–English metadata](https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/tree/main/data/persian_english). The first eight were used for development. The next twelve were held out by clip, with 36 isolated Latin tokens in 74.44 seconds (4.06–8.38 seconds per clip). Clips contain multiple separated targets. Speakers and vocabulary can overlap. Fourteen public [FLEURS Persian test recordings](https://huggingface.co/datasets/google/fleurs/tree/main/data/fa_ir) provided 205.14 seconds of Persian-only controls. Two controls share a sentence. The short clips and controls are separate from the two sustained-switch examples in [v0.3](VALIDATION-v03.md).

| Sample | Correct at intended position / proposed | Recall | False Latin words | Word edits before → after / reference |
| --- | ---: | ---: | ---: | ---: |
| Development | 3/4 | 3/25 | 1 | 36 → 34 / 109 |
| Held out | 1/1 | 1/36 (2.8%) | 0 | 46 → 45 / 175 |
| Persian only | 0/0 | — | 0 | 31 → 31 / 313 |

Fixed Persian produced no Latin words in these clips. The unmodified Auto router also produced no Latin words in the twelve held-out clips. Auto switched to English and back in row 15 and dropped words there. The table measures the experiment against the **fixed Persian stream**. No claim of general precision follows from one accepted held-out word.

Review of all five proposals found the following.

- Development rows 0, 2 and 14 recovered “feature”, “engagement” and “algorithm”. Row 3 proposed “beginning” for the correct Persian verb «بگیریم», losing the word including its ending.
- Held-out row 18 recovered “algorithm” between «این» and «جدید». The neighbors stayed intact. No other word changed. Fused words such as «سرورهاش» in row 16 and «رپورتهای» in row 36 were left alone. Nothing here establishes safe suffix handling for a future implementation.

## Method and repeat

1. Prepare the public model and JVM test environment with the [stream and routing checks](VALIDATION-v03.md#repeat). From the repository root run `python3 scripts/probe-words.py`. The harness checks model hashes and [fixture hashes](../tests/word-fixtures.sha256), converts the public clips with FFmpeg, and runs the production JNI on a host JVM. Re-score with `python3 tests/score_words.py build/probe.jsonl`.
2. [WordProbe](../tests/io/github/hoomanjcode/tinyasrkeyboard/WordProbe.java) collects final timed Persian words, honoring replacement events. The C API supplies times, text and optional join markers. It supplies no calibrated word confidence. For up to 12 non-joined spans of 0.20–1.00 seconds, decode English twice with 280 and 620 ms of surrounding audio on each side. Shift both hypotheses back to the source timeline.
3. Require one aligned English word in each window, with at least 120 ms overlap covering 25% of the Persian span and 60% of the English span. Require identical normalized English spelling of at least four letters, and reject a span followed by a joined piece. No dictionary, reference text or transliteration enters the decision.
4. [Scoring](../tests/score_words.py) freezes a minimum-edit alignment of the unmodified Persian words to normalized reference tokens. Count a hit only for an exact match at that aligned position. Inspect accepted substitutions and neighbors individually. Alignment is an evaluation proxy, without manually timed reference labels. Only a copy of the word list changes. The probe never edits a field, loads microphone audio or runs in the APK.

## Offline spelling follow-up · 0.9.1

This experiment uses the existing Persian hypotheses, with no second decode. Run
`python3 -B tests/score_words.py build/probe.jsonl --lexicon` after the original probe.
The original command still scores the two English windows. The saved probe used here
had SHA-256 `352f68877822a1e90ffd12e2e72553a54d36758afe78354198500ebf9d1714a0`.
A new recognition run can vary.

[The host filter](../tests/word_lexicon.py) builds a vocabulary from zero-based
rows 100–299 of the same pinned [Perle-ai metadata](https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/tree/main/data/persian_english).
It rejects overlap with scored rows by filename, audio identifier or exact transcript.
The vocabulary is specific to this corpus. Words and speakers can recur across splits.
The old held-out set was already used in prior analyses, so these numbers need independent replication.

The filter compares approximate consonants across scripts. It drops vowels, collapses repeats
and accepts only one unambiguous English spelling per key. A three-consonant trial on the
development clips confused “fund” with “find”. Requiring at least four left 145 keys.
Joined pieces and words preceding them are skipped. The scorer uses the same fixed alignment as above.

| Group | Recovered / targets | False replacements | Word edits before → after |
| --- | ---: | ---: | ---: |
| Development | 4 / 25 | 0 | 36 → 32 |
| Previously held out | 5 / 36 | 0 | 46 → 41 |
| Persian only | — | 1 | 31 → 32 |

The historical two-window method found 1 of 36. This spelling method found 5 of 36
(13.9%) but replaced a correct Persian word, «بازنویسی», with “business” on a
Persian-only clip. It missed 31 of 36 targets. Keep it outside the keyboard.
This test measures spelling substitutions in Persian output and says nothing about
speech switching in other language pairs.
