package io.github.hoomanjcode.tinyasrkeyboard;

import android.os.*;
import android.content.*;
import java.lang.ref.WeakReference;

/** Main-thread, one-shot return channel. No URI, editor text or intent payload here. */
final class FileTranscript {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static FileTranscript current;
    private static long sequence;
    final long id=++sequence;
    private final WeakReference<KeyboardService> source;
    private long expires;
    private boolean opened;
    private String value;
    private final Runnable timeout=this::clear;
    private FileTranscript(KeyboardService ime){source=new WeakReference<>(ime);}
    private void expireAfter(long millis){
        main.removeCallbacks(timeout);
        expires=SystemClock.elapsedRealtime()+millis;
        main.postDelayed(timeout,millis);
    }
    static FileTranscript get(){
        if(current!=null&&SystemClock.elapsedRealtime()>=current.expires)current.clear();
        return current;
    }
    static FileTranscript start(KeyboardService ime){
        if(get()!=null)return null;
        current=new FileTranscript(ime);
        current.expireAfter(15000);
        return current;
    }
    static FileTranscript claim(long id){
        FileTranscript job=get();
        if(job==null||job.id!=id||job.opened)return null;
        job.opened=true;
        job.expireAfter(2*60*60*1000L);
        return job;
    }
    boolean publish(String result){
        if(get()!=this||!opened||value!=null||result==null||result.trim().isEmpty()
                ||result.length()>FilePcm.MAX_TEXT)return false;
        value=result;
        expireAfter(300000);
        return true;
    }
    String text(){return get()==this?value:null;}
    static boolean ready(){FileTranscript job=get();return job!=null&&job.value!=null;}
    // Only the explicit Copy button in an eligible, visible review may call this.
    void copyFromReview(ClipboardManager clipboard){
        String transcript=text();
        if(transcript==null||clipboard==null)return;
        ClipData data=ClipData.newPlainText("TinyASR",transcript);
        PersistableBundle extras=new PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
        data.getDescription().setExtras(extras);
        clipboard.setPrimaryClip(data);
    }
    void returned(){
        KeyboardService ime=source.get();
        if(ime!=null&&text()!=null)ime.transcriptReturned(this);
    }
    void clear(){
        if(current!=this)return;
        main.removeCallbacks(timeout);
        value=null;current=null;
        KeyboardService ime=source.get();
        if(ime!=null)ime.forgetTranscript();
        KeyboardService.expireTranscriptPreview();
    }
}
