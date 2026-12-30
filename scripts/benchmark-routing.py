#!/usr/bin/env python3
"""Public local-only speech comparison. Run scripts/test-stream.sh and test-routing.sh first."""
import gzip,hashlib,json,pathlib,re,subprocess,sys,unicodedata,urllib.request
from collections import Counter
ROOT=pathlib.Path(__file__).resolve().parents[1]; dest=ROOT/'.deps/smoke';dest.mkdir(parents=True,exist_ok=True)
cat=json.loads((ROOT/'app/src/main/assets/catalog.json').read_text())
def fetch(url,name,digest,limit):
    target=dest/name
    if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest()==digest:return target
    with urllib.request.urlopen(url,timeout=60) as r:b=r.read(limit+1)
    if len(b)>limit or hashlib.sha256(b).hexdigest()!=digest:raise ValueError('Unexpected public fixture: '+name)
    target.write_bytes(b);return target
def unpack(p):
    z=fetch(cat['base']+p['file'],p['file'],p['compressedSha256'],p['compressedBytes'])
    data=gzip.decompress(z.read_bytes());assert len(data)==p['bytes'] and hashlib.sha256(data).hexdigest()==p['sha256']
    (dest/p['file'][:-3]).write_bytes(data)
def pcm(path):
    out=path.with_suffix('.pcm');subprocess.run(['ffmpeg','-loglevel','error','-y','-i',str(path),'-ac','1','-ar','16000','-f','s16le',str(out)],check=True);return out
for p in [cat['lid'],cat['vad']]+[p for p in cat['models'] if p['file'] in ('en-fa.tzf.gz','fr-de.tzf.gz')]:unpack(p)
base='https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/resolve/main/data/persian_english/'
rows=[json.loads(s) for s in fetch(base+'metadata.jsonl','metadata.jsonl','84eb8450a23d81229b6f24c99b452f0ff91b83a4db057111e1c3688316d93894',2000000).read_text().splitlines()]
jobs=[]
for i,h in [(92,'c998e1dc2566ec81b5971b28da0b3e9487391ecc2ab85ad281dd7b04ea0f5e9c'),(163,'7b6ee54204607649e80a3d7a7260479e483b23ab6732539261f8270ca6ab7a19')]:
    path=rows[i]['file_name'];assert re.fullmatch(r'audio/[0-9a-f-]+\.mp3',path)
    f=pcm(fetch(base+path,str(i)+'.mp3',h,2000000));jobs.append((f,'fa,en','en-fa.tzf',rows[i]['transcript']))
chunks=[]
for l,h in [('fr','fdea7145a26f71db15e9a70b142412fe19d7b2a85fe31c1f3041442e5d34b8ed'),('de','a9ad80fb6474af2d6a04e428c177bf8fdb78b9a75876311a374dcc5ddff47dd6')]:
    url='https://raw.githubusercontent.com/wudale/whisper-asr-server/f86a51a04e5c9e6b82dc9f22c01ada4cb8c40c5f/samples/'+l+'.wav'
    chunks.append(pcm(fetch(url,l+'.wav',h,500000)).read_bytes())
f=dest/'fr-de-fr.pcm';f.write_bytes(bytes(12800).join([chunks[0],chunks[1],chunks[0]]));jobs.append((f,'fr,de','fr-de.tzf',None))
def words(t):
    t=unicodedata.normalize('NFKC',t.lower()).replace('ي','ی').replace('ك','ک').replace('\u200c',' ')
    return ''.join(' ' if unicodedata.category(c)[0] in ('P','S') else c for c in t if unicodedata.category(c)[0]!='M').split()
def edits(a,b):
    d=list(range(len(b)+1))
    for i,x in enumerate(a):
        e=[i+1]
        for j,y in enumerate(b):e.append(min(e[-1]+1,d[j+1]+1,d[j]+(x!=y)))
        d=e
    return d[-1]
subprocess.run([str(ROOT/'scripts/test-routing.sh')],cwd=ROOT,check=True)
for path,codes,pack,ref in jobs:
    raw=subprocess.check_output([str(ROOT/'.deps/android-tools/jdk17/bin/java'),'-Djava.library.path='+str(ROOT/'build/route-tests'),'-cp','build/route-tests:.deps/test-libs/json.jar','io.github.hoomanjcode.tinyasrkeyboard.RouterTest',str(dest),path.name,codes,pack],cwd=ROOT,text=True)
    for row in raw.splitlines():
        print(row)
        if ref and ' | ' in row:
            t=row.split(' | ',1)[1];a,b=words(ref),words(t); counts=lambda z:Counter(re.findall(r'[a-z]+',z.lower()))
            print('Word edits/reference words:',edits(a,b),'/',len(a),'English bag-of-token matches:',sum((counts(t)&counts(ref)).values()),'/',sum(counts(ref).values()))
