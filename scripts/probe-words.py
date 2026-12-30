#!/usr/bin/env python3
"""Public, host-only word experiment. First run test-stream.sh and test-routing.sh."""
import hashlib
import io
import json
import pathlib
import subprocess
import sys
import tarfile
import urllib.request

root = pathlib.Path(__file__).resolve().parents[1]
dest = root / '.deps/smoke'
pins = dict(line.split()[::-1] for line in (root/'tests/word-fixtures.sha256').read_text().splitlines())
perle = 'https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/resolve/main/data/persian_english/'
fleurs = 'https://huggingface.co/datasets/google/fleurs/resolve/main/data/fa_ir/'


def save(name, data):
    if hashlib.sha256(data).hexdigest() != pins[name]:
        raise ValueError('Unexpected public sample: '+name)
    (dest/name).write_bytes(data)


def present(name):
    return (dest/name).is_file() and hashlib.sha256((dest/name).read_bytes()).hexdigest() == pins[name]


def fetch(name, url):
    if not present(name):
        with urllib.request.urlopen(url, timeout=60) as response:
            save(name, response.read(2_000_001))


catalog = json.loads((root/'app/src/main/assets/catalog.json').read_text())
for pack in [catalog['vad'], next(m for m in catalog['models'] if m['file']=='en-fa.tzf.gz')]:
    if hashlib.sha256((dest/pack['file'][:-3]).read_bytes()).hexdigest() != pack['sha256']:
        raise ValueError('Check model bytes before replay')

fetch('metadata.jsonl', perle+'metadata.jsonl')
fetch('fa.tsv', fleurs+'test.tsv')
rows = list(map(json.loads, (dest/'metadata.jsonl').read_text().splitlines()))
missing = {n for n in pins if n.endswith('.wav') and not present(n)}
if missing:
    req = urllib.request.Request(fleurs+'audio/test.tar.gz', headers={'Range': 'bytes=0-12582911'})
    with urllib.request.urlopen(req, timeout=90) as response:
        with tarfile.open(fileobj=io.BytesIO(response.read(12582912)), mode='r|gz') as archive:
            for member in archive:
                name = pathlib.Path(member.name).name
                if member.isfile() and name in missing:
                    save(name, archive.extractfile(member).read(1_500_001))
                    missing.remove(name)
                    if not missing:
                        break
    if missing:
        raise ValueError('Incomplete public controls')

files = []
for name in pins:
    if name.endswith('.mp3'):
        fetch(name, perle+rows[int(name[:-4])]['file_name'])
    elif not name.endswith('.wav'):
        continue
    pcm = (dest/name).with_suffix('.pcm')
    subprocess.run(['ffmpeg','-loglevel','error','-y','-i',str(dest/name),'-ac','1','-ar','16000',
                    '-f','s16le',str(pcm)], check=True)
    files.append(str(pcm))

jdk = root/'.deps/android-tools/jdk17/bin'
pkg = 'io.github.hoomanjcode.tinyasrkeyboard'
classpath = 'build/route-tests:.deps/test-libs/json.jar'
output = root/'build/probe.jsonl'
subprocess.run([jdk/'javac','-cp',classpath,'-d','build/route-tests',
                'tests/'+pkg.replace('.','/')+'/WordProbe.java'], cwd=root, check=True)
with output.open('w') as result:
    subprocess.run([jdk/'java','-Djava.library.path=build/route-tests','-cp',classpath,
                    pkg+'.WordProbe',*files], cwd=root, stdout=result, check=True)
subprocess.run([sys.executable,'tests/score_words.py',output], cwd=root, check=True)
