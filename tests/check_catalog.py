import json,pathlib,unittest,re,hashlib,gzip,sys
root=pathlib.Path(__file__).resolve().parents[1]
cat=json.loads((root/'app/src/main/assets/catalog.json').read_text())
class Catalog(unittest.TestCase):
 def test_model_count(self): self.assertEqual(len(cat['models']),38)
 def test_unique(self): self.assertEqual(len({p['file'] for p in cat['models']}),38)
 def test_languages(self):
  codes={c for p in cat['models'] for c in p['languages']};self.assertEqual(len(codes),94);self.assertTrue({'en','fa','fr','de','ja','ko','zh-Hans','ru'}.issubset(codes))
 def test_digests(self):
  for p in cat['models']+[cat['vad'],cat['lid']]:
   self.assertRegex(p['file'],r'^[\w.-]+\.gz$');self.assertNotIn('..',p['file']);self.assertRegex(p['sha256'],r'^[a-f0-9]{64}$');self.assertRegex(p['compressedSha256'],r'^[a-f0-9]{64}$');self.assertGreater(p['bytes'],0);self.assertLess(p['bytes'],200000000)
 def test_pin(self): self.assertEqual(cat['revision'],'c2e03f26442ab2e4b9e14c3919a85eede2f86d84');self.assertEqual(cat['base'],'https://raw.githubusercontent.com/dkaraush/tinyasr/'+cat['revision']+'/models/')
 def test_shared_fa_en(self):self.assertTrue(any({'en','fa'}<=set(p['languages']) for p in cat['models']))
 def test_package(self):
  import xml.etree.ElementTree as ET
  r=ET.parse(root/"app/src/main/AndroidManifest.xml").getroot()
  ns="{http://schemas.android.com/apk/res/android}"
  self.assertEqual(r.get("package"),"io.github.hoomanjcode.tinyasrkeyboard")
  self.assertEqual((r.get(ns+"versionName"),r.get(ns+"versionCode")),("0.9.2","11"))
 def test_manifest(self):
  import xml.etree.ElementTree as ET
  r=ET.parse(root/'app/src/main/AndroidManifest.xml').getroot();ns='{http://schemas.android.com/apk/res/android}';self.assertEqual({x.get(ns+'name') for x in r.findall('uses-permission')},{'android.permission.INTERNET','android.permission.RECORD_AUDIO'});self.assertEqual(r.find('application').get(ns+'usesCleartextTraffic'),'false');self.assertEqual(r.find('application/service').get(ns+'permission'),'android.permission.BIND_INPUT_METHOD')
 def test_privacy_boundaries(self):
  code='\n'.join(p.read_text() for p in (root/'app/src/main/java').rglob('*.java'))
  for forbidden in ('getPrimaryClip','addPrimaryClipChangedListener','newWakeLock','SCREEN_OFF_TIMEOUT','ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS','WordProbe'):
   self.assertNotIn(forbidden,code)
  self.assertNotIn('android.permission.WAKE_LOCK',(root/'app/src/main/AndroidManifest.xml').read_text())
if __name__=='__main__':unittest.main()
