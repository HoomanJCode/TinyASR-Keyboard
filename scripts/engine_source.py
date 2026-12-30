#!/usr/bin/env python3
"""Restore only source from an immutable upstream revision, not the model repository bulk."""
import hashlib,json,pathlib,subprocess,sys,urllib.request
root=pathlib.Path(__file__).resolve().parents[1]; out=root/'.deps/engine'; out.mkdir(parents=True,exist_ok=True)
manifest=json.loads((root/'native/engine-source.json').read_text()); pin=manifest['revision']
for item in manifest['files']:
 p=out/item['path']; p.parent.mkdir(parents=True,exist_ok=True)
 if not p.exists():
  with urllib.request.urlopen('https://raw.githubusercontent.com/dkaraush/tinyasr/'+pin+'/'+item['path'],timeout=60) as r: data=r.read()
  if hashlib.sha256(data).hexdigest()!=item['sha256']: raise RuntimeError('source checksum mismatch '+item['path'])
  p.write_bytes(data)
 if hashlib.sha256(p.read_bytes()).hexdigest()!=item['sha256']: raise RuntimeError('source checksum mismatch '+item['path'])
print(len(manifest['files']),'engine sources verified')
