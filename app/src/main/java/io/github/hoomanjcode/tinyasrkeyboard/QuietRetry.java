package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.Arrays;

/**
 * Bounded, in-memory recovery for audible but under-driven mobile mics. Never retry
 * silence, never invent a partial, never retry only a truncated part of a long utterance.
 */
final class QuietRetry implements AutoCloseable {
    private static final int LIMIT=20*16000;
    private short[] samples=new short[16000];
    private int used;private boolean over;
    private final AudioPipeline.Meter meter=new AudioPipeline.Meter();
    void add(short[] buf,int count){
        if(over)return;
        if(used+count>LIMIT){close();over=true;return;}
        if(used+count>samples.length)samples=Arrays.copyOf(samples,Math.min(LIMIT,Math.max(used+count,samples.length*2)));
        System.arraycopy(buf,0,samples,used,count);used+=count;meter.add(buf,count);
    }
    int gain(){
        if(over||used<4800||meter.peak<8||meter.averageDb()>-38)return 0;
        int factor=Math.min(24,(int)(18000.0/meter.peak));
        return factor>=2?factor:0;
    }
    short[] amplified(int gain){
        if(gain<2||gain!=gain())throw new IllegalArgumentException("Unqualified quiet capture");
        short[] result=new short[used];for(int i=0;i<used;i++)result[i]=(short)Math.max(-32768,Math.min(32767,(int)samples[i]*gain));return result;
    }
    @Override public void close(){Arrays.fill(samples,(short)0);used=0;}
}
