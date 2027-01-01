package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.IOException;
import java.util.Arrays;

/**
 * In-memory PCM FIFO. Appending advances the tail, decoding advances the read position,
 * and accepted editor commits advance the reclaimable position. No unread block is overwritten.
 */
final class RollingPcm {
    private final short[] samples;
    private final int overlap;
    private long head,read,tail,settled;
    private int highWater;

    RollingPcm(int capacity,int overlap){
        if(capacity<=overlap||overlap<0)throw new IllegalArgumentException("Invalid PCM history size");
        samples=new short[capacity];
        this.overlap=overlap;
    }

    synchronized void append(short[] value,int count,int waitMs)throws IOException,InterruptedException{
        if(count<=0||count>value.length||count>samples.length)throw new IllegalArgumentException("Invalid PCM block");
        long deadline=System.nanoTime()+waitMs*1000000L;
        while(tail-head+count>samples.length){
            long remaining=deadline-System.nanoTime();
            if(remaining<=0)throw new IOException("Recognition or the editor could not keep up. Dictation stopped.");
            wait(Math.max(1,remaining/1000000L));
        }
        int at=(int)(tail%samples.length);
        int first=Math.min(count,samples.length-at);
        System.arraycopy(value,0,samples,at,first);
        System.arraycopy(value,first,samples,0,count-first);
        tail+=count;
        highWater=Math.max(highWater,(int)(tail-head));
        notifyAll();
    }

    synchronized short[] poll(int waitMs)throws InterruptedException{
        if(tail==read&&waitMs>0)wait(waitMs);
        if(tail==read)return null;
        int count=(int)Math.min(1600,tail-read);
        short[] value=new short[count];
        int at=(int)(read%samples.length);
        int first=Math.min(count,samples.length-at);
        System.arraycopy(samples,at,value,0,first);
        System.arraycopy(samples,0,value,first,count-first);
        read+=count;
        reclaim();
        return value;
    }

    synchronized void settle(long through){
        if(through<settled||through>read)throw new IllegalArgumentException("Invalid PCM commit position");
        settled=through;
        reclaim();
    }

    private void reclaim(){
        long until=Math.min(settled,read-overlap);
        if(until<=head)return;
        int count=(int)(until-head);
        int at=(int)(head%samples.length);
        int first=Math.min(count,samples.length-at);
        Arrays.fill(samples,at,at+first,(short)0);
        Arrays.fill(samples,0,count-first,(short)0);
        head=until;
        notifyAll();
    }

    synchronized boolean isEmpty(){return read==tail;}
    synchronized int highWater(){return highWater;}
    synchronized long wraps(){return tail/samples.length;}
    synchronized void clear(){
        Arrays.fill(samples,(short)0);
        head=read=settled=tail;
        notifyAll();
    }
}
