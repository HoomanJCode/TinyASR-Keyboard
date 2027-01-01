package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
/** Routes audio into native sessions and separates replaceable drafts from sealed segments. */
final class SpeechRoute implements AutoCloseable,LanguageRouter.Sink{
 interface Updates{void preview(String text);}
 interface Segments {
  void preview(int index,String language,String text);
  void commit(int index,String language,String text,long through) throws Exception;
  void silenceThrough(long through);
 }
 private final NativeSpeech.Model cache;
 private final Map<String,String> packs;private final String vad;
 private final Updates updates;private final Segments rolling;private ParallelSpeech parallel; private String diagnostics="";private final NativeLid lid;private final LanguageRouter router;
 private String stable="",previous="";private NativeSpeech engine;private StreamingText text;
 private int revisions, segmentIndex;private String currentLanguage; final List<String> segments=new ArrayList<>();
 SpeechRoute(Map<String,String> files,String vad,String detector,Updates receiver)throws Exception{
  this(files,vad,detector,receiver,null);
 }
 SpeechRoute(Map<String,String> files,String vad,String detector,Updates receiver,NativeSpeech.Model cache)throws Exception{
  this(files,vad,detector,receiver,cache,null,null,()->false);
 }
 SpeechRoute(Map<String,String> files,String vad,String detector,Updates receiver,NativeSpeech.Model cache,
             Segments segments,ParallelSpeech.Policy policy,java.util.function.BooleanSupplier cancelled)throws Exception{
  this.cache=cache;this.rolling=segments;
  packs=new LinkedHashMap<>(files);this.vad=vad;updates=receiver;List<String> langs=new ArrayList<>(packs.keySet());
  lid=langs.size()>1?new NativeLid(detector,vad,langs):null;
  router=new LanguageRouter(langs,lid==null?null:lid::detect,this,rolling!=null);
  if(policy!=null){
   parallel=ParallelSpeech.open(langs,new ParallelSpeech.Factory(){
    private final ThreadLocal<NativeSpeech.Model> local=ThreadLocal.withInitial(NativeSpeech.Model::new);
    public void releaseThread(){local.get().close();local.remove();}
    public ParallelSpeech.Decoder open(String code)throws Exception {
    NativeSpeech session=new NativeSpeech(local.get(),packs.get(code),vad,code);
    return new ParallelSpeech.Decoder(){
     public byte[] push(short[] p,int n)throws Exception{return session.push(p,n);}
     public byte[] finish()throws Exception{return session.finish();}
     public void close(){session.close();}
    };
    }
   },policy,cancelled,new PendingSpeech.Output(){
    public void preview(int id,String lang,String value){
     String display=rolling==null?join(value):value;
     if(!display.equals(previous)){
      previous=display;revisions++;
      if(rolling==null)updates.preview(display);else rolling.preview(id,lang,display);
     }
    }
    public void commit(int id,String lang,String value,long through)throws Exception{
     if(rolling==null){stable=join(value);emit(stable);}
     else{rolling.commit(id,lang,value,through);previous="";}
    }
   });
   if(parallel!=null)router.parallel();
   if(parallel==null){diagnostics=" • Auto · capacity, busy or Gemma unavailable";policy.close();}
  }
 }
 void push(short[] pcm,int n)throws Exception{router.push(pcm,n);}
 void finish()throws Exception{router.finish();if(parallel!=null)parallel.finish();}
 void tick()throws Exception{if(parallel!=null)parallel.tick();}
 String diagnostics(){return parallel==null?diagnostics:parallel.summary();}
 String result(){return stable;}int revisions(){return revisions;}
 public void begin(String language)throws Exception{engine=cache==null?
   new NativeSpeech(packs.get(language),vad,language):new NativeSpeech(cache,packs.get(language),vad,language);text=new StreamingText(language,parallel!=null);currentLanguage=language;
  if(parallel!=null)parallel.begin(language);
  if(rolling==null)segments.add(language);}
 private String join(String s){return stable.isEmpty()?s:s.isEmpty()?stable:stable+" "+s;}
 private void emit(String s){if(!s.equals(previous)){previous=s;revisions++;
  if(rolling==null)updates.preview(s);else rolling.preview(segmentIndex,currentLanguage,s);}}
 public void audio(short[] pcm,int n)throws Exception{
  if(parallel!=null)parallel.offer(pcm,n);
  text.apply(engine.push(pcm,n));
  if(parallel!=null){parallel.preview(text);return;}
  emit(rolling==null?join(text.preview()):text.preview());
 }
 public void end()throws Exception{endAt(0);}
 public void silenceThrough(long through){if(rolling!=null)rolling.silenceThrough(through);}
 public void endAt(long through)throws Exception{
  try{
   if(parallel!=null)parallel.seal();
   text.apply(engine.finish());
   if(parallel!=null){parallel.end(text,through);return;}
   String completed=text.finalText();
   if(rolling==null){
    stable=join(completed);emit(stable);
   }else{
    rolling.commit(segmentIndex,currentLanguage,completed,through);
    segmentIndex++;previous="";
   }
  }finally{discard();}
 }
 public void discard(){if(engine!=null){engine.close();engine=null;}}
 public void close(){router.close();if(parallel!=null)parallel.close();if(lid!=null)lid.close();}
}
