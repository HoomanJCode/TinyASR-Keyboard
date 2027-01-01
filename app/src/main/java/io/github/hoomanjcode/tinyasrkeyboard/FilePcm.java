package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Bounded conversion and one continuous sample clock across decoder buffers. */
final class FilePcm {
    static final long MAX_BYTES=512L*1024*1024, MAX_SECONDS=7200;
    static final int MAX_TEXT=96000;
    static final class Limit extends IOException {}
    interface Sink {void push(short[] mono,int count)throws Exception;}
    interface Progress {void update(long samples,long total);}
    private final Sink sink;
    private final BooleanSupplier cancelled;
    private final Progress progress;
    private AudioPipeline converter;
    private int rate,channels,width;
    private final boolean filter;
    private long sent,expected;
    private int last=-1;

    FilePcm(Sink sink,BooleanSupplier cancelled,Progress progress,boolean filter){
        this.sink=sink;this.cancelled=cancelled;this.progress=progress;this.filter=filter;
    }
    void check()throws InterruptedIOException{
        if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    static void size(long length)throws IOException{
        if(length>MAX_BYTES)throw new Limit();
        if(length<12)throw new IOException();
    }
    void duration(long us)throws IOException{
        if(us>MAX_SECONDS*1000000L)throw new Limit();
        expected=us>0?us*AudioPipeline.OUT/1000000L:0;
    }
    void format(int hz,int ch,int bytes)throws IOException{
        if(hz<8000||hz>192000||ch<1||ch>2||(bytes!=2&&bytes!=4))throw new IOException();
        if(converter!=null){
            if(rate!=hz||channels!=ch||width!=bytes)throw new IOException();
            return;
        }
        rate=hz;channels=ch;width=bytes;
        converter=AudioPipeline.forFile(hz,filter);
    }
    void feed(ByteBuffer b)throws Exception{
        if(converter==null||b.remaining()%(channels*width)!=0)throw new IOException();
        short[] mono=new short[4096];
        try{
            while(b.hasRemaining()){
                check();
                int frames=Math.min(mono.length,b.remaining()/(channels*width));
                for(int i=0;i<frames;i++){
                    int sum=0;
                    for(int j=0;j<channels;j++){
                        if(width==2)sum+=b.getShort();
                        else{
                            float v=b.getFloat();
                            if(!Float.isFinite(v))throw new IOException();
                            sum+=Math.max(-32768,Math.min(32767,Math.round(32768f*v)));
                        }
                    }
                    mono[i]=(short)(sum/channels);
                }
                short[] out=converter.convert(mono,frames);
                try{
                    if(sent+out.length>MAX_SECONDS*AudioPipeline.OUT)throw new Limit();
                    if(out.length>0)sink.push(out,out.length);
                    sent+=out.length;
                    int tick=(int)(sent/AudioPipeline.OUT);
                    if(tick!=last){last=tick;progress.update(sent,expected);}
                }finally{Arrays.fill(out,(short)0);}
            }
        }finally{Arrays.fill(mono,(short)0);}
    }
    long finish()throws IOException{
        check();
        if(sent==0||expected>0&&sent+AudioPipeline.OUT<expected)throw new IOException();
        progress.update(sent,expected);return sent;
    }
    private static ByteBuffer read(FileChannel file,ByteBuffer b,int n)throws IOException{
        b.clear();b.limit(n);
        while(b.hasRemaining())if(file.read(b)<=0)throw new EOFException();
        return b.flip();
    }
    // Recognize RIFF by signature, never by extension or the provider's MIME claim.
    boolean wav(FileChannel file,long offset,long bytes)throws Exception{
        check();size(bytes);
        file.position(offset);
        ByteBuffer b=ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN);
        try{
            if(read(file,b,12).getInt()!=0x46464952)return false;
            long end=8+Integer.toUnsignedLong(b.getInt());
            if(b.getInt()!=0x45564157||end>bytes||end<36)throw new IOException();
            long pos=12,data=-1,length=0;
            int chunks=0;
            while(pos+8<=end){
                check();
                if(++chunks>4096)throw new IOException();
                file.position(offset+pos);
                int id=read(file,b,8).getInt();
                long n=Integer.toUnsignedLong(b.getInt());pos+=8;
                if(n>end-pos)throw new EOFException();
                if(id==0x20746d66){
                    if(n<16||converter!=null)throw new IOException();
                    read(file,b,16);
                    int tag=b.getShort(),ch=b.getShort(),hz=b.getInt(),speed=b.getInt();
                    int stride=b.getShort(),bits=b.getShort();
                    if(tag!=1||bits!=16||stride!=ch*2||speed!=hz*stride)throw new IOException();
                    format(hz,ch,2);
                }else if(id==0x61746164){
                    if(data>=0)throw new IOException();
                    data=offset+pos;length=n;
                }
                pos+=n+(n&1);
            }
            if(data<0||converter==null||length==0||length%(channels*2)!=0)throw new IOException();
            duration(length/(channels*2)*1000000L/rate);
            file.position(data);
            for(long left=length;left>0;){
                check();
                int n=(int)Math.min(left,b.capacity());
                feed(read(file,b,n));left-=n;
            }
            return true;
        }finally{Arrays.fill(b.array(),(byte)0);}
    }
    static final class Transcript {
        private final StringBuilder words=new StringBuilder();
        private long through=-1;
        void add(String value,long end)throws IOException{
            if(end<=through)throw new IOException();
            through=end;
            if(value==null||value.trim().isEmpty())return;
            if(value.length()>MAX_TEXT-words.length()-(words.length()>0?1:0))throw new Limit();
            if(words.length()>0)words.append(' ');
            words.append(value.trim());
        }
        String result(){return words.toString();}
    }
}
