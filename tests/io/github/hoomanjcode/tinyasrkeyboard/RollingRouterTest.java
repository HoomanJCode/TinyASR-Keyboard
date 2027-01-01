package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.Collections;

/** Exercise sample accounting through quiet and forced rollovers without JNI. */
public final class RollingRouterTest {
    private static void ringRetainsUncommittedAudio()throws Exception{
        RollingPcm ring=new RollingPcm(32,8);
        short[] input=new short[16];
        for(int i=0;i<16;i++)input[i]=(short)i;
        ring.append(input,16,0);
        if(!java.util.Arrays.equals(input,ring.poll(0)))throw new AssertionError("initial read");
        ring.append(input,16,0);
        try{
            ring.append(input,16,0);
            throw new AssertionError("appending should require acknowledged text");
        }catch(java.io.IOException expected){}
        if(!java.util.Arrays.equals(input,ring.poll(0)))throw new AssertionError("unread block was overwritten");
        ring.settle(32);
        for(int chunk=0;chunk<100;chunk++){
            for(int i=0;i<16;i++)input[i]=(short)(i+16*chunk);
            ring.append(input,16,0);
            if(!java.util.Arrays.equals(input,ring.poll(0)))throw new AssertionError("FIFO changed across wrap");
            ring.settle(32L+16L*(chunk+1));
        }
        if(ring.wraps()<50||ring.highWater()!=32)throw new AssertionError("ring bounds");
    }

    private static void weakUndetectedSpeechIsRetained()throws Exception{
        short[] frame=new short[1600];
        java.util.Arrays.fill(frame,(short)7);
        int[] retained={0};
        LanguageRouter.Sink sink=new LanguageRouter.Sink(){
            public void begin(String language){
                if(!"fa".equals(language))throw new AssertionError("expected primary language fallback");
            }
            public void audio(short[] pcm,int n){
                for(int i=0;i<n;i++)if(pcm[i]!=7)throw new AssertionError("weak sample changed");
                retained[0]+=n;
            }
            public void end(){}
            public void discard(){}
        };
        try(LanguageRouter router=new LanguageRouter(java.util.Arrays.asList("fa","en"),(pcm,n)->"",sink,true)){
            for(int i=0;i<125;i++)router.push(frame,frame.length);
            router.finish();
        }
        if(retained[0]!=125*frame.length)throw new AssertionError("weak unresolved speech was dropped");
    }

    public static void main(String[] args)throws Exception{
        ringRetainsUncommittedAudio();
        weakUndetectedSpeechIsRetained();
        int frames=360*16000;
        short[] block=new short[1600];
        int[] delivered={0}, start={0}, ended={0}, maximum={0};
        int[] expected={0};
        LanguageRouter.Sink sink=new LanguageRouter.Sink(){
            public void begin(String language){start[0]=delivered[0];}
            public void audio(short[] pcm,int n){
                for(int i=0;i<n;i++){
                    int sample=expected[0]++;
                    short value=(short)(sample<230*16000?(1000+sample%29999):0);
                    if(pcm[i]!=value)throw new AssertionError("sample order changed");
                }
                delivered[0]+=n;
            }
            public void end(){
                int size=delivered[0]-start[0];
                if(size<=0||size>LanguageRouter.MAX_ROLL)throw new AssertionError("segment bound");
                maximum[0]=Math.max(maximum[0],size);
                ended[0]++;
            }
            public void discard(){}
        };
        try(LanguageRouter router=new LanguageRouter(Collections.singletonList("en"),null,sink,true)){
            for(int i=0;i<frames;i+=block.length){
                for(int j=0;j<block.length;j++){
                    int sample=i+j;
                    block[j]=(short)(sample<230*16000?(1000+sample%29999):0);
                }
                router.push(block,block.length);
            }
            router.finish();
        }
        if(delivered[0]!=frames||ended[0]<25||maximum[0]!=LanguageRouter.MAX_ROLL)
            throw new AssertionError("six-minute sample accounting");
        System.out.println("Rolling dictation preserved a six-minute sample timeline across forced and quiet cuts");
    }
}
