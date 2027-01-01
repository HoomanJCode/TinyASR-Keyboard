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
  self.assertEqual((r.get(ns+"versionName"),r.get(ns+"versionCode")),("0.10.19-parallel-cloud","31"))
 def test_manifest(self):
  import xml.etree.ElementTree as ET
  r=ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
  ns='{http://schemas.android.com/apk/res/android}'
  self.assertEqual({x.get(ns+'name') for x in r.findall('uses-permission')},
    {'android.permission.'+p for p in ('INTERNET','RECORD_AUDIO','FOREGROUND_SERVICE','FOREGROUND_SERVICE_DATA_SYNC','FOREGROUND_SERVICE_SPECIAL_USE','POST_NOTIFICATIONS','SYSTEM_ALERT_WINDOW')})
  self.assertEqual(r.find('application').get(ns+'usesCleartextTraffic'),'false')
  audio=next(a for a in r.findall('application/activity') if a.get(ns+'name')=='.AudioFileActivity')
  self.assertEqual(audio.get(ns+'exported'),'false')
  self.assertEqual(audio.get(ns+'excludeFromRecents'),'true')
  for filename in ('AudioFileActivity.java','AudioDocument.java','FilePcm.java','FileTranscript.java'):
   source=next((root/'app/src/main/java').rglob(filename)).read_text()
   for forbidden in ('AudioRecord','RECORD_AUDIO','HttpURLConnection','takePersistableUriPermission','openOutputStream','deleteDocument','Log.'):
    self.assertNotIn(forbidden,source)
  services=[i for i in r.findall("application/service") if i.get(ns+"exported")=="true"]
  private={i.get(ns+"name"):i for i in r.findall("application/service") if i.get(ns+"exported")=="false"}
  self.assertEqual(set(private),{".WritingService",".DownloadService",".VoiceOrbService"})
  self.assertEqual(private[".WritingService"].get(ns+"process"),":writing")
  self.assertEqual(private[".DownloadService"].get(ns+"foregroundServiceType"),"dataSync")
  self.assertEqual(private[".VoiceOrbService"].get(ns+"foregroundServiceType"),"specialUse")
  self.assertEqual(len(r.findall("application/service")),5)
  self.assertEqual({i.get(ns+'label') for i in services},{"TinyASR Keyboard","TinyASR Voice Typing"})
  self.assertTrue(all(i.get(ns+'permission')=='android.permission.BIND_INPUT_METHOD' for i in services))
 def test_privacy_boundaries(self):
  code='\n'.join(p.read_text() for p in (root/'app/src/main/java').rglob('*.java'))
  # The single reviewed audio export is the only clipboard writer.
  self.assertEqual(code.count('setPrimaryClip'),1)
  self.assertEqual(code.count('.copyFromReview('),1)
  self.assertEqual(code.count('job.copyFromReview(clipboardManager)'),1)
  for forbidden in ('coerceToText','READ_SMS','RECEIVE_SMS','NotificationListenerService','AccessibilityService','newWakeLock','SCREEN_OFF_TIMEOUT','ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS','WordProbe'):
   self.assertFalse(forbidden in code,forbidden)
  self.assertNotIn('android.permission.WAKE_LOCK',(root/'app/src/main/AndroidManifest.xml').read_text())
 def test_transient_clipboard(self):
  sources={p.name:p.read_text() for p in (root/'app/src/main/java').rglob('*.java')}
  for api,file in [('setPrimaryClip','FileTranscript.java'),('getPrimaryClip','RecentClip.java'),('addPrimaryClipChangedListener','KeyboardService.java'),
                   ('removePrimaryClipChangedListener','KeyboardService.java')]:
   self.assertEqual([name for name,code in sources.items() if api in code],[file])
  self.assertIn('EXTRA_IS_SENSITIVE,true',sources['FileTranscript.java'])
  self.assertIn('preview!=job||!fileVisible()||!clipboardEnabled()',sources['KeyboardService.java'])
  clip=sources['RecentClip.java']
  for forbidden in ('SharedPreferences','FileOutputStream','Log.','HttpURLConnection','openInputStream'):
   self.assertNotIn(forbidden,clip)
  for required in ('EXTRA_IS_SENSITIVE','INPUT_CONTENT_GRANT_READ_URI_PERMISSION','getTimestamp()'):
   self.assertIn(required,clip)
if __name__=='__main__':unittest.main()
