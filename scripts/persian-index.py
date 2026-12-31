#!/usr/bin/env python3
"""Regenerate the optional Persian lookup table from two pinned CC BY 4.0 archives.
No network access. Place the files under .deps/fa first. See Persian-NOTICE.txt.
"""
from pathlib import Path
import collections, gzip, hashlib, re, unicodedata

ROOT = Path(__file__).resolve().parent.parent
SOURCES = {
    "fa_bigrams.txt.gz": "d8eaca7ef090f9dac60c40fe16af73cd5dee061138adc2f2dd431f6fbb54e155",
    "fa_trigrams.txt.gz": "cef58c28e6ffa4d77aea96a6aee81c3ecb77e48f33368dee54623e1f5e5eceae",
}
WORD = re.compile(r"[ء-غف-هویپچژگکآأئؤۀ]+(?:‌[ء-غف-هویپچژگکآأئؤۀ]+)*")
FRAGMENTS = set("می نمی ها های هایی تر ترین ی ام ایم اید اند ات اش شان مان تان".split())
counts = collections.defaultdict(collections.Counter)
for name, digest in SOURCES.items():
    data = (ROOT / ".deps/fa" / name).read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("Unexpected input " + name)
    rows = gzip.decompress(data).decode("utf-8").splitlines()
    if len(rows) != (150000 if name.startswith("fa_bi") else 75000):
        raise ValueError("Unexpected row count")
    for row in rows:
        *prefix, word, count = unicodedata.normalize("NFC",row).translate(str.maketrans("كيى","کیی")).split()
        if not all(WORD.fullmatch(token) for token in [*prefix, word]):
            continue
        if word in FRAGMENTS or len(word)>18 or word==prefix[-1]:
            continue
        counts[" ".join(prefix)][word] += int(count)

lines = []
for key, values in sorted(counts.items()):
    best = sorted(values,key=lambda word:(-values[word],word))[:2]
    lines.append("\t".join([key,*best])+"\n")
raw = "".join(lines).encode()
out = ROOT/"app/src/main/assets/fa-pairs.gzip"
with out.open("wb") as f:
    with gzip.GzipFile(filename="",fileobj=f,mode="wb",mtime=0) as g:
        g.write(raw)
print(len(lines),"prefixes",len(raw),"bytes plain",out.stat().st_size,"bytes gzip")
