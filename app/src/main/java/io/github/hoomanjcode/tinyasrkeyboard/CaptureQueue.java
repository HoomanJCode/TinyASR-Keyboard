package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Ownership of accepted buffers transfers to the consumer. Rejected and abandoned audio is cleared. */
final class CaptureQueue {
    private final ArrayBlockingQueue<short[]> chunks;
    CaptureQueue(int capacity){chunks=new ArrayBlockingQueue<>(capacity);}
    void offer(short[] samples,int timeoutMs)throws IOException,InterruptedException{
        if(samples.length==0||samples.length>1600)throw new IllegalArgumentException("Invalid capture frame");
        try{if(chunks.offer(samples,timeoutMs,TimeUnit.MILLISECONDS))return;}
        catch(InterruptedException e){Arrays.fill(samples,(short)0);throw e;}
        Arrays.fill(samples,(short)0);
        throw new IOException("Recognition could not keep up. Try a shorter phrase.");
    }
    short[] poll(int timeoutMs)throws InterruptedException{return chunks.poll(timeoutMs,TimeUnit.MILLISECONDS);}
    boolean isEmpty(){return chunks.isEmpty();}
    void clear(){short[] b;while((b=chunks.poll())!=null)Arrays.fill(b,(short)0);}
}
