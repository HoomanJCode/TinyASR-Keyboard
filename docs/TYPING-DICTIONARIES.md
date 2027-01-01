# Downloadable typing dictionaries

The typing layout controls the keys and alphabet. The dictionary supplies typing candidates. Speech language packs are managed separately.

## Catalog and provenance

The app retains its bundled wordfreq 3.1.1 tables and Unicode Pinyin index. Every eligible layout points to a versioned pack with an exact byte count, SHA-256 digest, format, raw source URL and notice. On a new selection, the app checks the exact local bytes on a worker. Bundled packs and existing verified downloads satisfy that check offline. A missing or damaged pack can be installed from its pinned upstream URL. Existing enabled layouts continue to open with their available files even if a pack needs repair.

The 26 frequency-ranked assets cover 28 layouts. English (UK) shares the English table, and French (Canada) shares the French table. Pinyin uses a separate Unicode 16.0 Unihan-derived syllable-to-character index. The 27 packaged files total 1,104,830 bytes and each matches the exact raw file at the pinned public commit. The wordfreq tables retain their CC BY-SA 4.0 terms. The bundled Persian next-word supplement retains the Leipzig CC BY 4.0 attribution. Afrikaans and Croatian use individually downloaded headword lists.

[Versioned app catalog](../app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/TypingDictionaries.java) · [Pinned public assets](https://github.com/HoomanJCode/TinyASR-Keyboard/tree/4631e358d430ce85ce6e361b8b25b39c95ddf16e/app/src/main/assets)

| Layout | Source file | Bytes | Compressed or downloaded SHA-256 | Terms |
| --- | --- | ---: | --- | --- |
| Afrikaans | [LibreOffice af_ZA.dic](https://raw.githubusercontent.com/LibreOffice/dictionaries/79195b017e6d70151337856c59e7d13d311d6630/af_ZA/af_ZA.dic) | 1,214,886 | 8d806f90146059ea18b49c2352d188bd27dcc571a06815794facaa176aa5a5de | [Afrikaans upstream notice and LGPL 2.1 text](https://github.com/LibreOffice/dictionaries/blob/79195b017e6d70151337856c59e7d13d311d6630/af_ZA/README_af_ZA.txt) |
| Croatian | [LibreOffice hr_HR.dic](https://raw.githubusercontent.com/LibreOffice/dictionaries/79195b017e6d70151337856c59e7d13d311d6630/hr_HR/hr_HR.dic) | 731,819 | 9c517653968a69389ee240b658b12c9db3ea00ce5415086ab76ade5a725e469d | [Upstream GPL 2.0, LGPL 2.1 and MPL 1.1 options](https://github.com/LibreOffice/dictionaries/blob/79195b017e6d70151337856c59e7d13d311d6630/hr_HR/README_hr_HR.txt), surfaced as MPL 1.1 in the app |

The size and digest identify the original UTF-8 files at revision 79195b017e6d70151337856c59e7d13d311d6630. TinyASR does not bundle either file. Upon opening a verified file, TinyASR strips Hunspell flags, accepts lowercase Latin headwords up to 30 characters, normalizes them to NFC and reuses the in-memory prefix index. It reads neither affix tables nor morphological rules. The optional headword lists do not have corpus frequencies. They offer completions and can coexist with personal memory. Frequency-based automatic correction and AI correction choices require the existing ranked assets.

[Bundled wordfreq notice](../app/src/main/assets/Typing-NOTICE.txt) · [Persian index notice](../app/src/main/assets/Persian-NOTICE.txt) · [Pinyin data](TYPING-LAYOUTS.md#pinyin)

## Source evaluation

Wordfreq provides useful, normalized corpus frequencies at modest bundled sizes. Its supported language data reflects the available source corpora and can combine language varieties. A generic Serbo-Croatian frequency list would require a separate Croatian normalization and coverage check. The pinned LibreOffice dictionaries give explicit per-language catalogs and notices. They have good headword breadth, with case, compound and inflection support depending on the affix engine. TinyASR's import uses the headwords only.

The Afrikaans import retained 96,434 headwords. The Croatian import retained 51,203. Each matched 15 of 20 hand-selected spelling forms in a small lookup smoke test. Croatian misses included “svijetu” and “knjigama.” Afrikaans misses included “hulle” and “toekomstige.” The sample includes inflected forms to expose the limits of the importer. It does not estimate typing accuracy for either language.

The Leipzig Corpora Collection is useful for frequency and context, but a future pack needs an exact corpus edition, redistribution notice, normalization and script checks, and independent coverage tests. The inspected Swahili dictionary combines several external lists. Its published LGPL notice identifies those sources, but this audit did not establish the upstream rights chain for the exact list. Existing Swahili layout selections remain usable as letters. The picker identifies its unavailable dictionary.

[wordfreq 3.1.1](https://pypi.org/project/wordfreq/3.1.1/) · [wordfreq source notice](https://github.com/rspeer/wordfreq/blob/master/NOTICE.md) · [LibreOffice dictionary sources](https://github.com/LibreOffice/dictionaries/tree/79195b017e6d70151337856c59e7d13d311d6630) · [Leipzig Corpora Collection](https://wortschatz.uni-leipzig.de/en)

## Install and selection behavior

Open **Languages → Typing layouts** and choose your layouts. The dialog asks for confirmation before downloading the missing packs for newly chosen layouts. Existing enabled layouts stay active while a request downloads or is paused. The change takes effect when all required packs pass validation and the old selection still matches. If the old selection changed, the files remain available and Settings asks you to review the choices.

Use **Offline typing dictionaries → Manage typing dictionaries** to see pack format, byte count and source terms, check a locally packaged file or install a missing pack without enabling its layout. A backup restore uses the same readiness check for newly enabled layouts. If a pack is missing, the rest of the backup can be applied while the previous typing choices remain in place. Confirm the transfer separately to apply the saved layout choices and active language. A transfer uses the existing background service and progress notification. Both upstream URLs returned HTTP 206 with matching resume ranges in the host check. Resuming against a server that responds with a full file safely restarts from the beginning. Pause and cancel preserve partial bytes. The downloader verifies the exact size and digest before atomic promotion, and the worker rechecks the saved file before reading headwords. A damaged file can be downloaded again. Existing typing layouts and learned words stay usable.

Dictionary bytes stay in app-private storage. Switching languages never deletes them, and a settings backup does not include their bytes. Opening the source notice uses the browser. Speech and writing model files use their own catalogs.


## Host verification matrix

| Case | Expected behavior |
| --- | --- |
| English, Persian and another ranked layout offline | The bundled digests satisfy a new selection without a download. |
| English (UK) and French (Canada) | Each alias shares the exact base pack and its verified state. |
| Pinyin | The indexed data verifies and supplies selectable Hanzi for a typed syllable. |
| Missing ranked pack or Pinyin index | A new selection requires its exact downloaded file. Existing layouts and learned entries remain usable. |
| Missing Afrikaans and Croatian | Previous layouts stay active through partial downloads, checksum failure and cancellation. Both packs must be ready before enabling a selection that adds both. |
| Unresolved Swahili | The picker blocks a new addition. An already enabled Swahili layout remains usable for letters. |
| Backup restore | Existing settings and learned entries are retained according to the restore mode. Newly enabled layouts go through dictionary verification. |
