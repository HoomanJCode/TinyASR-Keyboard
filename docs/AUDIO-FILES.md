# Audio imports and Tools gestures

## Source and verification

This private branch starts at 4631e358d430ce85ce6e361b8b25b39c95ddf16e. The supplied private integration bundle instead ends at 34c84b8eea4b40ad90723fda7dac950a30e52e19. Both contain the identical Git tree 542abb459d47c4736e5876b0c9b5cf06ef41f6c7. The latter history is preserved separately in the delivery bundle. No app version change, APK, signing, installation, public push or model download is part of these changes.

## Import

1. In an ordinary text input, open **Tools**. Swipe to **Transcribe audio file** (usually page two, page three with three columns and Writing enabled). The document and waveform icon can also be pinned. Persian system locale shows **تبدیل فایل صوتی به متن**.
2. Choose one local audio document. Android grants temporary read access. This feature requests no additional permissions. It uses neither the microphone nor network upload. It makes no private file copy and never edits or deletes the input. Leave the progress panel visible. Cancel or leave it to discard the job. Cancellation invalidates the return immediately. A provider, decoder or native call already running may take time to return before final resource release.
3. The picker can close the IME. The automatic attempt requires the same surviving input session, editor object, connection, package, field, options, collapsed selection and matching bounded surrounding text. A restart, selection notification, composition, expiry, visibility loss on return, protected input or detected change prevents automatic insertion. The origin guard expires after two minutes and the return waits at most eight seconds for visibility. Android cannot guarantee editor identity across a restart. An editor can also reject or modify inserted text.
4. If the text did not go in, place a cursor in the desired eligible field and choose **Tools → Review transcript** (**مرور متن**). Review, then **Insert**, **Copy** or **Clear**. Insert checks the displayed destination again and never intentionally replaces a selection. Copy is available only with clipboard actions enabled. It explicitly replaces the system clipboard and marks the item sensitive. Android and other apps determine how they handle that flag. Only this deliberate export leaves the private review for the clipboard. TinyASR excludes the paste from personal corrections and excludes sensitive copies from its history. Clear removes the in-process result, leaving any already exported system copy alone. Pending text expires after five minutes and is lost on process death. Password, private-learning, terminal and non-prose fields are excluded.

## Data path

The non-exported, secure Activity uses ACTION_OPEN_DOCUMENT with CATEGORY_OPENABLE, EXTRA_LOCAL_ONLY and audio/*. Only a content URI and a seekable bounded descriptor are accepted. The byte-range offset is honored. A provider may be unavailable or expose only a pipe, in which case choose a locally saved file. The app does not request a persistent grant.

The verified baseline is little-endian RIFF/WAVE PCM16, mono or stereo. The reader validates chunk lengths and frame alignment. A single compressed audio track is attempted only when MediaExtractor recognizes an allowed audio MIME, no encryption is reported, MediaCodec supplies a decoder, and the decoded sample layout is supported. MP3, AAC in M4A, Vorbis/Opus in Ogg and FLAC remain device-dependent candidates. No compressed format has been verified on a physical device. No filename extension is trusted. Video, multiple tracks, encrypted samples and unsupported or changing formats are rejected.

FilePcm averages channels, converts PCM16 or finite float frames, and maintains one continuous 16 kHz sample timeline using the existing area resampler, including file-only upsampling for rates below 16 kHz. Optional preprocessing follows the selected setting. Source rates range from 8 to 192 kHz. No silence is removed by the importer. Decoder timestamps are passed through the Android decoder. Ordered ASR segment end samples remain internal. There is no subtitle export. SpeechRoute reuses the selected voice mode, native model validation, rolling segmentation, punctuation and the opt-in bounded parallel policy. Auto chooses among ready routes. A parallel recognizer or validator may fall back to the base hypothesis. An exclusive lease rejects overlap with dictation.

Limits are 512 MiB, two hours of decoded audio, two hours of overall job lifetime, one MiB per decoder packet and 96,000 UTF-16 units of result. Audio is streamed with backpressure. Progress reflects processed audio and a duration estimate when present. Errors discard the partial result. No URI, transcript or PCM is logged by the import path.

## Tools

The previous pager waited for ACTION_UP and rebuilt the grid. The new tile viewport translates adjacent pages during horizontal drag. A canceled, ambiguous, vertical or multi-touch gesture cannot activate a tile. Distance or fling velocity chooses a destination. Page dots and accessibility scroll actions navigate the same pager. Selection is updated on settlement. Animated motion follows Android's animator settings. Page rendering stays separate from typing and clipboard strips.

## Checks and remaining work

Run bash scripts/test-file-pcm.sh and bash scripts/test-audio-tools.sh with a JDK, ANDROID_JAR pointing to SDK 34 and VIEW_DEPS containing the Maven classpath and verified Robolectric inputs documented in scripts/test-views.sh. The new host runner reads the repository catalog directly from a test ZIP and does not need an APK. Sparse model placeholders test UI readiness only. Tests use synthetic PCM, fake ASR results and Robolectric API 34/35, without real recordings. Also run scripts/test.sh and scripts/test-parallel.sh with the pinned JSON_JAR.

Before release, verify a real picker, Android media decoders, speech packs and latency with a consenting tester on supported phones. Try permission loss, cancellation during native inference, interruptions, multiple document providers, focus switches, long recordings, right-to-left layouts, large fonts and TalkBack. No device microphone, native recognition quality, timing or actual TalkBack behavior was measured here.

## Android references

- https://developer.android.com/training/data-storage/shared/documents-files
- https://developer.android.com/reference/android/media/MediaExtractor
- https://developer.android.com/reference/android/media/MediaCodec
- https://developer.android.com/media/platform/supported-formats
