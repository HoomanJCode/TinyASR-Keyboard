package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Read-only SAF input. Never give a content URI, URL or filesystem path to a network-capable source. */
final class AudioDocument {
    static final class Missing extends IOException {}
    static final class Busy extends IOException {}
    static final class NoSpeech extends IOException {}
    private static final int MAX_PACKET=1024*1024;
    private static final Set<String> TYPES=new HashSet<>(Arrays.asList(
        MediaFormat.MIMETYPE_AUDIO_MPEG,MediaFormat.MIMETYPE_AUDIO_AAC,
        MediaFormat.MIMETYPE_AUDIO_VORBIS,MediaFormat.MIMETYPE_AUDIO_OPUS,MediaFormat.MIMETYPE_AUDIO_FLAC));

    static String transcribe(Context app,Uri uri,CancellationSignal cancel,FilePcm.Progress progress)throws Exception{
        if(!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())||uri.getAuthority()==null)throw new IOException();
        cancel.throwIfCanceled();
        ModelStore models=new ModelStore(app);
        SpeechMode mode=models.speechMode();
        ModelStore.Plan plan=models.plan(mode.routes());
        if(plan.routes.isEmpty()||!models.ready(plan))throw new Missing();
        if(!CaptureOwner.shared.claim(cancel))throw new Busy();
        try(AssetFileDescriptor asset=app.getContentResolver().openAssetFileDescriptor(uri,"r",cancel)){
            if(asset==null)throw new IOException();
            long size=asset.getParcelFileDescriptor().getStatSize(),offset=asset.getStartOffset(),length=asset.getLength();
            FilePcm.size(length);
            if(offset<0||size<0||offset>size-length)throw new IOException();
            FilePcm.Transcript text=new FilePcm.Transcript();
            try(NativeSpeech.Model cache=new NativeSpeech.Model()){
                SpeechRoute route;
                synchronized(ModelStore.LOCK){
                    for(ModelStore.Pack pack:plan.files){
                        cancel.throwIfCanceled();
                        try{models.verify(pack);}catch(IOException damaged){throw new Missing();}
                    }
                    Map<String,String> paths=new LinkedHashMap<>();
                    for(String code:plan.routes.keySet())paths.put(code,models.path(plan.routes.get(code)).toString());
                    LanguageSettings language=new LanguageSettings(app,models.prefs);
                    ParallelPolicy policy=mode.automatic()&&ParallelSpeech.supported(mode.routes())
                            &&ParallelPolicy.enabled(models)?new ParallelPolicy(app,language,paths.size()):null;
                    try{
                        route=new SpeechRoute(paths,models.path(models.vad).toString(),models.path(models.lid).toString(),
                                ignored->{},cache,new SpeechRoute.Segments(){
                            public void preview(int id,String lang,String partial){}
                            public void silenceThrough(long end){}
                            public void commit(int id,String lang,String value,long through)throws IOException{
                                cancel.throwIfCanceled();text.add(value,through);
                            }
                        },policy,cancel::isCanceled);
                    }catch(Exception|LinkageError e){if(policy!=null)policy.close();throw e;}
                }
                try(SpeechRoute owned=route){
                    FilePcm pcm=new FilePcm((a,n)->{
                        for(int i=0;i<n;i+=1600){
                            cancel.throwIfCanceled();
                            int end=Math.min(i+1600,n);
                            short[] block=Arrays.copyOfRange(a,i,end);
                            try{owned.push(block,block.length);owned.tick();}
                            finally{Arrays.fill(block,(short)0);}
                        }
                    },cancel::isCanceled,progress,models.prefs.getBoolean(AudioPipeline.PREPROCESS,false));
                    decode(asset,offset,length,pcm);
                    pcm.finish();cancel.throwIfCanceled();owned.finish();cancel.throwIfCanceled();
                }
            }
            String result=text.result();
            if(result.isEmpty())throw new NoSpeech();
            return result;
        }finally{CaptureOwner.shared.release(cancel);}
    }
    static void decode(AssetFileDescriptor asset,long offset,long length,FilePcm pcm)throws Exception{
        try(FileInputStream input=new ParcelFileDescriptor.AutoCloseInputStream(
                ParcelFileDescriptor.dup(asset.getFileDescriptor()))){
            if(pcm.wav(input.getChannel(),offset,length))return;
        }
        pcm.check();
        MediaExtractor source=new MediaExtractor();
        try{
            source.setDataSource(asset.getFileDescriptor(),offset,length);
            if(source.getTrackCount()!=1||source.getDrmInitData()!=null)throw new IOException();
            MediaFormat f=source.getTrackFormat(0);
            String mime=f.getString(MediaFormat.KEY_MIME);
            if(!TYPES.contains(mime)||f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE,0)>MAX_PACKET)throw new IOException();
            int rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE),channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            if(rate<8000||rate>192000||channels<1||channels>2)throw new IOException();
            pcm.duration(f.getLong(MediaFormat.KEY_DURATION,0));
            source.selectTrack(0);
            MediaCodec codec=MediaCodec.createDecoderByType(mime);
            try{
                codec.configure(f,null,null,0);codec.start();
                pump(source,codec,pcm);
            }finally{codec.release();}
        }finally{source.release();}
    }
    private static void pump(MediaExtractor src,MediaCodec codec,FilePcm pcm)throws Exception{
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        boolean eof=false;
        long last=SystemClock.elapsedRealtime(),previous=Long.MIN_VALUE,consumed=0;
        for(;;){
            pcm.check();
            if(SystemClock.elapsedRealtime()-last>15000)throw new IOException();
            int in=eof?-1:codec.dequeueInputBuffer(5000);
            if(in>=0){
                long n=src.getSampleSize();
                if(n<0){
                    eof=true;
                    codec.queueInputBuffer(in,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                }else{
                    ByteBuffer buf=codec.getInputBuffer(in);
                    long pts=src.getSampleTime();
                    if(buf==null||n==0||n>MAX_PACKET||n>buf.capacity()||pts<previous
                            ||(src.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)throw new IOException();
                    if((consumed+=n)>FilePcm.MAX_BYTES)throw new FilePcm.Limit();
                    if(src.readSampleData(buf,0)!=n)throw new EOFException();
                    codec.queueInputBuffer(in,0,(int)n,pts,0);
                    previous=pts;src.advance();
                }
                last=SystemClock.elapsedRealtime();
            }
            int out=codec.dequeueOutputBuffer(info,5000);
            if(out<0)continue;
            try{
                if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                    MediaFormat decoded=codec.getOutputFormat(out);
                    int encoding=decoded.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT);
                    pcm.format(decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE),decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                            encoding==AudioFormat.ENCODING_PCM_FLOAT?4:encoding==AudioFormat.ENCODING_PCM_16BIT?2:0);
                    ByteBuffer b=codec.getOutputBuffer(out);
                    if(b==null||info.offset<0||info.size>MAX_PACKET||info.offset>b.capacity()-info.size)throw new IOException();
                    b.limit(info.offset+info.size);b.position(info.offset);
                    pcm.feed(b.order(ByteOrder.nativeOrder()));
                    last=SystemClock.elapsedRealtime();
                }
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0){
                    if(!eof)throw new IOException();
                    return;
                }
            }finally{codec.releaseOutputBuffer(out,false);}
        }
    }
}
