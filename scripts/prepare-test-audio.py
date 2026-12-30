#!/usr/bin/env python3
"""Public samples for repeatable QA only. No human's phone audio is collected or uploaded."""
import gzip, hashlib, json, os, pathlib, shutil, subprocess, tarfile, tempfile, urllib.request
ROOT=pathlib.Path(__file__).resolve().parents[1]
OUT=ROOT/'.deps/smoke'
OUT.mkdir(parents=True,exist_ok=True)
def matches(path,digest):
    if not path.is_file():return False
    h=hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda:f.read(1<<20),b''):h.update(chunk)
    return h.hexdigest()==digest
def save(stream,name,expected,limit):
    with tempfile.NamedTemporaryFile(dir=OUT,delete=False) as f:
        temp=pathlib.Path(f.name)
        try:
            n=0
            for b in iter(lambda:stream.read(1<<20),b''):
                n+=len(b)
                if n>limit:raise ValueError('Oversized fixture: '+name)
                f.write(b)
            f.flush()
            if not matches(temp,expected):raise ValueError('Unexpected fixture digest: '+name)
            os.replace(temp,OUT/name)
        finally:temp.unlink(missing_ok=True)
def fetch(url,name,digest,limit):
    if matches(OUT/name,digest):return
    with urllib.request.urlopen(url,timeout=60) as response:save(response,name,digest,limit)
catalog=json.loads((ROOT/'app/src/main/assets/catalog.json').read_text())
for pack in [next(p for p in catalog['models'] if p['file']=='en-fa.tzf.gz'),catalog['vad'],catalog['lid']]:
    name=pack['file'];fetch(catalog['base']+name,name,pack['compressedSha256'],pack['compressedBytes'])
    if not matches(OUT/name[:-3],pack['sha256']):
        with gzip.open(OUT/name,'rb') as stream:save(stream,name[:-3],pack['sha256'],pack['bytes'])
fetch('https://raw.githubusercontent.com/ggml-org/whisper.cpp/master/samples/jfk.wav','jfk.wav','59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e',2000000)
fa_digest='392a5bb8819cdc1c056ccd2e5d7edf19acdb6092fc6e2cd0a48b0843c21a619d'
if not matches(OUT/'fa-sample.wav',fa_digest):
    with urllib.request.urlopen('https://huggingface.co/datasets/google/fleurs/resolve/main/data/fa_ir/audio/test.tar.gz',timeout=90) as response,tarfile.open(fileobj=response,mode='r|gz') as arc:
        for member in arc:
            if member.isfile() and member.name.rsplit('/',1)[-1]=='10039392309700583023.wav':
                save(arc.extractfile(member),'fa-sample.wav',fa_digest,2000000);break
        else:raise ValueError('FLEURS fa_ir row 1665 fixture not found')
for stem in ['jfk','fa-sample']:
    subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-y','-i',str(OUT/(stem+'.wav')),'-ac','1','-ar','16000','-f','s16le',str(OUT/(stem+'.pcm'))],check=True)
print('Verified: en-fa pack, VAD, detector, two public WAV samples; generated 16 kHz mono PCM.')
