package io.github.hoomanjcode.tinyasrkeyboard;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;

public final class LiveReplayTest {
    static int checks;
    static void ok(boolean v,String s){if(!v)throw new AssertionError(s);checks++;}
    static final class Editor implements VoiceComposition.Editor{
        String stable="existing ",draft="";int commits;boolean allow=true;
        public boolean compose(String s){if(!allow)return false;draft=s;return true;}
        public boolean commit(String s){commits++;stable+=s;draft="";return true;}
        public boolean finish(){stable+=draft;draft="";return true;}
    }
    static void pure()throws Exception{
        StreamingText t=new StreamingText("en");
        t.apply("[{\"type\":\"partial\",\"open\":[],\"tail\":[{\"text\":\"there\"}]}]".getBytes(StandardCharsets.UTF_8));
        ok(t.preview().equals("there"),"first draft");
        t.apply("[{\"type\":\"partial\",\"open\":[{\"text\":\"their\"}],\"tail\":[{\"text\":\"cat\"}]}]".getBytes(StandardCharsets.UTF_8));
        ok(t.preview().equals("their cat"),"corrected draft");
        t.apply("[{\"type\":\"commit\",\"words\":[{\"text\":\"Their\"},{\"text\":\"cat.\"}]},{\"type\":\"partial\",\"open\":[],\"tail\":[{\"text\":\"Next\"}]}]".getBytes(StandardCharsets.UTF_8));
        ok(t.finalText().equals("Their cat.")&&t.preview().equals("Their cat. Next"),"commit then draft");
        Editor e=new Editor();VoiceComposition v=new VoiceComposition(e,false);v.preview("their");v.preview("their cat");
        ok(e.stable.equals("existing ")&&e.draft.equals("their cat"),"preview replaces just owned span");
        v.finish("Their cat.");v.finish("Their cat.");v.preview("late");
        ok(e.stable.equals("existing Their cat.")&&e.commits==1,"exactly once including late events");
        e=new Editor();v=new VoiceComposition(e,true);v.preview("hello");v.cancel(true);v.finish("bad");
        ok(e.stable.equals("existing ")&&e.draft.isEmpty()&&e.commits==0,"cancel retracts draft");
        e=new Editor();e.allow=false;v=new VoiceComposition(e,false);v.preview("a");v.preview("b");v.finish("final");
        ok(e.commits==1&&e.stable.equals("existing final"),"host without composing");
        for(int rate:new int[]{16000,44100,48000}){AudioPipeline p=new AudioPipeline(rate);int n=0;short[] a=new short[107];Arrays.fill(a,(short)1234);for(int i=0;i<rate;){int take=Math.min(a.length,rate-i);short[] o=p.convert(a,take);for(short s:o)if(s!=1234)throw new AssertionError("DC level changed");n+=o.length;i+=take;}ok(n==16000,"continuous resample "+rate);}
        Object field=new Object();
        ok(VoiceComposition.mayWrite(3,3,field,field,true,false),"same live editor");
        ok(!VoiceComposition.mayWrite(3,2,field,field,true,false),"obsolete session");
        ok(!VoiceComposition.mayWrite(3,3,field,new Object(),true,false),"new editor");
        ok(!VoiceComposition.mayWrite(3,3,field,field,false,false),"hidden keyboard");
        ok(!VoiceComposition.mayWrite(3,3,field,field,true,true),"protected field");
        CaptureQueue queue=new CaptureQueue(1);short[] first={8},full={4};queue.offer(first,0);try{queue.offer(full,0);throw new AssertionError("overflow silent");}catch(IOException expected){ok(full[0]==0&&queue.poll(0)==first,"overload rejected without replacing older speech");}
        queue.offer(first,0);queue.clear();ok(first[0]==0&&queue.isEmpty(),"cancel clears queued audio");
        AudioPipeline.Meter m=new AudioPipeline.Meter();m.add(new short[16000],16000);ok(m.peak==0&&m.emptyMessage("en",false,16000).contains("No microphone signal"),"silent capture diagnostics");
        ok(m.emptyMessage("fa",true,16000).contains("Android muted"),"silenced by Android");
    }
    static String decode(String model,String vad,String language,short[] data,String expected)throws Exception {
        StreamingText t=new StreamingText(language);Editor editor=new Editor();VoiceComposition composition=new VoiceComposition(editor,false);
        int first=-1,frames=0,changes=0,rewrites=0;String last="";Set<String> drafts=new HashSet<>();
        long started=System.nanoTime();
        try(NativeSpeech session=new NativeSpeech(model,vad,language)){
            for(int i=0;i<data.length;i+=1600){int n=Math.min(1600,data.length-i);
                t.apply(session.push(Arrays.copyOfRange(data,i,i+n),n));frames+=n;
                String partial=t.preview();if(!partial.equals(last)&&!partial.isEmpty()){if(!last.isEmpty()&&!partial.startsWith(last))rewrites++;if(first<0)first=frames;drafts.add(partial);changes++;composition.preview(partial);last=partial;}
            }
            t.apply(session.finish());composition.finish(t.finalText());
        }
        if(expected!=null){
            ok(first>0&&first<data.length,"must output before stop");ok(drafts.size()>1,"must update partial");ok(t.finalText().toLowerCase(Locale.ROOT).contains(expected),"expected recognized words, got: "+t.finalText());
            ok(editor.commits==1&&editor.stable.equals("existing "+t.finalText()),"real native editor output exactly once");
        }else ok(editor.commits==0&&t.finalText().isEmpty(),"silence must not insert text");
        System.out.printf(Locale.ROOT,"language=%s audio=%.2fs first_nonempty=%.2fs preview_revisions=%d nonprefix_corrections=%d runtime=%.2fs final=%s%n",language,data.length/16000.,first/16000.,changes,rewrites,(System.nanoTime()-started)/1e9,t.finalText());
        return t.finalText();
    }
    public static void main(String[] args)throws Exception{
        pure();byte[] b=Files.readAllBytes(Path.of(args[2]));short[] audio=new short[b.length/2];ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(audio);
        String lang=args.length>3?args[3]:"en", expected=args.length>4?args[4]:"country";
        decode(args[0],args[1],lang,audio,expected);decode(args[0],args[1],lang,new short[32000],null);
        try(NativeSpeech ignored=new NativeSpeech(args[0],args[1],"zz")){throw new AssertionError("Unsupported language accepted");}catch(IOException valid){checks++;}
        System.out.println("Streaming replay & editor checks: "+checks+" passed");
    }
}
