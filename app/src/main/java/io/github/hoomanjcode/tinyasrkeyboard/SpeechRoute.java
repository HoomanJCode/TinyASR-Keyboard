package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
/** Produces one editable utterance snapshot across all accepted language segments. */
final class SpeechRoute implements AutoCloseable,LanguageRouter.Sink{
 interface Updates{void preview(String text);}
 private final NativeSpeech.Model cache;
 private final Map<String,String> packs;private final String vad;
 private final Updates updates;private final NativeLid lid;private final LanguageRouter router;
 private String stable="",previous="";private NativeSpeech engine;private StreamingText text;
 private int revisions; final List<String> segments=new ArrayList<>();
 SpeechRoute(Map<String,String> files,String vad,String detector,Updates receiver)throws Exception{
  this(files,vad,detector,receiver,null);
 }
 SpeechRoute(Map<String,String> files,String vad,String detector,Updates receiver,NativeSpeech.Model cache)throws Exception{
  this.cache=cache;
  packs=new LinkedHashMap<>(files);this.vad=vad;updates=receiver;List<String> langs=new ArrayList<>(packs.keySet());
  lid=langs.size()>1?new NativeLid(detector,vad,langs):null;
  router=new LanguageRouter(langs,lid==null?null:lid::detect,this);
 }
 void push(short[] pcm,int n)throws Exception{router.push(pcm,n);}
 void finish()throws Exception{router.finish();}
 String result(){return stable;}int revisions(){return revisions;}
 public void begin(String language)throws Exception{engine=cache==null?
   new NativeSpeech(packs.get(language),vad,language):new NativeSpeech(cache,packs.get(language),vad,language);text=new StreamingText(language);segments.add(language);}
 private String join(String s){return stable.isEmpty()?s:s.isEmpty()?stable:stable+" "+s;}
 private void emit(String s){if(!s.equals(previous)){previous=s;revisions++;updates.preview(s);}}
 public void audio(short[] pcm,int n)throws Exception{text.apply(engine.push(pcm,n));emit(join(text.preview()));}
 public void end()throws Exception{try{text.apply(engine.finish());stable=join(text.finalText());emit(stable);}finally{discard();}}
 public void discard(){if(engine!=null){engine.close();engine=null;}}
 public void close(){router.close();if(lid!=null)lid.close();}
}
