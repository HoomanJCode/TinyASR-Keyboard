package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.util.concurrent.*;

/** Serial decoder owns this small ordered window. Alternate and judge threads only publish immutable values. */
final class PendingSpeech {
    static final int MAX_PENDING=3;
    static final long GRACE=1050;
    interface Output {
        void preview(int id,String language,String text);
        void commit(int id,String language,String text,long through) throws Exception;
    }
    interface Judge {
        CompletableFuture<String> ask(MixedTail.Request request);
    }
    static final class Result {
        final MixedTail.Track track;
        final long samples;
        final boolean last;
        Result(MixedTail.Track track,long samples,boolean last) {
            this.track=track;this.samples=samples;this.last=last;
        }
    }
    static final class Segment {
        final MixedTail.Owner key;
        final MixedTail tail;
        final String alternateLanguage;
        String outputLanguage;
        final int id;
        final boolean merge;
        volatile Result other;
        volatile boolean retired;
        MixedTail.Track primary;
        Result seen;
        MixedTail.Track seenBase;
        long through,deadline=Long.MAX_VALUE,revision,expected=-1;
        boolean cut,finalized,ready;
        String display="",shown=null;
        MixedTail.Request ticket;
        CompletableFuture<String> reply;
        Segment(int id,String lang,boolean merge,String alternateLanguage) {
            this.outputLanguage=lang;this.id=id;this.merge=merge;this.alternateLanguage=alternateLanguage;
            key=new MixedTail.Owner(0,0,id);
            tail=new MixedTail(key);
        }
        void release(){
            retired=true;
            if(reply!=null)reply.cancel(false);
            tail.cancel();other=null;seen=null;primary=null;seenBase=null;display="";
        }
    }
    private final Deque<Segment> queue=new ArrayDeque<>();
    private final Output out;
    private final Judge judge;
    private int next,watermark;
    int checked,merged,timeouts,alternateFallbacks;
    PendingSpeech(Output out,Judge judge){this.out=out;this.judge=judge;}
    Segment begin(String lang,boolean pair,String alternateLanguage) throws Exception {
        if(queue.size()==MAX_PENDING){fallback(queue.getFirst());drain();}
        Segment s=new Segment(next++,lang,pair,alternateLanguage);
        queue.addLast(s);
        return s;
    }
    void cut(Segment s,MixedTail.Track base,long through,long now){
        s.primary=base;s.cut=true;s.through=through;s.deadline=now+GRACE;
    }
    private void fallback(Segment s) {
        if(s.ready)return;
        if(!s.cut)throw new IllegalStateException("Segment still open");
        s.display=s.primary.raw;s.ready=true;timeouts++;
    }
    private static boolean valid(MixedTail.Track t){
        return t!=null && t.raw.length()<=MixedTail.MAX_CHARS && t.time.size()<=MixedTail.LIMIT
            && !t.raw.matches("(?s).*[0-9۰-۹٠-٩@/<>\\p{Cc}].*");
    }
    private static boolean unchanged(MixedTail.Track a,MixedTail.Track b){
        if(a==null||b==null||!a.raw.equals(b.raw)||a.time.size()!=b.time.size())return false;
        for(int i=0;i<a.time.size();i++){
            MixedTail.Tick x=a.time.get(i),y=b.time.get(i);
            if(x.start<0||x.end<=x.start||y.start<0||y.end<=y.start
                    ||Math.abs(x.start-y.start)>25||Math.abs(x.end-y.end)>25
                    ||x.english!=y.english||x.confidence!=y.confidence||x.locked!=y.locked)return false;
        }
        return true;
    }
    private void process(Segment s,long now,boolean unavailable) {
        if(s.ready||s.primary==null)return;
        if(now>=s.deadline){fallback(s);return;}
        Result alt=s.other;
        // Both routes get the same 16 kHz span. The final must cover it exactly.
        if(s.cut && alt!=null && alt.last && s.expected>=0 && alt.samples!=s.expected){
            fallback(s);return;
        }
        if(s.cut && s.expected>0 && s.primary.raw.isEmpty() && s.alternateLanguage!=null && !unavailable) {
            s.display=s.primary.raw;
            if(alt==null || !alt.last)return;
            // A sealed, complete alternate can recover an otherwise empty segment.
            if(valid(alt.track) && !alt.track.raw.isEmpty()) {
                s.display=alt.track.raw;
                s.outputLanguage=s.alternateLanguage;
                alternateFallbacks++;
            }
            s.ready=true;
            return;
        }
        if(!s.merge || unavailable || !valid(s.primary) || (alt!=null && !valid(alt.track))) {
            s.display=s.primary.raw;s.ready=s.cut;
            if(s.reply!=null)s.reply.cancel(false);
            s.reply=null;s.ticket=null;s.seen=null;s.seenBase=null;
            return;
        }
        boolean both=s.cut && alt!=null && alt.last;
        // Repeated identical partials must not continually cancel the only in-flight choice.
        // A text/lock change or meaningful timing change invalidates it immediately.
        boolean duplicate=s.ticket!=null && alt!=null && s.seen!=null
                && unchanged(s.seenBase,s.primary) && unchanged(s.seen.track,alt.track);
        if(!s.finalized && !duplicate && (s.seenBase!=s.primary || alt!=s.seen || both)){
            if(alt==null){s.display=s.primary.raw;return;}
            s.seen=alt;s.seenBase=s.primary;
            if(s.reply!=null)s.reply.cancel(false);
            s.reply=null;
            MixedTail.View v=s.tail.update(new MixedTail.Frame(s.key,++s.revision,alt.samples,both,
                    s.primary,alt.track,true),now,true);
            s.display=v.tail;s.ticket=v.request;
            s.finalized=both;
        }
        if(s.ticket!=null) {
            if(s.reply==null && now<s.ticket.deadline){
                s.reply=judge.ask(s.ticket);
                if(s.reply!=null)checked++;
            }
            if(now>=s.ticket.deadline || s.reply!=null && s.reply.isDone()){
                String answer="";
                if(s.reply!=null) {
                    if(!s.reply.isCompletedExceptionally())answer=s.reply.getNow("");
                    s.reply.cancel(false);
                }
                if(s.tail.answer(s.ticket,answer,now))merged++;
                s.display=s.tail.preview();s.reply=null;s.ticket=null;
                if(duplicate && both)s.finalized=true;
            }
        }
        if(s.finalized && s.ticket==null)s.ready=true;
    }
    void tick(long now,boolean unavailable)throws Exception{
        for(Segment s:queue)process(s,now,unavailable);
        drain();
    }
    private void drain()throws Exception {
        while(!queue.isEmpty()) {
            Segment s=queue.getFirst();
            if(!s.ready){
                if(!s.display.equals(s.shown) && !s.display.isEmpty()){
                    s.shown=s.display;out.preview(s.id,s.outputLanguage,s.display);
                }
                break;
            }
            if(s.id!=watermark)throw new IllegalStateException("Out of order");
            queue.removeFirst();watermark++;
            try {out.commit(s.id,s.outputLanguage,s.display,s.through);}
            finally {s.release();}
        }
    }
    boolean pending(){return !queue.isEmpty();}
    void expire()throws Exception{for(Segment s:queue)fallback(s);drain();}
    void cancel(){for(Segment s:queue)s.release();queue.clear();}
}
