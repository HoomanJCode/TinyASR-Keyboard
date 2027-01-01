package io.github.hoomanjcode.tinyasrkeyboard;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.AudioRecordingConfiguration;
import android.os.Process;
import android.os.SystemClock;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;



/** Single-use recording. Capture never waits for native inference; queue exhaustion is explicit. */
final class LiveDictation {
    interface Listener {
        void level(int ticket, double db);
        void limit();
        void stopped();
        void partial(int segment,String language,String text);
        void segment(int index,String language,String text,long through) throws IOException;
        void done(String text, String error, String diagnostics);
    }
    private final ModelStore models;
    private final String language;
    private final ModelStore.Plan plan;
    private final Listener listener;
    private final CaptureQueue queue;
    private final RollingPcm pcm;
    private final AudioPipeline.Meter meter = new AudioPipeline.Meter();
    final DictationState state = new DictationState();
    private volatile boolean captureEnded, silenced;
    private volatile String captureError;
    private volatile int captureRate, sourceId;
    private long deliveredSamples;
    private int recoveries, committedSegments;
    private final boolean rolling;
    private final ParallelSpeech.Policy policy;
    LiveDictation(ModelStore store,ModelStore.Plan plan,boolean rolling,ParallelSpeech.Policy policy,Listener listener) {
        this.rolling=rolling;
        this.policy=policy;
        queue=rolling?null:new CaptureQueue(60);
        pcm=rolling?new RollingPcm(LanguageRouter.MAX_ROLL+2*LanguageRouter.WINDOW
                +LanguageRouter.HOP+6*AudioPipeline.OUT,LanguageRouter.WINDOW):null;
        this.models=store;this.plan=plan;this.listener=listener;
        language=plan.routes.keySet().iterator().next();
    }
    // The two IME services share one hardware gate, so two recorders can never overlap.
    private Thread reader;
    void start(Object microphone){
        if(!state.start())throw new IllegalStateException();
        reader=new Thread(()->{
            synchronized(microphone){capture();}
        },"TinyASR-microphone");
        reader.start();
    }
    void cancel(){
        state.cancel();
        discardAudio();
        // An in-flight conversion may still be returning its last block.
        if(reader!=null&&reader.isAlive())reader.interrupt();
    }
    void acceptAudioThrough(long through){if(pcm!=null)pcm.settle(through);}
    private void discardAudio(){if(pcm!=null)pcm.clear();else queue.clear();}
    private boolean audioEmpty(){return pcm!=null?pcm.isEmpty():queue.isEmpty();}
    private short[] pollAudio()throws InterruptedException{return pcm!=null?pcm.poll(45):queue.poll(45);}
    private void appendAudio(short[] block,int count,int wait)throws IOException,InterruptedException{
        if(pcm==null){
            queue.offer(count==block.length?block:Arrays.copyOf(block,count),wait);
        }else{
            try{pcm.append(block,count,wait);}
            finally{Arrays.fill(block,(short)0);}
        }
    }
    private AudioRecord open(int ticket) throws IOException {
        boolean alternate=models.prefs.getBoolean("developerMode",false)&&models.prefs.getBoolean("recognitionMic",false);
        int[] sources=alternate?new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION,MediaRecorder.AudioSource.MIC}:new int[]{MediaRecorder.AudioSource.MIC,MediaRecorder.AudioSource.VOICE_RECOGNITION};
        for(int source:sources)for(int rate:new int[]{16000,48000,44100}){
            if(!state.recording(ticket))return null;
            int min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)continue;
            AudioRecord rec=null;
            try{
                rec=new AudioRecord(source,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,rate*2/4));
                if(rec.getState()==AudioRecord.STATE_INITIALIZED && state.recording(ticket)){
                    rec.startRecording();
                    if(state.recording(ticket)&&rec.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING){
                        captureRate=rec.getSampleRate();sourceId=source;return rec;
                    }
                    try{rec.stop();}catch(RuntimeException ignored){}
                }
            }catch(SecurityException ex){if(rec!=null)rec.release();throw ex;}
             catch(IllegalArgumentException|IllegalStateException ex){/* fallback to next input configuration */}
            if(rec!=null)rec.release();
            if(!state.recording(ticket))return null;
        }
        throw new IOException("Cannot open microphone. Check mic access and whether another app is recording.");
    }
    private void capture(){
        short[] acc=new short[1600];
        int used=0, remaining=120*AudioPipeline.OUT;
        boolean retry=false;
        AudioPipeline converter=null;
        boolean preprocess=models.prefs.getBoolean(AudioPipeline.PREPROCESS,false);
        try{
            try{Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);}catch(SecurityException ignored){}
            long lastMeter=0, lastConfig=0, mutedSince=0;
            while(rolling||remaining>0){
                int ticket=state.awaitCapture();
                if(ticket<0)break;
                if(retry){
                    Thread.sleep(120);
                    if(!state.recording(ticket))break;
                }
                retry=false;
                AudioRecord audio=open(ticket);
                if(audio==null)continue;
                short[] raw=new short[captureRate/25];
                try{
                    // A reopened capture stream has a fresh resampler phase.
                    converter=new AudioPipeline(captureRate,preprocess);
                    long lastData=SystemClock.elapsedRealtime();
                    while(rolling||remaining>0){
                        if(!state.recording(ticket))break;
                        int n=audio.read(raw,0,raw.length,AudioRecord.READ_NON_BLOCKING);
                        long now=SystemClock.elapsedRealtime();
                        boolean stalled=n==0&&now-lastData>3000;
                        if(n==AudioRecord.ERROR_DEAD_OBJECT||stalled){
                            if(recoveries>=2)throw new IOException("Microphone disconnected or stopped delivering audio.");
                            recoveries++;retry=true;break;
                        }
                        if(n<0)throw new IOException("Microphone read failed ("+n+"). Check the input source.");
                        if(n==0){Thread.sleep(8);continue;}
                        lastData=now;
                        meter.add(raw,n);
                        if(now-lastMeter>=40){
                            listener.level(ticket,meter.recentDb);
                            lastMeter=now;
                        }
                        if(now-lastConfig>=500){
                            try{
                                AudioRecordingConfiguration config=audio.getActiveRecordingConfiguration();
                                silenced=config!=null&&config.isClientSilenced();
                            }catch(RuntimeException ignored){}
                            if(silenced){
                                if(mutedSince==0)mutedSince=now;
                                else if(now-mutedSince>=1000)throw new IOException("Android muted the microphone. Check mic privacy and other recording apps.");
                            }else mutedSince=0;
                            lastConfig=now;
                        }
                        short[] mono=converter.convert(raw,n);
                        try{
                            int count=rolling?mono.length:Math.min(remaining,mono.length);
                            if(!rolling)remaining-=count;
                            for(int i=0;i<count;){
                                int take=Math.min(acc.length-used,count-i);
                                System.arraycopy(mono,i,acc,used,take);
                                used+=take;i+=take;
                                if(used==acc.length){
                                    short[] full=acc;
                                    acc=new short[1600];used=0;
                                    appendAudio(full,full.length,0);
                                }
                            }
                        }finally{Arrays.fill(mono,(short)0);}
                    }
                }finally{
                    Arrays.fill(raw,(short)0);
                    try{audio.stop();}catch(RuntimeException ignored){}
                    audio.release();
                }
            }
            if(!rolling&&remaining==0){
                if(state.accept())listener.limit();
            }
        }catch(Exception e){
            if(!state.idle()){
                captureError=e instanceof SecurityException?"Microphone permission denied. Check Android settings.":message(e);
                if(state.accept())listener.stopped();
            }
        }finally{
            if(used>0&&state.finishing()){
                try{appendAudio(acc,used,350);}
                catch(IOException|InterruptedException unavailable){
                    if(captureError==null)captureError="Could not drain the last microphone samples.";
                }
            }
            Arrays.fill(acc,(short)0);
            captureEnded=true;
            if(state.idle())discardAudio();
        }
    }
    static String message(Throwable t){String s=t.getMessage();return s==null?t.getClass().getSimpleName():s;}
    void run(NativeSpeech.Model cache){
        int revisions=0;
        QuietRetry recovery=new QuietRetry();int recoveryGain=0;
        String error=null,finalText="",parallelInfo="";short[] batch=new short[1600];int fill=0;
        try{
            if(state.idle())return;
            // Never drop a short take stopped during verification. Capture is independent.
            if(state.finishing()&&captureEnded&&audioEmpty()&&captureError==null)return;
            SpeechRoute engine;
            synchronized(ModelStore.LOCK){
                for(ModelStore.Pack file:plan.files){
                    if(state.idle())return;
                    models.verify(file);
                }
                if(state.idle())return;
                java.util.Map<String,String> paths=new java.util.LinkedHashMap<>();for(String code:plan.routes.keySet())paths.put(code,models.path(plan.routes.get(code)).toString());
                String vad=models.path(models.vad).toString();
                // For multi-pack Auto, wait for the detector to choose a pack.
                if(plan.files.size()==(paths.size()==1?2:3))cache.prepare(paths.get(language),vad);
                SpeechRoute.Segments segments=rolling?new SpeechRoute.Segments(){
                    public void preview(int index,String route,String text){
                        if(!state.idle())listener.partial(index,route,text);
                    }
                    public void silenceThrough(long through){
                        if(!state.idle())pcm.settle(through);
                    }
                    public void commit(int index,String route,String text,long through)throws IOException{
                        if(state.idle())return;
                        listener.segment(index,route,text,through);
                        if(!text.isEmpty())committedSegments++;
                    }
                }:null;
                engine=new SpeechRoute(paths,vad,models.path(models.lid).toString(),
                    s->{if(!state.idle())listener.partial(0,language,s);},cache,segments,policy,state::idle);
            }
            try(SpeechRoute owned=engine){
                if(state.idle())return;
                while(!state.idle()){
                    short[] block=pollAudio();
                    if(block==null){owned.tick();if(captureEnded&&audioEmpty())break;continue;}
                    try{
                        if(!rolling&&plan.routes.size()==1)recovery.add(block,block.length);
                        for(int i=0;i<block.length;){
                            int n=Math.min(batch.length-fill,block.length-i);
                            System.arraycopy(block,i,batch,fill,n);fill+=n;i+=n;
                            if(fill==batch.length){owned.push(batch,fill);deliveredSamples+=fill;fill=0;}
                        }
                    }finally{Arrays.fill(block,(short)0);}
                }
                if(state.idle())return;
                error=captureError;
                if(fill>0){owned.push(batch,fill);deliveredSamples+=fill;}
                owned.finish();parallelInfo=owned.diagnostics();finalText=owned.result();revisions=owned.revisions();
                if(!rolling&&error==null&&plan.routes.size()==1&&finalText.isEmpty()&&!silenced&&!state.idle()&&(recoveryGain=recovery.gain())>0){
                    owned.close();
                    cache.close(); // the rare offline recovery loads its own copy
                    short[] retry=recovery.amplified(recoveryGain);
                    try{synchronized(ModelStore.LOCK){
                        if(!state.idle())finalText=new StreamingText(language).fileText(NativeSpeech.decode(models.path(plan.routes.get(language)).toString(),models.path(models.vad).toString(),language,retry));
                    }}finally{Arrays.fill(retry,(short)0);}
                }
                if(error==null&&finalText.isEmpty()&&committedSegments==0&&(!state.finishing()||silenced))
                    error=meter.emptyMessage(language,silenced,captureRate);
            }
        }catch(Exception|LinkageError ex){error=message(ex);}
        finally{
            if(error!=null){state.accept();if(reader!=null)reader.interrupt();cache.close();}
            recovery.close();
            if(reader!=null){
                if(state.idle())reader.interrupt();
                boolean interrupted=false;
                // A broken input driver must not hold the decoder queue indefinitely.
                try{reader.join(600);}catch(InterruptedException ex){interrupted=true;}
                if(interrupted)Thread.currentThread().interrupt();
            }
            if(!rolling||state.idle())discardAudio();
            Arrays.fill(batch,(short)0);
            String diag=String.format(Locale.ROOT,"%s • %s • %d Hz • %.1fs • RMS %.0f dBFS • peak %d • %d updates • %d committed segments • %d mic recoveries • %d PCM wraps • %.1fs peak PCM%s",
                language,sourceId==MediaRecorder.AudioSource.VOICE_RECOGNITION?"speech input":"mic",captureRate,
                deliveredSamples/16000.0,meter.averageDb(),meter.peak,revisions,committedSegments,recoveries,pcm==null?0:pcm.wraps(),
                pcm==null?0.0:pcm.highWater()/16000.0,silenced?" • Android muted":recoveryGain>0?" • quiet retry ×"+recoveryGain:"");
            // Stopping a silent take is valid. Preserve real capture, permission and decoder errors.
            listener.done(finalText,error,diag+parallelInfo);
        }
    }
}
