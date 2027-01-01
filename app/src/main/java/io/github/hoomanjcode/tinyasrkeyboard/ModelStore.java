package io.github.hoomanjcode.tinyasrkeyboard;
import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.json.*;

final class ModelStore {
 static final String PIN="c2e03f26442ab2e4b9e14c3919a85eede2f86d84";
 static final String BASE="https://raw.githubusercontent.com/dkaraush/tinyasr/"+PIN+"/models/";
 static final Object LOCK=new Object();
 final List<String> lidClasses=new ArrayList<>();final File root; final SharedPreferences prefs; final List<Pack> packs=new ArrayList<>();final Pack vad,lid;
 static final class Pack {
  final String file,compressedHash,hash; final long compressedSize,size; final List<String> codes=new ArrayList<>();
  Pack(JSONObject j)throws Exception {file=j.getString("file");if(!file.matches("[A-Za-z0-9_.-]+\\.gz")||file.contains(".."))throw new IOException("Invalid catalog name");compressedHash=j.getString("compressedSha256");hash=j.getString("sha256");compressedSize=j.getLong("compressedBytes");size=j.getLong("bytes");if(size<=0||size>200000000||compressedSize<=0||compressedSize>100000000||!hash.matches("[a-f0-9]{64}")||!compressedHash.matches("[a-f0-9]{64}"))throw new IOException("Invalid pinned catalog entry");JSONArray a=j.optJSONArray("languages");if(a!=null)for(int i=0;i<a.length();i++)codes.add(a.getString(i));}
  String local(){return file.substring(0,file.length()-3);}
  String label(){return file.replace(".tzf.gz","")+" · "+Math.round(compressedSize/1048576.0)+" MB";}
 }
 ModelStore(Context c)throws Exception {root=new File(c.getNoBackupFilesDir(),"models-"+PIN.substring(0,8));if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Cannot create model directory");prefs=c.getSharedPreferences("keyboard",Context.MODE_PRIVATE);JSONObject data;try(InputStream in=c.getAssets().open("catalog.json")){data=new JSONObject(new String(readAll(in),java.nio.charset.StandardCharsets.UTF_8));}if(!PIN.equals(data.getString("revision"))||!BASE.equals(data.getString("base")))throw new IOException("Untrusted catalog revision");vad=new Pack(data.getJSONObject("vad"));lid=new Pack(data.getJSONObject("lid"));JSONArray lc=data.getJSONArray("lidClasses");for(int i=0;i<lc.length();i++)lidClasses.add(lc.getString(i));JSONArray a=data.getJSONArray("models");for(int i=0;i<a.length();i++)packs.add(new Pack(a.getJSONObject(i)));initializeLanguages();}
 // Earlier releases stored the active layout separately and could omit the
 // implicit pair entirely. Materialize defaults exactly once before any edits.
 private void initializeLanguages(){
  synchronized(ModelStore.class){
   if(prefs.contains("languagesInitialized"))return;
   SharedPreferences.Editor edit=prefs.edit();
   boolean priorPersian=choices("fa").stream().anyMatch(this::hasFile);
   boolean oldPair=priorPersian||prefs.contains("keyboardSetupSeen")||prefs.contains("persianText")||
       prefs.contains("typingActive")||prefs.contains("speechLanguages")||prefs.contains("voiceLanguage");
   if(!prefs.contains("typingLayouts")){
    String active=prefs.getString("typingActive","");
    String layouts=oldPair?"en,fa":"en";
    if(TypingLayouts.all.containsKey(active)&&!TypingLayouts.sanitize(layouts).contains(active))layouts+=","+active;
    edit.putString("typingLayouts",layouts);
   }
   if(!prefs.contains("voiceLanguage")){
    String fallback=priorPersian?"fa":"en";
    String first=prefs.getString("speechLanguages",fallback).split(",",-1)[0];
    edit.putString("voiceLanguage",languages().contains(first)?first:fallback);
   }
   edit.putBoolean("languagesInitialized",true).apply();
  }
 }
 static byte[] readAll(InputStream in)throws IOException {ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}
 List<String> languages(){TreeSet<String> set=new TreeSet<>();for(Pack p:packs)set.addAll(p.codes);return new ArrayList<>(set);}
 List<Pack> choices(String code){List<Pack> a=new ArrayList<>();for(Pack p:packs)if(p.codes.contains(code))a.add(p);a.sort(Comparator.comparingLong(p->p.compressedSize));return a;}
 String language(){String code=prefs.getString("voiceLanguage","en");return languages().contains(code)?code:"en";}
 Pack selected(String code){List<Pack> a=choices(code);String preferred=prefs.getString("pack:"+code,"");for(Pack p:a)if(p.file.equals(preferred))return p;for(Pack p:a)if(present(p))return p;return a.isEmpty()?null:a.get(0);}
 void choose(String code,Pack p){if(p!=null&&p.codes.contains(code))prefs.edit().putString("voiceLanguage",code).putString("pack:"+code,p.file).apply();}
 File path(Pack p){return new File(root,p.local());}
 boolean hasFile(Pack p){return p!=null&&path(p).isFile();}
 boolean damaged(Pack p){return hasFile(p)&&(path(p).length()!=p.size||
     prefs.getLong("badSpeech."+p.hash,-1)==path(p).lastModified());}
 boolean present(Pack p){return hasFile(p)&&!damaged(p);}
 boolean checked(Pack p){return present(p)&&prefs.getLong("checkedSpeech."+p.hash,-1)==path(p).lastModified();}
 boolean ready(String lang){return present(vad)&&present(selected(lang));}
 List<String> speech(){List<String>a=new ArrayList<>();for(String c:prefs.getString("speechLanguages",language()).split(","))if(languages().contains(c)&&!a.contains(c))a.add(c);return a.isEmpty()?Collections.singletonList(language()):a;}
 void selectSpeech(List<String> codes){if(codes.isEmpty()||!languages().containsAll(codes))throw new IllegalArgumentException("Choose a supported language");
  SharedPreferences.Editor edit=prefs.edit().putString("speechLanguages",String.join(",",codes)).putString("voiceLanguage",codes.get(0));
  if(!codes.equals(speech()))edit.remove("speechMode").remove("autoGroup");
  edit.apply();
 }
 SpeechMode speechMode(){
  List<String> enabled=speech();
  SpeechMode choice=new SpeechMode(enabled,prefs.getString("speechMode",SpeechMode.AUTO),
          Arrays.asList(prefs.getString("autoGroup","").split(",")));
  if(choice.automatic()&&!ready(plan(choice.routes()))){
   List<String> usable=new ArrayList<>();
   for(String code:enabled)if(ready(plan(Collections.singletonList(code))))usable.add(code);
   if(!usable.isEmpty()){
    if(usable.size()>1&&!present(lid))usable=usable.subList(0,1);
    return choice.available(usable);
   }
  }
  return choice;
 }
 void setMode(SpeechMode mode){prefs.edit().putString("speechMode",mode.id)
     .putString("autoGroup",mode.automatic()&&mode.routes().size()==2?String.join(",",mode.routes()):"").apply();}
 static final class Plan{
  final List<Pack> files=new ArrayList<>();final LinkedHashMap<String,Pack> routes=new LinkedHashMap<>();
 }
 Plan plan(){return plan(speech());}
 Plan plan(List<String> codes){Plan out=new Plan();out.files.add(vad);if(codes.size()>1)out.files.add(lid);
  List<PackPlanner.Entry> es=new ArrayList<>();for(Pack p:packs){final long remaining=!Collections.disjoint(p.codes,codes)&&present(p)?0:p.compressedSize;es.add(new PackPlanner.Entry(){public List<String> languages(){return p.codes;}public long downloadBytes(){return remaining;}});}
  List<Integer> ids=new PackPlanner(es).solve(codes);for(int i:ids)out.files.add(packs.get(i));for(String c:codes)for(int i:ids)if(packs.get(i).codes.contains(c)){out.routes.put(c,packs.get(i));break;}return out;
 }
 boolean ready(Plan p){for(Pack pack:p.files)if(!present(pack))return false;return true;}
 void fetchAll(List<Pack> files,Progress progress)throws Exception{for(Pack p:new LinkedHashSet<>(files)){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");get(p,progress,false);}}
 String shortFile(Pack p){return p==vad?"Speech activity":p==lid?"Language detection":p.local().replace(".tzf","");}
 static String hex(byte[] a){StringBuilder b=new StringBuilder();for(byte x:a)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}
 static String digest(File file)throws Exception {MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}return hex(md.digest());}
 void verify(Pack p)throws Exception{
  if(!hasFile(p))throw new IOException("Missing model: "+p.file+". Download again.");
  File file=path(p);
  long stamp=file.lastModified();
  boolean good=file.length()==p.size&&digest(file).equals(p.hash);
  if(!file.isFile()||file.lastModified()!=stamp)throw new IOException("Model changed. Try again.");
  prefs.edit().putLong(good?"checkedSpeech."+p.hash:"badSpeech."+p.hash,stamp).apply();
  if(!good)throw new IOException("Damaged model: "+p.file+". Repair it in Settings.");
 }
 interface Progress {void update(String msg);}
 void download(Pack p,Progress progress)throws Exception {get(vad,progress,false);get(p,progress,false);}
 void repair(Pack p,Progress progress)throws Exception {get(p,progress,true);}
 private void get(Pack p,Progress progress,boolean repair)throws Exception {
  if(!repair&&present(p)){
   progress.update("Verifying "+shortFile(p)+"…");
   try{verify(p);return;}catch(IOException bad){if(!damaged(p))throw bad;}
  }
  File compressed=partial(p),expanded=new File(root,p.file+".expanding");
  ModelTransfer.fetch(ModelTransfer.https(BASE+p.file),compressed,p.compressedSize,p.compressedHash,
      status->progress.update(shortFile(p)+" · "+status));
  try{
   try(InputStream in=new GZIPInputStream(new FileInputStream(compressed));FileOutputStream out=new FileOutputStream(expanded)){
    copyChecked(in,out,p.size,p.hash,progress,"Unpacking "+shortFile(p));
    out.getFD().sync();
   }
   synchronized(LOCK){
    ModelTransfer.check();
    Files.move(expanded.toPath(),path(p).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    prefs.edit().putLong("checkedSpeech."+p.hash,path(p).lastModified()).remove("badSpeech."+p.hash).apply();
   }
   compressed.delete();
   progress.update(shortFile(p)+" ready");
  }finally{expanded.delete();}
 }
 File partial(Pack p){return new File(root,p.file+".part");}
 private static void copyChecked(InputStream in,OutputStream out,long size,String hash,Progress progress,String name)throws Exception{MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];long total=0;int n,last=-1;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");total+=n;if(total>size)throw new IOException("Unexpected model size");md.update(b,0,n);out.write(b,0,n);int pct=(int)(100*total/size);if(progress!=null&&pct/5!=last){last=pct/5;progress.update(name+" · "+pct+"%");}}if(total!=size||!hex(md.digest()).equals(hash))throw new IOException("Model integrity check failed");}
 void delete(Pack p){synchronized(LOCK){if(p!=null&&path(p).delete())
  prefs.edit().remove("checkedSpeech."+p.hash).remove("badSpeech."+p.hash).apply();
 }}
 static String display(String code){Locale l=Locale.forLanguageTag(code.replace('_','-'));String name=l.getDisplayName(Locale.ENGLISH);return (name.isEmpty()?code:name)+"  ("+code+")";}
}
