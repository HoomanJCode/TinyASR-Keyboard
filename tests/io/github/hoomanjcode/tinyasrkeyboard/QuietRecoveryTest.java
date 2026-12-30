package io.github.hoomanjcode.tinyasrkeyboard;
import java.nio.*;import java.nio.file.*;import java.util.Arrays;
public final class QuietRecoveryTest {
 public static void main(String[] args)throws Exception{
    byte[] b=Files.readAllBytes(Path.of(args[2]));short[] orig=new short[b.length/2];ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(orig);
    StreamingText parser=new StreamingText(args[3]);boolean witnessed=false;
    for(int div:new int[]{50,150,300,600,1000}){
       short[] low=new short[orig.length];for(int i=0;i<low.length;i++)low[i]=(short)(orig[i]/div);
       QuietRetry q=new QuietRetry();q.add(low,low.length);int g=q.gain();if(g==0)continue;
       String old=parser.fileText(NativeSpeech.decode(args[0],args[1],args[3],low));
       String live;
       try(NativeSpeech session=new NativeSpeech(args[0],args[1],args[3])){
         StreamingText t=new StreamingText(args[3]);for(int i=0;i<low.length;i+=1600){int n=Math.min(1600,low.length-i);t.apply(session.push(Arrays.copyOfRange(low,i,i+n),n));}t.apply(session.finish());live=t.finalText();
       }
       String recovered=live.isEmpty()?parser.fileText(NativeSpeech.decode(args[0],args[1],args[3],q.amplified(g))):live;
       System.out.printf("divisor=%d gain=%d oldLength=%d liveLength=%d recoveredLength=%d expectedWord=%s%n",div,g,old.length(),live.length(),recovered.length(),recovered.contains(args[4]));
       q.close();
       if(old.isEmpty()&&!recovered.isEmpty()&&recovered.contains(args[4])){witnessed=true;break;}
    }
    QuietRetry silence=new QuietRetry();silence.add(new short[16000],16000);if(silence.gain()!=0)throw new AssertionError("Boosting silence");
    QuietRetry longOne=new QuietRetry();short[] quiet=new short[1600];Arrays.fill(quiet,(short)20);for(int i=0;i<201;i++)longOne.add(quiet,quiet.length);if(longOne.gain()!=0)throw new AssertionError("Truncated long capture");longOne.close();
    System.out.println("Baseline-empty / meaningful-output condition reproduced: "+witnessed);
 }
}
