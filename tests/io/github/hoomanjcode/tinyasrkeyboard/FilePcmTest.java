package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.*;
import java.nio.file.*;
import java.nio.channels.*;
import java.io.*;
import java.util.*;

public final class FilePcmTest {
    static int count;
    static void check(boolean v){if(!v)throw new AssertionError(count);count++;}
    interface Attempt{void run()throws Exception;}
    static void fail(Attempt a)throws Exception{
        try{a.run();throw new AssertionError("accepted invalid audio");}catch(IOException ok){count++;}
    }
    static ByteBuffer header(int hz,int ch,int frames){
        int bytes=frames*ch*2;
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).putInt(0x46464952).putInt(bytes+36)
                .putInt(0x45564157).putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)ch)
                .putInt(hz).putInt(hz*ch*2).putShort((short)(2*ch)).putShort((short)16)
                .putInt(0x61746164).putInt(bytes).flip();
    }
    public static void main(String[] args)throws Exception{
        Path path=Files.createTempFile("synthetic",".wav");
        try(FileChannel f=FileChannel.open(path,StandardOpenOption.READ,StandardOpenOption.WRITE)){
            for(int rate:new int[]{8000,16000,44100,48000,96000}){
                int frames=rate*3+1;
                f.truncate(0);f.write(header(rate,2,frames));
                ByteBuffer d=ByteBuffer.allocate(frames*4).order(ByteOrder.LITTLE_ENDIAN);
                for(int i=0;i<frames;i++)d.putShort((short)1000).putShort((short)-200);
                f.write(d.flip());
                long[] delivered={0},last={-1};
                var p=new FilePcm((a,n)->{
                    if(n>8192)throw new AssertionError();
                    for(int j=0;j<n;j++)if(a[j]!=400)throw new AssertionError();
                    delivered[0]+=n;
                },()->false,(n,total)->{if(n<last[0])throw new AssertionError();last[0]=n;},false);
                check(p.wav(f,0,f.size()));check(p.finish()==frames*16000L/rate);
                check(delivered[0]==last[0]&&delivered[0]==frames*16000L/rate);
            }
            boolean[] stop={false};
            var cancel=new FilePcm((a,n)->stop[0]=true,()->stop[0],(s,t)->{},false);
            fail(()->cancel.wav(f,0,f.size()));check(stop[0]);
            var test=new FilePcm((a,n)->{},()->false,(s,t)->{},false);
            fail(()->test.wav(f,0,f.size()-1));
            fail(()->test.duration(7200000001L));
            fail(()->FilePcm.size(FilePcm.MAX_BYTES+1));
            fail(()->test.format(44100,3,2));
            test.format(16000,1,4);
            fail(()->test.feed(ByteBuffer.allocate(4).putFloat(Float.NaN).flip()));
            fail(()->test.feed(ByteBuffer.allocate(3)));
            fail(()->test.format(44100,1,4));
            var text=new FilePcm.Transcript();
            long[] total={0},end={0};
            var fake=new LanguageRouter(Collections.singletonList("fa"),null,new LanguageRouter.Sink(){
                public void begin(String l){}
                public void discard(){}
                public void end(){}
                public void audio(short[] x,int n){total[0]+=n;}
                public void endAt(long through)throws Exception{
                    if(through<=end[0]||through-end[0]>LanguageRouter.MAX_ROLL)throw new AssertionError();
                    text.add(end[0]==0?"آغاز؟":"UI.",through);end[0]=through;
                }
            },true);
            var stream=new FilePcm(fake::push,()->false,(s,t)->{},false);
            stream.format(16000,1,2);
            ByteBuffer block=ByteBuffer.allocate(3200);
            for(int i=0;i<1600;i++)block.putShort((short)(i%2==0?500:-500));
            for(int i=0;i<12001;i++)stream.feed(block.rewind());
            fake.finish();
            check(stream.finish()==12001L*1600&&total[0]==end[0]&&end[0]==stream.finish());
            check(text.result().equals("آغاز؟"+" UI.".repeat(60)));
            fail(()->text.add("late",end[0]));
            fail(()->text.add("x".repeat(96001),end[0]+1));
        }finally{Files.deleteIfExists(path);}
        System.out.println(count+" file PCM and routing checks passed");
    }
}
