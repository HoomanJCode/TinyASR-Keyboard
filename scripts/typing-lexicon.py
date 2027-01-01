#!/usr/bin/env python3
"""Build the credited offline typing lexicons from the pinned wordfreq wheel."""
import gzip
import hashlib
from pathlib import Path
import sys
import unicodedata
import zipfile

import msgpack

WHEEL_SHA = "4b1c6ecffc6198be3396d5cf871c4423ca71c907c231348d352dd54d62b97473"
LAYOUTS = "en fa ar fr de es it pt tr ru el nl pl ro id ms fil ca he uk cs hu fi sv da no".split()
SCRIPTS = {"fa": "ARABIC", "ar": "ARABIC", "ru": "CYRILLIC", "el": "GREEK", "uk": "CYRILLIC", "he": "HEBREW"}


def normalize(word, layout):
    if layout == "fa":
        word = word.translate(str.maketrans("كيى", "کیی"))
    return unicodedata.normalize("NFC", word)


def valid(word, script):
    if not 2 <= len(word) <= 30 or not word[0].isalpha():
        return False
    return all(
        (c.isalpha() and script in unicodedata.name(c, ""))
        or unicodedata.category(c).startswith("M")
        or c in "\u200c'’"
        for c in word
    )


def main():
    wheel = Path(sys.argv[1])
    if hashlib.sha256(wheel.read_bytes()).hexdigest() != WHEEL_SHA:
        raise SystemExit("Unexpected wordfreq 3.1.1 wheel digest")
    destination = Path(__file__).resolve().parents[1] / "app/src/main/assets/typing"
    destination.mkdir(exist_ok=True)
    with zipfile.ZipFile(wheel) as data:
        for layout in LAYOUTS:
            code = "nb" if layout == "no" else layout
            source = data.read(f"wordfreq/data/small_{code}.msgpack.gz")
            header, *buckets = msgpack.unpackb(gzip.decompress(source), raw=False)
            if header != {"format": "cB", "version": 1}:
                raise ValueError(header)
            words = {}
            budget = 18_000 if layout in {"fa", "en"} else 8_000
            for index, bucket in enumerate(buckets):
                for raw in bucket:
                    word = normalize(raw, layout)
                    if valid(word, SCRIPTS.get(layout, "LATIN")):
                        words.setdefault(word, 900 - index)
                    if len(words) >= budget:
                        break
                if len(words) >= budget:
                    break
            rows = "".join(f"{word}\t{words[word]}\n" for word in sorted(words))
            with (destination / f"{layout}.gz").open("wb") as target:
                with gzip.GzipFile(filename="", fileobj=target, mode="wb", mtime=0) as out:
                    out.write(rows.encode())
            print(layout, len(words))


if __name__ == "__main__":
    main()
