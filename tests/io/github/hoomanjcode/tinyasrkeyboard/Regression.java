package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
import java.util.concurrent.*;
import static java.lang.System.out;

public final class Regression {
    static final MixedTail.Owner OWNER=new MixedTail.Owner(7,9,1);
    static final String FA="میخوام یوآی رو تغییر بدم";
    static final String EN="میخوام UI رو تغییر بدم";
    static int checks;
    static void eq(String name, Object want, Object got) {
        if (!Objects.equals(want,got)) throw new AssertionError(name+": "+want+" != "+got);
        checks++; out.println("PASS  "+name);
    }
    static MixedTail.Tick tick(int start,int end,double x) {
        return new MixedTail.Tick(start,end,false,x,x);
    }
    static MixedTail.Track words(String text,double x,int... times) {
        var list=new ArrayList<MixedTail.Tick>();
        for(int i=0;i<times.length;i+=2) list.add(tick(times[i],times[i+1],x));
        return new MixedTail.Track(text,list);
    }
    static MixedTail.Track fa(String text) { return words(text,-1,0,400,500,900,1000,1150,1200,1600,1700,2050); }
    static MixedTail.Track ui(int delta,double x) { return words("UI",x,500+delta,900+delta); }
    static MixedTail.View step(MixedTail m,int rev,long now,boolean stop,MixedTail.Track base,
                                MixedTail.Track alt,boolean judge) {
        return m.update(new MixedTail.Frame(OWNER,rev,rev*1600L,stop,base,alt,true),now,judge);
    }
    static MixedTail.View next(MixedTail m,int rev,boolean stop,MixedTail.Track alt) {
        return step(m,rev,rev*200L,stop,fa(FA),alt,true);
    }
    static MixedTail fresh() { return new MixedTail(OWNER); }
    static void windows() {
        eq("final-only with strong independent scores, 60 ms jitter",EN,next(fresh(),1,true,ui(60,.99)).tail());
        eq("unavailable alternate",FA,next(fresh(),1,true,null).tail());
        eq("weak evidence",FA,next(fresh(),1,true,ui(0,.46)).tail());
        eq("unknown final-only evidence",FA,next(fresh(),1,true,ui(0,-1)).tail());
        eq("bad timestamp",FA,next(fresh(),1,true,words("UI",.99,900,500)).tail());
        eq("unrelated window",FA,next(fresh(),1,true,ui(220,.99)).tail());
        eq("unrelated Persian anchor","میخوام کتاب رو تغییر بدم",step(fresh(),1,1,true,
                fa("میخوام کتاب رو تغییر بدم"),ui(0,.99),true).tail());
        eq("Persian homophone",null,step(fresh(),1,1,true,fa("میخوام مار رو تغییر بدم"),
                words("mar",.99,500,900),true).request());
        eq("name",null,next(fresh(),1,true,words("Alice",.99,500,900)).request());
        eq("code",null,next(fresh(),1,true,words("UI.v2",.99,500,900)).request());
        eq("mixed base preserved","میخوام UI، رو تغییر بدم",step(fresh(),1,1,true,
                fa("میخوام UI، رو تغییر بدم"),ui(0,.99),true).tail());
        eq("preserve punctuation and spacing","میخوام  UI، رو تغییر بدم",step(fresh(),1,1,true,
                fa("میخوام  یوآی، رو تغییر بدم"),ui(0,.99),true).tail());
        var locked=new ArrayList<>(fa(FA).time());
        locked.set(1,new MixedTail.Tick(500,900,true,-1,-1));
        eq("user/proper noun lock",FA,step(fresh(),1,1,true,new MixedTail.Track(FA,locked),ui(0,.99),true).tail());
        var split=words("حالا یو آی رو عوض کن",-1,0,400,500,690,710,900,920,1100,1120,1500,1510,1700);
        eq("two Persian tokens to one English token","حالا UI رو عوض کن",
                step(fresh(),1,1,true,split,ui(60,.99),true).tail());
        var joined=words("این ریلتایم اجرا میشه",-1,0,300,400,1200,1260,1600,1650,2050);
        eq("one Persian token to two English tokens","این real time اجرا میشه",step(fresh(),1,1,true,joined,
                words("real time",.99,480,860,880,1280),false).tail());
        var both=words("حالا یوآی و ریل تایم رو عوض کن",-1,0,400,500,900,910,1030,1100,1430,1470,1800,
                1900,2100,2150,2450,2500,2750);
        var alt=words("UI real-time",.99,560,960,1160,1860);
        eq("two anchored changes, Persian continuation","حالا UI و real-time رو عوض کن",
                step(fresh(),1,1,true,both,alt,false).tail());
        var twice=words("میخوام یوآی رو ببینم کلمه یوآی رو درست میگه",-1,
                0,400,500,900,980,1120,1200,1650,1700,1980,2010,2410,2450,2600,2650,2950,3000,3300);
        eq("same word at separate timestamps","میخوام UI رو ببینم کلمه UI رو درست میگه",
                step(fresh(),1,1,true,twice,words("UI UI",.99,560,960,2070,2470),false).tail());
        var partial=fresh();
        eq("one partial insufficient",FA,next(partial,1,false,ui(0,.99)).tail());
        next(partial,2,false,ui(45,.99));
        next(partial,3,false,words("",-1));
        eq("two prior votes despite missing interim",EN,next(partial,4,false,ui(60,.99)).tail());
        eq("no flash on empty partial",EN,next(partial,5,false,words("",-1)).tail());
        eq("final contradiction wins",FA,next(partial,6,true,words("we",.99,500,900)).tail());
        var replay=fresh();
        for (int i=1;i<=4;i++) replay.update(new MixedTail.Frame(OWNER,i,99,false,fa(FA),ui(0,.99),true),200*i,true);
        eq("replayed sample cannot vote",FA,replay.preview());
        var empty=fresh();
        for(int i=1;i<=4;i++) step(empty,i,i*300,false,fa(FA),ui(0,-1),false);
        eq("no judge and no calibrated score",FA,empty.preview());
    }
    static MixedTail.Request request(MixedTail m,boolean last) {
        next(m,1,false,ui(0,-1));
        step(m,2,400,false,fa(FA),ui(30,-1),false);
        return Objects.requireNonNull(next(m,3,last,ui(60,-1)).request());
    }
    static void selection() {
        var t=fresh(); var r=request(t,false);
        eq("stable, scoreless choice",true,r.prompt().contains("یوآی -> UI"));
        eq("Gemma chat turns",true,r.prompt().startsWith("<start_of_turn>user\n")
                && r.prompt().endsWith("<end_of_turn>\n<start_of_turn>model\n"));
        eq("bounded prompt",true,r.choices().size()<=6 && r.prompt().length()<=480);
        eq("choose 1",true,t.answer(r,"1",620));
        eq("live composed",EN,t.preview());
        eq("single-use ticket",false,t.answer(r,"1",625));
        eq("carry matched decision to final",EN,next(t,4,true,ui(15,-1)).tail());
        eq("one final commit",EN,t.flush(OWNER,4,800).orElseThrow().tail());
        eq("duplicate stop",true,t.flush(OWNER,4,810).isEmpty());
        for(String invalid : List.of("0","UI","1,1","6","1,2","1\n2","1,1,1,1")) {
            var m=fresh(); var q=request(m,true);
            eq("reject "+invalid.replace('\n','_'),false,m.answer(q,invalid,620));
            if (!FA.equals(m.preview())) throw new AssertionError("partial mutation");
        }
        var m=fresh(); var q=request(m,false);
        eq("cadence",null,next(m,4,false,ui(10,-1)).request());
        eq("stale revision",false,m.answer(q,"1",810));
        eq("stale session",false,fresh().answer(q,"1",820));
        eq("older frame", "ignored",next(m,1,false,ui(0,.99)).reason());
        var closed=fresh(); var req=request(closed,true);
        closed.cancel();
        eq("cancel on edit",false,closed.answer(req,"1",610));
        eq("no write after edit",true,closed.flush(OWNER,3,1200).isEmpty());
        var timeout=fresh(); var pend=request(timeout,true);
        eq("deadline not reached",true,timeout.flush(OWNER,3,1240).isEmpty());
        eq("wrong editor",true,timeout.flush(new MixedTail.Owner(7,10,1),3,1255).isEmpty());
        eq("wrong revision",true,timeout.flush(OWNER,2,1255).isEmpty());
        eq("timeout uses base",FA,timeout.flush(OWNER,3,1255).orElseThrow().tail());
        eq("late answer ignored",false,timeout.answer(pend,"1",960));
        eq("no reopen", "ignored",next(timeout,4,true,ui(0,.99)).reason());
        var unsafe=fresh(); request(unsafe,false);
        unsafe.update(new MixedTail.Frame(OWNER,4,8000,true,fa(FA),ui(0,.99),false),880,true);
        eq("ineligible clears tail","",unsafe.preview());
        var phrase=fresh();
        var base=words("این ریل تایم درسته",-1,0,400,500,900,930,1320,1390,1690);
        var alt=words("real-time",-1,560,1380);
        step(phrase,1,100,false,base,alt,true);
        var ask=step(phrase,2,320,false,base,alt,true).request();
        eq("scoreless stable multiword SLM",true,phrase.answer(ask,"1",350));
        eq("scoreless phrase merge","این real-time درسته",phrase.preview());
    }
    static void streams() throws Exception {
        var pcm=new Pipes.Pcm(3);
        short[] scratch={3,5,7};
        var block=new Pipes.Pcm.Block();
        pcm.offer(scratch,3); scratch[0]=21; pcm.offer(scratch,2); pcm.stop();
        eq("stop rejects audio",Pipes.Status.ENDED,pcm.offer(scratch,2));
        for(int i=0;i<3;i++) {
            pcm.take(i,block);
            eq("PCM lane "+i,true,block.firstSample==0 && block.length==3 && block.data[0]==3);
            pcm.take(i,block);
            eq("same next clock "+i,true,block.firstSample==3 && block.length==2 && block.data[0]==21);
            eq("drain "+i,Pipes.Status.ENDED,pcm.take(i,block));
        }
        var slow=new Pipes.Pcm(2);
        for(int i=0;i<17;i++) { slow.offer(scratch,3); slow.take(0,block); }
        eq("slow alternate detached",Pipes.Status.DETACHED,slow.take(1,block));
        slow.cancel();
        eq("cancel primary",Pipes.Status.DETACHED,slow.take(0,block));
        var full=new Pipes.Pcm(1);
        for(int i=0;i<16;i++) full.offer(scratch,3);
        eq("bounded primary overrun",Pipes.Status.OVERRUN,full.offer(scratch,3));
        var t=fresh(); var req=request(t,false);
        var callbacks=new ArrayBlockingQueue<Runnable>(1);
        CountDownLatch release=new CountDownLatch(1);
        try (var runner=new Pipes.SingleFlight()) {
            eq("asynchronous offer",true,runner.offer(req,(prompt,end)->{release.await();return "1";},
                    callbacks::add,(q,reply)->t.answer(q,reply,625)));
            eq("single-flight backpressure",false,runner.offer(req,(s,d)->"0",callbacks::add,(r,a)->{}));
            release.countDown(); Objects.requireNonNull(callbacks.poll(4,TimeUnit.SECONDS)).run();
            eq("async delivery on owner",EN,t.preview());
        }
    }
    public static void main(String[] args) throws Exception {
        windows(); selection(); streams();
        out.println(checks+" checks passed. Synthetic inputs only.");
    }
}
