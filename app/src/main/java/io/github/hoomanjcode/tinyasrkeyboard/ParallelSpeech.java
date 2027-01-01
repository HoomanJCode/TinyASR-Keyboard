package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** Queues are confined to a take. No engine handle, prompt, or transcript crosses into another take. */
final class ParallelSpeech implements AutoCloseable {
    interface Policy extends AutoCloseable {
        boolean allowed();
        default boolean canJudge(){return allowed();}
        String choose(MixedTail.Request r,AtomicBoolean cancel)throws Exception;
        void close();
    }
    interface Decoder extends AutoCloseable {
        byte[] push(short[] pcm,int count)throws Exception;
        byte[] finish()throws Exception;
        void close();
    }
    interface Factory {
        Decoder open(String language)throws Exception;
        default void releaseThread(){}
    }
    static final String PREF="speech.parallel";
    private static final Semaphore SLOT=new Semaphore(1);
    private static long now(){return System.nanoTime()/1000000;}
    static boolean lang(String code,String language){return code.equals(language)||code.startsWith(language+"-");}
    static boolean supported(Collection<String> codes){
        return codes.size()>=2 && codes.size()<=3 && codes.stream().anyMatch(c->lang(c,"fa"))
                && codes.stream().anyMatch(c->lang(c,"en"));
    }
    private static ThreadPoolExecutor serial(int depth,String name,Runnable done) {
        return new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(depth),
                r->new Thread(r,name)){
            protected void terminated(){done.run();}
        };
    }
    private final AtomicBoolean disabled=new AtomicBoolean(),closed=new AtomicBoolean();
    private final AtomicInteger workers=new AtomicInteger(), alternateSessions=new AtomicInteger();
    private final AtomicLong alternateSamples=new AtomicLong();
    private final List<Lane> lanes=new ArrayList<>();
    private final Policy policy;
    private final Factory factory;
    private final BlockingQueue<Boolean> wake=new ArrayBlockingQueue<>(1);
    private final PendingSpeech pending;
    private final ThreadPoolExecutor judge;
    private final BooleanSupplier cancelled;
    private final AtomicBoolean busy=new AtomicBoolean();
    private long checkAt,askAt,expected,primarySamples;
    private int currentRevision=-1;
    private PendingSpeech.Segment current;
    private String reason="";
    private void released(){if(workers.decrementAndGet()==0)SLOT.release();}
    private final class Lane {
        final ThreadPoolExecutor worker=serial(34,"TinyASR-alternate",ParallelSpeech.this::released);
        private Decoder engine;
        private StreamingText text;
        private long samples;
        private boolean comparison;
        private PendingSpeech.Segment owner;
        void schedule(Runnable r){
            try{worker.execute(r);}
            catch(RejectedExecutionException full){disabled.set(true);}
        }
        void clear(){if(engine!=null)engine.close();engine=null;text=null;owner=null;}
        void start(PendingSpeech.Segment segment,String code){
            schedule(()->{
                clear();
                if(inactive()||segment.retired)return;
                try{
                    comparison=code.equals(segment.alternateLanguage);owner=segment;samples=0;
                    engine=factory.open(code);
                    text=new StreamingText(code,true);
                    alternateSessions.incrementAndGet();
                }catch(Exception|LinkageError|OutOfMemoryError e){disabled.set(true);clear();}
            });
        }
        void block(PendingSpeech.Segment segment,short[] pcm,int count){
            short[] copy=Arrays.copyOf(pcm,count);
            schedule(()->{
                try{
                    if(inactive()||segment.retired||owner!=segment)return;
                    int last=text.revision();
                    text.apply(engine.push(copy,count));samples+=count;
                    alternateSamples.addAndGet(count);
                    if(comparison && segment.merge && text.revision()!=last)
                        publish(segment,false);
                }catch(Exception|LinkageError|OutOfMemoryError e){disabled.set(true);}
                finally{Arrays.fill(copy,(short)0);}
            });
        }
        void publish(PendingSpeech.Segment segment,boolean last){
            if(segment.retired||inactive())return;
            segment.other=new PendingSpeech.Result(text.snapshot(last),samples,last);
            wake.offer(true);
        }
        void seal(PendingSpeech.Segment segment){
            schedule(()->{
                try{
                    if(inactive()||segment.retired||owner!=segment)return;
                    text.apply(engine.finish());
                    if(comparison)publish(segment,true);
                }catch(Exception|LinkageError|OutOfMemoryError e){disabled.set(true);}
                finally{clear();wake.offer(true);}
            });
        }
        void shutdown(){
            // Running native calls remain on their owning threads. Drain only unstarted tasks.
            worker.getQueue().clear();
            worker.execute(()->{try{clear();}finally{factory.releaseThread();}});worker.shutdown();
        }
    }
    static ParallelSpeech open(List<String> codes,Factory factory,Policy policy,BooleanSupplier cancel,
                               PendingSpeech.Output output) {
        if(!supported(codes)||!policy.allowed()||!SLOT.tryAcquire())return null;
        try{return new ParallelSpeech(codes,factory,policy,cancel,output);}
        catch(RuntimeException|Error failed){SLOT.release();throw failed;}
    }
    private final List<String> codes;
    private ParallelSpeech(List<String> langs,Factory factory,Policy policy,BooleanSupplier cancel,
                           PendingSpeech.Output output){
        codes=new ArrayList<>(langs);this.policy=policy;this.factory=factory;cancelled=cancel;
        workers.set(codes.size());
        for(int i=1;i<codes.size();i++)lanes.add(new Lane());
        judge=serial(1,"TinyASR-judge",this::released);
        pending=new PendingSpeech(output,this::ask);
    }
    private boolean inactive(){return closed.get()||disabled.get()||cancelled.getAsBoolean();}
    private CompletableFuture<String> ask(MixedTail.Request r) {
        long time=now();
        if(inactive()||time<askAt||!busy.compareAndSet(false,true))return null;
        askAt=time+600;
        CompletableFuture<String> result=new CompletableFuture<>();
        AtomicBoolean token=new AtomicBoolean();
        result.whenComplete((s,e)->{token.set(true);wake.offer(true);});
        judge.execute(()->{
            try {
                if(!inactive() && !token.get() && now()<r.deadline && policy.canJudge())
                    result.complete(policy.choose(r,token));
                else result.complete("");
            } catch(Exception|LinkageError|OutOfMemoryError error) {result.complete("");}
            finally {busy.set(false);wake.offer(true);}
        });
        return result;
    }
    void begin(String base)throws Exception {
        tick();
        expected=0;
        String alternate=null;
        for(String code:codes){
            if(lang(base,"fa")&&lang(code,"en") || lang(base,"en")&&lang(code,"fa")){
                alternate=code;
                break;
            }
        }
        current=pending.begin(base,lang(base,"fa")&&!inactive()&&policy.canJudge(),alternate);
        int i=0;
        if(!inactive())for(String code:codes)if(!base.equals(code))lanes.get(i++).start(current,code);
    }
    void offer(short[] pcm,int n){
        expected+=n;primarySamples+=n;
        if(!inactive())for(Lane lane:lanes)lane.block(current,pcm,n);
    }
    void preview(StreamingText text)throws Exception {
        if(current.primary==null || currentRevision!=text.revision()){
            currentRevision=text.revision();
            current.primary=text.snapshot(false);
        }
        tick();
    }
    void seal(){if(!inactive())for(Lane lane:lanes)lane.seal(current);}
    void end(StreamingText text,long through)throws Exception {
        current.expected=expected;
        pending.cut(current,text.snapshot(true),through,now());
        current=null;tick();
    }
    void tick()throws Exception{
        if(cancelled.getAsBoolean()){pending.cancel();return;}
        long time=now();
        if(time>=checkAt && !inactive()){
            checkAt=time+1200;
            if(!policy.allowed()){reason=" · capacity";disabled.set(true);}
        }
        pending.tick(time,inactive());
    }
    boolean awaitUpdate(long millis)throws InterruptedException {
        return wake.poll(millis,TimeUnit.MILLISECONDS)!=null;
    }
    void finish()throws Exception {
        long end=now()+PendingSpeech.GRACE;
        while(pending.pending() && !cancelled.getAsBoolean()){
            tick();
            if(!pending.pending())break;
            long left=end-now();
            if(left<=0){pending.expire();break;}
            awaitUpdate(Math.min(45,left));
        }
    }
    String summary(){
        return " • parallel "+codes.size()+(disabled.get()&&reason.isEmpty()?" · decoder fallback":reason)
                +" • alternate sessions "+alternateSessions.get()+" • alternate samples "+alternateSamples.get()
                +" • primary samples "+primarySamples+" • alternate fallbacks "+pending.alternateFallbacks
                +" • Gemma "+pending.merged+"/"+pending.checked+" • timeouts "+pending.timeouts;
    }
    public void close(){
        if(!closed.compareAndSet(false,true))return;
        pending.cancel();
        for(Lane lane:lanes)lane.shutdown();
        judge.getQueue().clear();
        judge.execute(policy::close);judge.shutdown();
    }
}
