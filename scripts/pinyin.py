"""Build the single-syllable index from https://www.unicode.org/Public/16.0.0/ucd/Unihan.zip."""
import hashlib
import re
import sys
import unicodedata
from collections import defaultdict
from pathlib import Path
from zipfile import ZipFile

source = Path(sys.argv[1])
if hashlib.sha256(source.read_bytes()).hexdigest() != "b8f000df69de7828d21326a2ffea462b04bc7560022989f7cc704f10521ef3e0":
    sys.exit("Expected Unicode 16.0.0 Unihan.zip")
groups = defaultdict(set)
frequency = {}
with ZipFile(source) as data:
    for filename in ["Unihan_Readings.txt"]:
        for line in data.read(filename).decode().splitlines():
            if not line.startswith("U+"):
                continue
            code, key, value = line.split("\t")
            char = chr(int(code[2:], 16))
            if not "一" <= char <= "鿿":
                continue
            if key == "kHanyuPinlu":
                frequency[char] = -sum(map(int, re.findall(r"\((\d+)\)", value)))
            if key == "kMandarin":
                for reading in value.split():
                    base = unicodedata.normalize("NFD", reading.lower()).replace("u\u0308", "v")
                    syllable = "".join(c for c in base if "a" <= c <= "z")
                    if syllable:
                        groups[syllable].add(char)

common = "你好吗中国我的是了在不有他她们要和人这来天谢谢再见"
def rank(c):
    return (common.index(c) if c in common else len(common), frequency.get(c, 0), c)

with Path("app/src/main/assets/pinyin.tsv").open("w", encoding="utf-8") as out:
    for syllable, chars in sorted(groups.items()):
        print(syllable, "".join(sorted(chars, key=rank)), sep="\t", file=out)
