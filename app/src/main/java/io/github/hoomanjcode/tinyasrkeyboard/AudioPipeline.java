package io.github.hoomanjcode.tinyasrkeyboard;

/** Continuous area resampler for mono PCM. Keeps fractional phase and signal across AudioRecord reads. */
final class AudioPipeline {
    static final int OUT = 16000;
    static final String PREPROCESS="speech.preprocess";
    // One pole at ~25 Hz for the shared 16 kHz stream. Unity gain at Nyquist.
    private static final double POLE=0.99023;
    private final boolean filter;
    private int prior;
    private double state;
    private final int inputRate;
    private int filled;
    private long area;
    AudioPipeline(int inputRate) {this(inputRate,false);}
    AudioPipeline(int inputRate,boolean filter) {this(inputRate,filter,OUT);}
    static AudioPipeline forFile(int inputRate,boolean filter){
        return new AudioPipeline(inputRate,filter,8000);
    }
    private AudioPipeline(int inputRate,boolean filter,int minimum) {
        this.filter=filter;
        if (inputRate<minimum || inputRate>192000) throw new IllegalArgumentException("Invalid capture rate");
        this.inputRate=inputRate;
    }
    short[] convert(short[] input, int count) {
        if(count<0||count>input.length)throw new IllegalArgumentException("Invalid sample count");
        short[] output = new short[(int)(((long)count*OUT+filled)/inputRate)];
        int index=0;
        for(int i=0;i<count;i++){
            int left=OUT;
            while(left>0){
                int take=Math.min(left,inputRate-filled);
                area+=(long)input[i]*take;filled+=take;left-=take;
                if(filled==inputRate){output[index++]=(short)(area/inputRate);filled=0;area=0;}
            }
        }
        if(filter)for(int i=0;i<output.length;i++){
            int sample=output[i];
            state=POLE*state+((1.0+POLE)*0.5)*(sample-prior);
            prior=sample;
            output[i]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,Math.round(state)));
        }
        return output;
    }
    static final class Meter {
        long count; double energy; int peak; double recentDb=-100;
        void add(short[] s,int n){
            if(n<=0)return; double sum=0;
            for(int i=0;i<n;i++){int x=s[i];peak=Math.max(peak,Math.abs(x));sum+=(double)x*x;}
            energy+=sum;count+=n;recentDb=db(sum/n);
        }
        static double db(double meanSquare){return meanSquare<=0?-100:Math.max(-100,10*Math.log10(meanSquare/(32768.0*32768.0)));}
        double averageDb(){return db(count==0?0:energy/count);}
        String emptyMessage(String code, boolean silenced, int rate){
            if(silenced)return "Android muted the microphone. Check mic privacy and other recording apps.";
            if(count==0||peak<=4)return "No microphone signal. Check mic access or switch input source in Settings.";
            if(averageDb() < -55)return "Input is very quiet. Move closer or change microphone source in Settings.";
            return "Audio received, but no words in "+code+". Check the voice language and try a longer phrase.";
        }
    }
}
