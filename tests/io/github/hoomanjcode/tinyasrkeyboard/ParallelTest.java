package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.nio.charset.StandardCharsets;

public final class ParallelTest {
    static final class Recorder implements PendingSpeech.Output,PendingSpeech.Judge {
        final List<String> previews=new ArrayList<>(),commits=new ArrayList<>();
        final List<CompletableFuture<String>> results=new ArrayList<>();
        final List<String> prompts=new ArrayList<>();
        long through;
        public void preview(int id,String lang,String value){
            if(id!=commits.size())throw new AssertionError("preview order");
            previews.add(value);
        }
        public void commit(int id,String lang,String value,long through){
            if(id!=commits.size() || through<this.through)throw new AssertionError("watermark");
            commits.add(value);this.through=through;
        }
        public CompletableFuture<String> ask(MixedTail.Request req){
            prompts.add(req.prompt);
            CompletableFuture<String> f=new CompletableFuture<>();
            results.add(f);
            return f;
        }
    }
    static int checks;
    static void check(boolean test,String name){
        if(!test)throw new AssertionError(name);
        checks++;System.out.println("PASS  "+name);
    }
    static final String CODE="این کدکس سی ال آی را اجرا کن";
    static final String RESULT="این Codex CLI را اجرا کن";
    static MixedTail.Track code(){return Regression.words(CODE,-1,0,350,400,850,880,1100,1110,1310,
            1350,1500,1600,1800,1900,2250,2300,2600);}
    static PendingSpeech.Result cli(boolean end,int sample){
        return new PendingSpeech.Result(Regression.words("Codex CLI",-1,440,880,910,1540),sample,end);
    }
    static void ordered()throws Exception{
        Recorder rec=new Recorder();
        PendingSpeech p=new PendingSpeech(rec,rec);
        var a=p.begin("fa",true,null);
        p.cut(a,code(),100,0);
        var b=p.begin("fa",true,null);
        b.primary=Regression.fa(Regression.FA);
        p.tick(100,false);
        check(rec.commits.isEmpty(),"A withheld as B records");
        a.other=cli(true,100);
        p.tick(220,false);
        check(rec.prompts.size()==1 && rec.prompts.get(0).contains("کدکس سی ال آی -> Codex CLI"),
                "A late final-only Codex CLI proposed");
        rec.results.get(0).complete("1");
        p.tick(390,false);
        check(rec.commits.equals(List.of(RESULT)) && rec.through==100,"A corrected while B is still open");
        check(rec.previews.get(rec.previews.size()-1).equals(Regression.FA),"B preview follows ordered commit");
        b.other=new PendingSpeech.Result(Regression.ui(60,.99),200,true);
        p.cut(b,b.primary,200,410);
        p.tick(411,false);
        check(rec.commits.equals(List.of(RESULT,Regression.EN)),"B commits after A");
        p.expire();
        check(rec.commits.size()==2,"duplicate flush harmless");

        rec=new Recorder();p=new PendingSpeech(rec,rec);
        a=p.begin("fa",true,null);p.cut(a,code(),100,0);
        b=p.begin("fa",true,null);p.cut(b,code(),200,10);
        b.other=cli(true,200);p.tick(40,false);
        a.other=cli(true,100);p.tick(60,false);
        rec.results.get(0).complete("1");p.tick(110,false);
        check(rec.commits.isEmpty(),"B recognizer and judge finish before A");
        rec.results.get(1).complete("0");p.tick(210,false);
        check(rec.commits.equals(List.of(CODE,RESULT)),"out-of-order replies respect A/B watermark");

        rec=new Recorder();p=new PendingSpeech(rec,rec);
        a=p.begin("fa",true,null);p.cut(a,code(),100,0);
        b=p.begin("en",false,null);p.cut(b,Regression.words("after",-1,0,500),200,50);
        p.tick(1049,false);
        check(rec.commits.isEmpty(),"short grace period");
        p.tick(1050,false);a.other=cli(true,100);p.tick(1060,false);
        check(rec.commits.equals(List.of(CODE,"after")),"missing alternate timeout, late result ignored");

        rec=new Recorder();p=new PendingSpeech(rec,rec);
        a=p.begin("fa",true,null);a.other=cli(true,100);p.cut(a,code(),100,0);p.tick(0,false);
        p.cancel();rec.results.get(0).complete("1");p.tick(100,false);
        check(rec.commits.isEmpty() && !p.pending(),"manual edit or owner loss discards pending work");

        rec=new Recorder();p=new PendingSpeech(rec,rec);
        a=p.begin("fa",true,null);a.primary=code();a.other=cli(false,100);p.tick(0,false);
        a.other=cli(false,200);p.tick(210,false);
        a.other=cli(false,300);p.tick(280,false);
        check(!rec.results.get(0).isCancelled(),"identical streaming revision does not starve judge");
        rec.results.get(0).complete("1");p.tick(320,false);
        check(rec.previews.contains(RESULT) && rec.commits.isEmpty(),"Codex CLI live before Stop");
        a.other=cli(true,300);p.cut(a,code(),300,500);p.tick(510,false);
        check(rec.commits.equals(List.of(RESULT)),"live decision survives matching final");
        for(int i=1;i<=500;i++){
            var segment=p.begin("fa",true,null);
            p.cut(segment,code(),300+i,i+550);p.tick(i+551,false);
        }
        check(rec.commits.size()==498,"bounded three pending segments during long speech");
        p.expire();check(rec.commits.size()==501 && rec.through==800,"Stop drains ordered long tail once");
    }
    static byte[] json(String type,String key,String words){
        return ("[{\"type\":\""+type+"\",\""+key+"\":["+words+"]}]").getBytes(StandardCharsets.UTF_8);
    }
    static String w(String text,double start,double end){
        return "{\"text\":\""+text+"\",\"start\":"+start+",\"end\":"+end+"}";
    }
    static byte[] base(String type){
        return json(type,type.equals("partial")?"open":"words",w("میخوام",0,.4)+","+w("یوآی",.5,.9)
                +","+w("رو",1,1.15)+","+w("تغییر",1.2,1.6)+","+w("بدم",1.7,2.05));
    }
    static void threaded(List<String> langs)throws Exception{
        Recorder rec=new Recorder();
        AtomicBoolean closed=new AtomicBoolean();
        Map<String,List<Short>> frames=new ConcurrentHashMap<>();
        CountDownLatch done=new CountDownLatch(1);
        ParallelSpeech.Policy policy=new ParallelSpeech.Policy(){
            public boolean allowed(){return true;}
            public String choose(MixedTail.Request r,AtomicBoolean stop){
                done.countDown();return r.prompt.contains("یوآی -> UI")?"1":"0";
            }
            public void close(){closed.set(true);}
        };
        ParallelSpeech.Factory open=lang->new ParallelSpeech.Decoder(){
            public byte[] push(short[] pcm,int count){
                frames.computeIfAbsent(lang,k->new ArrayList<>()).add(pcm[0]);
                return json("partial","open",w(lang.equals("en")?"UI":"mot",.56,.96));
            }
            public byte[] finish(){return json("commit","words",w("UI",.56,.96));}
            public void close(){}
        };
        ParallelSpeech engine=ParallelSpeech.open(langs,open,policy,()->false,rec);
        check(engine!=null,"admit "+langs.size()+" lanes");
        try(ParallelSpeech parallel=engine){
            parallel.begin("fa");
            var main=new StreamingText("fa",true);main.apply(base("partial"));
            check(main.snapshot(false).time.get(1).start==500,"decode native timestamp seconds");
            AudioPipeline filter=new AudioPipeline(16000,true);
            List<Short> primary=new ArrayList<>();
            for(short i=1;i<=2;i++){
                short[] pcm=filter.convert(new short[]{(short)(i*12000)},1);
                primary.add(pcm[0]);parallel.offer(pcm,1);pcm[0]=0;
                if(!parallel.awaitUpdate(2000))throw new AssertionError("alternate did not publish");
                long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
                do{
                    parallel.preview(main);
                    if(i==1 ? !rec.previews.isEmpty() : rec.previews.contains(Regression.EN))break;
                    Thread.sleep(5);
                }while(System.nanoTime()<end);
            }
            check(done.getCount()==0 && rec.previews.contains(Regression.EN) && rec.commits.isEmpty(),
                    "real pipeline: synthetic UI judged before Stop, "+langs.size()+" lanes");
            parallel.seal();main.apply(base("commit"));parallel.end(main,2);parallel.finish();
            check(rec.commits.equals(List.of(Regression.EN)),"Stop flush uses matching decision");
            check(frames.size()==langs.size()-1 && frames.values().stream().allMatch(
                    v->v.equals(primary)),"shared samples copied before reuse");
        }
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while(!closed.get() && System.nanoTime()<limit)Thread.sleep(5);
        check(closed.get(),"judge released on owner queue");
    }
    private static void emptyPrimaryFallback()throws Exception{
        Recorder rec=new Recorder();
        PendingSpeech pending=new PendingSpeech(rec,rec);
        MixedTail.Track empty=new MixedTail.Track("",List.of());
        var first=pending.begin("en",false,"fa");
        first.expected=100;
        pending.cut(first,empty,100,0);
        first.other=new PendingSpeech.Result(code(),100,false);
        pending.tick(25,false);
        check(rec.commits.isEmpty(),"empty primary waits for a sealed alternate");
        first.other=new PendingSpeech.Result(code(),100,true);
        pending.tick(35,false);
        check(rec.commits.equals(List.of(CODE)) && first.outputLanguage.equals("fa")
                && pending.alternateFallbacks==1 && rec.prompts.isEmpty(),
                "complete alternate recovers an empty segment without a writing model");
        var second=pending.begin("en",false,"fa");
        second.expected=100;
        second.other=new PendingSpeech.Result(code(),90,true);
        pending.cut(second,empty,200,40);
        pending.tick(45,false);
        check(rec.commits.equals(List.of(CODE,"")) && pending.alternateFallbacks==1,
                "truncated alternate cannot recover even an empty primary");
        var third=pending.begin("en",false,"fa");
        third.expected=100;
        third.other=new PendingSpeech.Result(code(),100,true);
        pending.cut(third,Regression.words("original",-1,0,500),300,50);
        pending.tick(55,false);
        check(rec.commits.equals(List.of(CODE,"","original")) && third.outputLanguage.equals("en"),
                "alternate cannot replace a nonempty primary without judgment");
    }

    public static void main(String[] args)throws Exception{
        for(int rate:new int[]{16000,44100,48000}){
            short[] input=new short[rate*2+43];
            for(int i=0;i<input.length;i++)input[i]=(short)(i*97);
            short[] all=new AudioPipeline(rate).convert(input,input.length);
            AudioPipeline stream=new AudioPipeline(rate);
            int pos=0;
            for(int i=0;i<input.length;i+=713){
                short[] part=Arrays.copyOfRange(input,i,Math.min(i+713,input.length));
                for(short sample:stream.convert(part,part.length))
                    if(sample!=all[pos++])throw new AssertionError("resampler phase");
            }
            check(pos==all.length && pos==input.length*16000/rate,"split reads preserve samples "+rate);
        }
        for(int rate:new int[]{16000,44100,48000}){
            short[] samples=new short[rate+37];
            for(int i=0;i<samples.length;i++)samples[i]=(short)(i%2==0?32767:-32768);
            short[] off=new AudioPipeline(rate,false).convert(samples,samples.length);
            check(Arrays.equals(off,new AudioPipeline(rate).convert(samples,samples.length))
                    && (rate!=16000||Arrays.equals(samples,off)),"baseline identity "+rate);
            short[] on=new AudioPipeline(rate,true).convert(samples,samples.length);
            AudioPipeline split=new AudioPipeline(rate,true);
            int pos=0;
            for(int i=0;i<samples.length;i+=411){
                short[] part=Arrays.copyOfRange(samples,i,Math.min(samples.length,i+411));
                for(short sample:split.convert(part,part.length))
                    if(on[pos++]!=sample)throw new AssertionError("state continuity");
            }
            check(pos==on.length && pos==off.length,"filter phase and sample count "+rate);
        }
        short[] shortCue={2,-3,4,0,-4,1,3,-2};
        AudioPipeline filter=new AudioPipeline(16000,true);
        check(Arrays.equals(shortCue,filter.convert(shortCue,shortCue.length)),"quiet short onset preserved");
        short[] dc=new short[2000];Arrays.fill(dc,Short.MAX_VALUE);
        short[] filtered=filter.convert(dc,dc.length);
        check(filtered[0]>32000 && filtered[1999]==0,"DC decays");
        check(filter.convert(new short[]{Short.MIN_VALUE},1)[0]==Short.MIN_VALUE,"step saturates without wrapping");
        check(new AudioPipeline(16000,true).convert(new short[]{0},1)[0]==0,"fresh capture clears all filter state");
        Recorder rec=new Recorder();
        PendingSpeech order=new PendingSpeech(rec,rec);
        var truncated=order.begin("fa",true,null);
        truncated.expected=500;
        truncated.other=cli(true,450);
        order.cut(truncated,code(),600,1);order.tick(2,false);
        check(rec.commits.equals(List.of(CODE)) && rec.prompts.isEmpty(),"truncated alternate rejected");
        AtomicLong n=new AtomicLong();
        AtomicInteger cuts=new AtomicInteger();
        try(LanguageRouter router=new LanguageRouter(List.of("fa","en"),(a,b)->"fa",new LanguageRouter.Sink(){
            public void begin(String lang){}
            public void audio(short[] p,int count){
                for(int i=0;i<count;i++)if(p[i]!=(short)n.getAndIncrement())throw new AssertionError("PCM drift");
            }
            public void end(){cuts.incrementAndGet();}
            public void discard(){}
        },true)){
            router.parallel();
            short[] chunk=new short[1600];
            for(int i=0;i<600;i++){
                for(int j=0;j<chunk.length;j++)chunk[j]=(short)(1600*i+j);
                router.push(chunk,chunk.length);
                if(i==15)check(n.get()==12800,"live parallel lookback 800 ms after language selection");
            }
            router.finish();
        }
        check(n.get()==960000 && cuts.get()>=8,"one minute, short rolls and exact sample order");
        emptyPrimaryFallback();ordered();threaded(List.of("fa","en"));threaded(List.of("fa","en","fr"));
        System.out.println(checks+" integration checks passed. Synthetic decoder and judge.");
    }
}
