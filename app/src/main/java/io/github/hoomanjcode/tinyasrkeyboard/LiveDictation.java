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
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Single-use recording. Capture never waits for native inference; queue exhaustion is explicit. */
final class LiveDictation {
    interface Listener {
        void level(int rate, double db);
        void partial(String text);
        void done(String text, String error, String diagnostics);
    }
    private final ModelStore models;
    private final String language;
    private final ModelStore.Pack selected;
    private final Listener listener;
    private final ArrayBlockingQueue<short[]> queue = new ArrayBlockingQueue<>(60); // up to ~6s at 100ms/block
    private final AudioPipeline.Meter meter = new AudioPipeline.Meter();
    private volatile boolean stopped, cancelled, captureEnded, silenced;
    private volatile String captureError;
    private volatile int captureRate, sourceId;
    private long deliveredSamples;
    LiveDictation(ModelStore store,String language,ModelStore.Pack pack,Listener listener) {
        this.models=store;this.language=language;this.selected=pack;this.listener=listener;
    }
    void stop(){stopped=true;}
    void cancel(){cancelled=true;stopped=true;}
    boolean stopping(){return stopped;}
    private AudioRecord open() throws IOException {
        boolean alternate=models.prefs.getBoolean("recognitionMic",false);
        int[] sources=alternate?new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION,MediaRecorder.AudioSource.MIC}:new int[]{MediaRecorder.AudioSource.MIC,MediaRecorder.AudioSource.VOICE_RECOGNITION};
        for(int source:sources)for(int rate:new int[]{16000,48000,44100}){
            int min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)continue;
            AudioRecord rec=null;
            try{
                rec=new AudioRecord(source,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,rate*2/4));
                if(rec.getState()==AudioRecord.STATE_INITIALIZED && !cancelled && !stopped){
                    rec.startRecording();
                    if(rec.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING){
                        captureRate=rec.getSampleRate();sourceId=source;return rec;
                    }
                }
            }catch(SecurityException ex){if(rec!=null)rec.release();throw ex;}
             catch(IllegalArgumentException|IllegalStateException ex){/* fallback to next input configuration */}
            if(rec!=null)rec.release();
            if(cancelled||stopped)break;
        }
        throw new IOException("Cannot open microphone. Check mic access and whether another app is recording.");
    }
    private void capture(){
        AudioRecord audio=null;short[] raw=null;short[] acc=new short[1600];int used=0;
        try{
            try{Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);}catch(SecurityException ignored){}
            if(stopped||cancelled)return;
            audio=open();AudioPipeline converter=new AudioPipeline(captureRate);raw=new short[Math.max(1600,captureRate/10)];
            long lastData=SystemClock.elapsedRealtime(),lastMeter=0;
            while(!stopped&&!cancelled&&meter.count<120L*captureRate){
                int n=audio.read(raw,0,raw.length,AudioRecord.READ_NON_BLOCKING);
                if(n<0)throw new IOException("Microphone read failed ("+n+"). Try the other mic source.");
                long now=SystemClock.elapsedRealtime();
                if(n==0){if(now-lastData>3000)throw new IOException("Microphone opened but delivered no samples.");SystemClock.sleep(10);continue;}
                lastData=now;meter.add(raw,n);
                if(now-lastMeter>=250){
                    try{AudioRecordingConfiguration config=audio.getActiveRecordingConfiguration();if(config!=null&&config.isClientSilenced())silenced=true;}catch(RuntimeException ignored){/* optional diagnostics */}
                    listener.level(captureRate,meter.recentDb);lastMeter=now;
                }
                short[] mono=converter.convert(raw,n);
                try {
                    for(int i=0;i<mono.length;){
                        int take=Math.min(1600-used,mono.length-i);
                        System.arraycopy(mono,i,acc,used,take);i+=take;used+=take;
                        if(used==1600){
                            if(!queue.offer(acc,350,TimeUnit.MILLISECONDS))throw new IOException("Recognition could not keep up. Try a shorter phrase.");
                            acc=new short[1600];used=0;
                        }
                    }
                }finally{Arrays.fill(mono,(short)0);}
            }
            if(used>0&&!cancelled&&!queue.offer(Arrays.copyOf(acc,used),350,TimeUnit.MILLISECONDS))throw new IOException("Recognition queue is full.");
        }catch(Exception e){if(!cancelled)captureError=message(e);}
        finally{
            if(audio!=null){try{audio.stop();}catch(RuntimeException ignored){}audio.release();}
            if(raw!=null)Arrays.fill(raw,(short)0);Arrays.fill(acc,(short)0);
            captureEnded=true;
        }
    }
    static String message(Throwable t){String s=t.getMessage();return s==null?t.getClass().getSimpleName():s;}
    void run(){
        StreamingText transcript=new StreamingText(language);
        QuietRetry recovery=new QuietRetry();int recoveryGain=0;
        String error=null,finalText="";short[] batch=new short[1600];int fill=0;Thread reader=null;
        try{
            if(cancelled)return;
            // Prepare before starting capture. UI shows "Preparing" until real mic samples arrive.
            NativeSpeech engine;
            synchronized(ModelStore.LOCK){
                models.verify(selected);models.verify(models.vad);
                if(cancelled||stopped)return;
                engine=new NativeSpeech(models.path(selected).getAbsolutePath(),models.path(models.vad).getAbsolutePath(),language);
            }
            try(NativeSpeech owned=engine){
                if(cancelled||stopped)return;
                reader=new Thread(this::capture,"TinyASR-microphone");reader.start();
                while(!cancelled){
                    short[] block=queue.poll(45,TimeUnit.MILLISECONDS);
                    if(block==null){if(captureEnded&&queue.isEmpty())break;continue;}
                    try{
                        recovery.add(block,block.length);
                        for(int i=0;i<block.length;){
                            int n=Math.min(batch.length-fill,block.length-i);
                            System.arraycopy(block,i,batch,fill,n);fill+=n;i+=n;
                            if(fill==batch.length){apply(transcript,owned.push(batch,fill));deliveredSamples+=fill;fill=0;}
                        }
                    }finally{Arrays.fill(block,(short)0);}
                }
                if(cancelled)return;
                if(captureError!=null)throw new IOException(captureError);
                if(fill>0){apply(transcript,owned.push(batch,fill));deliveredSamples+=fill;}
                apply(transcript,owned.finish());finalText=transcript.finalText();
                if(finalText.isEmpty()&&!silenced&&!cancelled&&(recoveryGain=recovery.gain())>0){
                    owned.close(); // keep at most one loaded model; the fallback is local and rare
                    short[] retry=recovery.amplified(recoveryGain);
                    try{synchronized(ModelStore.LOCK){
                        if(!cancelled)finalText=transcript.fileText(NativeSpeech.decode(models.path(selected).toString(),models.path(models.vad).toString(),language,retry));
                    }}finally{Arrays.fill(retry,(short)0);}
                }
                if(finalText.isEmpty())error=meter.emptyMessage(language,silenced,captureRate);
            }
        }catch(Exception|LinkageError ex){error=message(ex);}
        finally{
            stopped=true;recovery.close();
            if(reader!=null){try{reader.join(1000);}catch(InterruptedException ex){Thread.currentThread().interrupt();}}
            short[] block;while((block=queue.poll())!=null)Arrays.fill(block,(short)0);Arrays.fill(batch,(short)0);
            String diag=String.format(Locale.ROOT,"%s • %s • %d Hz • %.1fs • RMS %.0f dBFS • peak %d • %d updates%s",
                language,sourceId==MediaRecorder.AudioSource.VOICE_RECOGNITION?"speech input":"mic",captureRate,
                deliveredSamples/16000.0,meter.averageDb(),meter.peak,transcript.revision(),silenced?" • Android muted":recoveryGain>0?" • quiet retry ×"+recoveryGain:"");
            if(!cancelled && error==null && finalText.isEmpty() && deliveredSamples==0)error="Stopped before the microphone was ready. Wait for Listening, then speak.";
            listener.done(finalText,error,diag);
        }
    }
    private void apply(StreamingText text,byte[] events)throws Exception{
        int rev=text.revision();text.apply(events);
        if(!cancelled&&text.revision()!=rev)listener.partial(text.preview());
    }
}
