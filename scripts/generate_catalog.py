#!/usr/bin/env python3
"""Derive language names/codes and file hashes from the exact pinned upstream model files."""
import gzip, hashlib, json, pathlib, re, struct, subprocess, sys
engine = pathlib.Path(sys.argv[1]); pin = 'c2e03f26442ab2e4b9e14c3919a85eede2f86d84'
assert subprocess.check_output(['git','-C',str(engine),'rev-parse','HEAD'],text=True).strip()==pin

def describe(p):
 h=hashlib.sha256(); n=0
 with gzip.open(p,'rb') as f:
  for b in iter(lambda:f.read(1<<20),b''): h.update(b); n+=len(b)
 return dict(file=p.name, compressedBytes=p.stat().st_size, compressedSha256=hashlib.sha256(p.read_bytes()).hexdigest(), bytes=n, sha256=h.hexdigest())

def languages(p):
 with gzip.open(p,'rb') as f:
  def u32(): return struct.unpack('<I',f.read(4))[0]
  def string(): return f.read(struct.unpack('<H',f.read(2))[0]).decode('utf-8')
  assert f.read(4) in (b'TZF3',b'TZF4',b'TZF5',b'TZF6',b'TZF7')
  for _ in range(u32()): string(); f.read(4)
  text={string():string() for _ in range(u32())}
  keys=sorted((k for k in text if re.fullmatch(r'lang\.\d+',k)),key=lambda k:int(k.split('.')[1]))
  return [text[k] for k in keys]
models=[]
for p in sorted((engine/'models').glob('*.tzf.gz')):
 info=describe(p); info['languages']=languages(p); assert info['languages']; models.append(info)
result=dict(revision=pin,base='https://raw.githubusercontent.com/dkaraush/tinyasr/'+pin+'/models/',vad=describe(engine/'models/silero_vad.onnx.gz'),models=models)
path=pathlib.Path('app/src/main/assets/catalog.json');path.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print(len(models),'packs',len({lang for m in models for lang in m['languages']}),'distinct model codes')
