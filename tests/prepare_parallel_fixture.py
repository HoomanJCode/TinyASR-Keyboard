#!/usr/bin/env python3
"""Generate a synthetic Persian/English mic fixture locally, without recording."""

from pathlib import Path
import subprocess


PARTS = (
    ("fa", "امروز می‌خواهم ظاهر برنامه را تغییر بدهم. اول بخش"),
    ("en-us", "U I"),
    ("fa", "را باز می‌کنم و بعد با"),
    ("en-us", "Codex C L I"),
    ("fa", "برنامه را تغییر می‌دهم. بعد"),
    ("en-us", "build"),
    ("fa", "را انجام می‌دهم و"),
    ("en-us", "test"),
    ("fa", "را اجرا می‌کنم تا مطمئن شوم همه چیز درست است."),
)


def pcm(voice, text):
    wav = subprocess.check_output(
        ["espeak-ng", "-v", voice, "-s", "152", "--stdout", text]
    )
    return subprocess.check_output(
        ["ffmpeg", "-v", "error", "-f", "wav", "-i", "pipe:0",
         "-ar", "16000", "-ac", "1", "-f", "s16le", "pipe:1"],
        input=wav,
    )


def main():
    dest = Path(".deps/smoke/parallel-mixed.pcm")
    dest.parent.mkdir(parents=True, exist_ok=True)
    # Put a small amount of silence around the take, as with a manual mic tap.
    audio = bytes(6400) + b"".join(pcm(*part) for part in PARTS) + bytes(12800)
    dest.write_bytes(audio)
    print(f"{dest} ({len(audio) / 32000:.2f} seconds at 16 kHz)")


if __name__ == "__main__":
    main()
