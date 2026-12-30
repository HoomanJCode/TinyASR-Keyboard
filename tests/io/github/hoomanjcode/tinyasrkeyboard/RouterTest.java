package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;import java.nio.*;import java.nio.file.*;
public class RouterTest{
 static int n;static void must(boolean yes,String label){if(!yes)throw new AssertionError(label);n++;}
 static class Trace implements LanguageRouter.Sink{
  int frames,open,closed;boolean active;List<String> langs=new ArrayList<>();
  public void begin(String l){must(!active,"two live recognizers");active=true;open++;langs.add(l);}
  public void audio(short[] p,int n){must(active&&n>0&&n<=1600,"invalid delivery");for(int i=0;i<n;i++)if(p[i]!=(short)((frames+i)%15000+1))throw new AssertionError("Lost or duplicated audio at "+frames);frames+=n;}
  public void end(){active=false;closed++;}public void discard(){active=false;}
 }
 static void unit()throws Exception{
  Trace s=new Trace();String[] votes={"en","en","en","?","fa","en","fa","fa","fa","fa","fa","fa","fa"};int[] idx={0};
  LanguageRouter r=new LanguageRouter(Arrays.asList("en","fa"),(p,m)->votes[Math.min(idx[0]++,votes.length-1)],s);
  int total=16*6400+613;for(int j=0;j<total;){int k=Math.min(823,total-j);short[] b=new short[k];for(int i=0;i<k;i++)b[i]=(short)((j+i)%15000+1);r.push(b,k);j+=k;}r.finish();must(total==s.frames&&s.langs.equals(Arrays.asList("en","fa"))&&s.closed==2,"ordered switch and one final flush");r.finish();must(s.frames==total,"finish idempotent");
  Trace silence=new Trace();try(LanguageRouter q=new LanguageRouter(Arrays.asList("en","fa"),(p,m)->"",silence)){q.push(new short[50000],50000);q.finish();}must(silence.open==0,"silence must not open model");
  Trace cancelled=new Trace();try(LanguageRouter q=new LanguageRouter(Arrays.asList("en","fa"),(p,m)->"en",cancelled)){q.push(new short[6400],6400);}must(cancelled.open==0,"cancel does not flush");
  NativeLid.validate(Arrays.asList("ku-Sorani","ku-Kurmanji"),Arrays.asList("ku-Sorani","ku-Kurmanji"));try{NativeLid.validate(Arrays.asList("uz-Cyrl","uz-Latn"),Arrays.asList("uz"));throw new AssertionError("ambiguous variants");}catch(java.io.IOException ok){n++;}
  System.out.println("Router invariants passed (including contiguous samples, competing votes, double finish, silence, cancel and ambiguous aliases).");
 }
 public static void main(String[] args)throws Exception{
  if(args.length==0){unit();return;}String dir=args[0],file=args[1];String[] codes=args[2].split(",");String pack=args[3];byte[] b=Files.readAllBytes(Paths.get(dir,file));short[] audio=new short[b.length/2];ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(audio);
  for(boolean auto:new boolean[]{false,true}){
    Map<String,String> m=new LinkedHashMap<>();m.put(codes[0],dir+"/"+pack);if(auto)m.put(codes[1],dir+"/"+pack);int[] updates={0},audioAt={0},first={-1};
    long begin=System.nanoTime();try(SpeechRoute route=new SpeechRoute(m,dir+"/silero_vad.onnx",dir+"/tinylid.bin",x->{if(!x.isEmpty()&&first[0]<0)first[0]=audioAt[0];updates[0]++;})){
     for(int i=0;i<audio.length;i+=1600){int end=Math.min(i+1600,audio.length);audioAt[0]=end;route.push(Arrays.copyOfRange(audio,i,end),end-i);}route.finish();
     System.out.println(file+" "+(auto?"auto":"fixed")+" segments="+route.segments+" updates="+updates[0]+" first="+first[0]/16000.+"s wall="+(System.nanoTime()-begin)/1e9+"s | "+route.result());
     must(!route.result().isEmpty()&&updates[0]>1&&first[0]<audio.length,"no live output for "+file);
    }
  }
 }
}
