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
        void partial(String text);
        void done(String text, String error, String diagnostics);
    }
    private final ModelStore models;
    private final String language;
    private final ModelStore.Plan plan;
    private final Listener listener;
    private final CaptureQueue queue = new CaptureQueue(60); // up to ~6s at 100ms/block
    private final AudioPipeline.Meter meter = new AudioPipeline.Meter();
    final DictationState state = new DictationState();
    private volatile boolean captureEnded, silenced;
    private volatile String captureError;
    private volatile int captureRate, sourceId;
    private long deliveredSamples;
    LiveDictation(ModelStore store,ModelStore.Plan plan,Listener listener) {
        this.models=store;this.plan=plan;this.listener=listener;
        language=plan.routes.keySet().iterator().next();
    }
    void cancel(){state.cancel();}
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
                    if(rec.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING){
                        captureRate=rec.getSampleRate();sourceId=source;return rec;
                    }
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
        int used=0, remaining=120*AudioPipeline.OUT, lastRate=0;
        AudioPipeline converter=null;
        try{
            try{Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);}catch(SecurityException ignored){}
            long lastMeter=0, lastConfig=0;
            while(remaining>0){
                int ticket=state.awaitCapture();
                if(ticket<0)break;
                AudioRecord audio=open(ticket);
                if(audio==null)continue;
                short[] raw=new short[captureRate/25];
                try{
                    if(lastRate!=captureRate){
                        lastRate=captureRate;
                        converter=new AudioPipeline(captureRate);
                    }
                    long lastData=SystemClock.elapsedRealtime();
                    while(remaining>0){
                        int n;
                        // Only the non-blocking read shares the transition lock. Open, close,
                        // conversion, callbacks and inference never hold it.
                        synchronized(state){
                            if(!state.recording(ticket))break;
                            n=audio.read(raw,0,raw.length,AudioRecord.READ_NON_BLOCKING);
                        }
                        if(n<0)throw new IOException("Microphone read failed ("+n+"). Try the other mic source.");
                        long now=SystemClock.elapsedRealtime();
                        if(n==0){
                            if(now-lastData>3000)throw new IOException("Microphone opened but delivered no samples.");
                            Thread.sleep(8);
                            continue;
                        }
                        lastData=now;
                        meter.add(raw,n);
                        if(now-lastMeter>=40){
                            listener.level(ticket,meter.recentDb);
                            lastMeter=now;
                        }
                        if(now-lastConfig>=500){
                            try{
                                AudioRecordingConfiguration config=audio.getActiveRecordingConfiguration();
                                if(config!=null&&config.isClientSilenced())silenced=true;
                            }catch(RuntimeException ignored){}
                            lastConfig=now;
                        }
                        short[] mono=converter.convert(raw,n);
                        try{
                            int count=Math.min(remaining,mono.length);
                            remaining-=count;
                            for(int i=0;i<count;){
                                int take=Math.min(acc.length-used,count-i);
                                System.arraycopy(mono,i,acc,used,take);
                                used+=take;i+=take;
                                if(used==acc.length){
                                    queue.offer(acc,0);
                                    acc=new short[1600];used=0;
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
            if(remaining==0){
                state.limit();
                listener.limit();
                state.awaitCapture(); // limit cannot resume. Only accept or cancel can wake it.
            }
            if(used>0&&state.finishing())queue.offer(Arrays.copyOf(acc,used),350);
        }catch(Exception e){
            if(!state.idle())captureError=e instanceof SecurityException?"Microphone permission denied. Check Android settings.":message(e);
        }finally{
            Arrays.fill(acc,(short)0);
            captureEnded=true;
        }
    }
    static String message(Throwable t){String s=t.getMessage();return s==null?t.getClass().getSimpleName():s;}
    void run(){
        int revisions=0;
        QuietRetry recovery=new QuietRetry();int recoveryGain=0;
        String error=null,finalText="";short[] batch=new short[1600];int fill=0;Thread reader=null;
        try{
            if(state.idle())return;
            // The same verified route, detector, decoder and sub-frame survive every pause.
            SpeechRoute engine;
            synchronized(ModelStore.LOCK){
                for(ModelStore.Pack file:plan.files){
                    if(state.idle()||state.finishing())return;
                    models.verify(file);
                }
                if(state.idle()||state.finishing())return;
                java.util.Map<String,String> paths=new java.util.LinkedHashMap<>();for(String code:plan.routes.keySet())paths.put(code,models.path(plan.routes.get(code)).toString());
                engine=new SpeechRoute(paths,models.path(models.vad).toString(),models.path(models.lid).toString(),s->{if(!state.idle()&&!state.finishing())listener.partial(s);});
            }
            try(SpeechRoute owned=engine){
                if(state.idle()||state.finishing())return;
                reader=new Thread(this::capture,"TinyASR-microphone");reader.start();
                while(!state.idle()){
                    short[] block=queue.poll(45);
                    if(block==null){if(captureEnded&&queue.isEmpty())break;continue;}
                    try{
                        if(plan.routes.size()==1)recovery.add(block,block.length);
                        for(int i=0;i<block.length;){
                            int n=Math.min(batch.length-fill,block.length-i);
                            System.arraycopy(block,i,batch,fill,n);fill+=n;i+=n;
                            if(fill==batch.length){owned.push(batch,fill);deliveredSamples+=fill;fill=0;}
                        }
                    }finally{Arrays.fill(block,(short)0);}
                }
                if(state.idle())return;
                if(captureError!=null)throw new IOException(captureError);
                if(fill>0){owned.push(batch,fill);deliveredSamples+=fill;}
                owned.finish();finalText=owned.result();revisions=owned.revisions();
                if(plan.routes.size()==1&&finalText.isEmpty()&&!silenced&&!state.idle()&&(recoveryGain=recovery.gain())>0){
                    owned.close(); // keep at most one loaded model; the fallback is local and rare
                    short[] retry=recovery.amplified(recoveryGain);
                    try{synchronized(ModelStore.LOCK){
                        if(!state.idle())finalText=new StreamingText(language).fileText(NativeSpeech.decode(models.path(plan.routes.get(language)).toString(),models.path(models.vad).toString(),language,retry));
                    }}finally{Arrays.fill(retry,(short)0);}
                }
                if(finalText.isEmpty())error=meter.emptyMessage(language,silenced,captureRate);
            }
        }catch(Exception|LinkageError ex){error=message(ex);}
        finally{
            if(error!=null)state.cancel();
            recovery.close();
            if(reader!=null){
                if(state.idle())reader.interrupt();
                boolean interrupted=false;
                while(reader.isAlive()){
                    try{reader.join();}catch(InterruptedException ex){interrupted=true;}
                }
                if(interrupted)Thread.currentThread().interrupt();
            }
            queue.clear();Arrays.fill(batch,(short)0);
            String diag=String.format(Locale.ROOT,"%s • %s • %d Hz • %.1fs • RMS %.0f dBFS • peak %d • %d updates%s",
                language,sourceId==MediaRecorder.AudioSource.VOICE_RECOGNITION?"speech input":"mic",captureRate,
                deliveredSamples/16000.0,meter.averageDb(),meter.peak,revisions,silenced?" • Android muted":recoveryGain>0?" • quiet retry ×"+recoveryGain:"");
            if(!state.idle() && error==null && finalText.isEmpty() && deliveredSamples==0)error="No audio yet. Wait for the microphone to open, then speak.";
            listener.done(finalText,error,diag);
        }
    }
}
