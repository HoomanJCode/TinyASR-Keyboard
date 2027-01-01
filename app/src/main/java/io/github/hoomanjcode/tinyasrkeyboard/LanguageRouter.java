package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
/** Causal selected-language routing. Disjoint audio ranges, bounded lookback, one open recognizer. */
final class LanguageRouter implements AutoCloseable {
 static final int HOP=6400,WINDOW=38400,SESSION=960000;
 // Use a quiet gap after six seconds when possible, with a hard 20-second segment bound.
 static final int MIN_ROLL=6*16000, MAX_ROLL=20*16000, ROLL_QUIET=9600;
 interface Detect {String vote(short[] window,int n)throws Exception;}
 interface Sink {
  void begin(String language)throws Exception;
  void audio(short[] pcm,int n)throws Exception;
  void end()throws Exception;
  default void endAt(long through)throws Exception{end();}
  default void silenceThrough(long through){}
  void discard();
 }
 private final short[] history=new short[WINDOW+HOP],hop=new short[HOP];
 private final List<String> codes;private final Detect detector;private final Sink sink;private final boolean rolling;
 // Keep ordinary Auto unchanged. Parallel recognition sends earlier disjoint hops
 // once the language is known. Shorter rolls bound the editable candidate window.
 private int lag=WINDOW,parallelLimit;
 void parallel(){lag=2*HOP;parallelLimit=8*16000;}
 private int retained,used,quiet;private long received,sent,start,onset=-1;private boolean open,closed;private String active="",last="";
 LanguageRouter(List<String> languages,Detect d,Sink s){this(languages,d,s,false);}
 LanguageRouter(List<String> languages,Detect d,Sink s,boolean rolling){this.rolling=rolling;if(languages.isEmpty())throw new IllegalArgumentException();codes=new ArrayList<>(languages);detector=d;sink=s;}
 void push(short[] p,int n)throws Exception{if(closed||n<0||n>p.length)throw new IllegalStateException();for(int i=0;i<n;){int take=Math.min(n-i,HOP-used);System.arraycopy(p,i,hop,used,take);i+=take;used+=take;if(used==HOP||codes.size()==1)step(false);}}
 private void deliver(long end)throws Exception{
  while(sent<end){
   if(!open){start=sent;quiet=0;sink.begin(active);open=true;}
   int limit=parallelLimit>0?parallelLimit:rolling?MAX_ROLL:SESSION;
   int n=(int)Math.min(1600,Math.min(end-sent,start+limit-sent));
   short[] block=copyHistory(sent,n);
   if(rolling){
    boolean silent=true;
    for(short sample:block)if(Math.abs((int)sample)>96){silent=false;break;}
    quiet=silent?Math.min(ROLL_QUIET,quiet+n):0;
   }
   try{sink.audio(block,n);}finally{Arrays.fill(block,(short)0);}
   sent+=n;
   if(sent-start==limit||(rolling&&sent-start>=MIN_ROLL&&quiet>=ROLL_QUIET))endSegment();
  }
 }
 private void endSegment()throws Exception{if(open){sink.endAt(sent);open=false;}}
 private long cut(){long target=received-WINDOW/2-HOP;
  int quiet=0,best=0;long where=target,origin=received-retained;
  for(int n=640;n<=retained-2*HOP;n+=640){int peak=0;for(int j=n-640;j<n;j++)peak=Math.max(peak,Math.abs((int)history[(int)((origin+j)%history.length)]));
   if(peak<328){quiet+=640;long mid=origin+n-quiet/2;if(quiet>=2560&&(quiet>best||(quiet==best&&Math.abs(mid-target)<Math.abs(where-target)))){where=mid;best=quiet;}}else quiet=0;}
  return Math.max(sent,Math.min(received,where));
 }
 private short[] copyHistory(long position,int count){
  if(position<received-retained||position+count>received)throw new IllegalStateException("PCM lookback exceeded");
  short[] dest=new short[count];
  int at=(int)(position%history.length), first=Math.min(count,history.length-at);
  System.arraycopy(history,at,dest,0,first);
  System.arraycopy(history,0,dest,first,count-first);
  return dest;
 }
 private void step(boolean finalStep)throws Exception{
  int n=used;
  int at=(int)(received%history.length), first=Math.min(n,history.length-at);
  System.arraycopy(hop,0,history,at,first);
  System.arraycopy(hop,first,history,0,n-first);
  if(rolling&&active.isEmpty()&&onset<0){
   for(int i=0;i<n;i++)if(Math.abs((int)hop[i])>4){onset=received+i;break;}
  }
  retained+=n;received+=n;used=0;
  if(received==0)return;String next="";
  if(codes.size()==1)next=codes.get(0);
  else if((n>0&&!finalStep)||(finalStep&&active.isEmpty())){
   int count=Math.min(WINDOW,retained);short[] w=copyHistory(received-count,count);String v;
   try{v=detector.vote(w,count);}finally{Arrays.fill(w,(short)0);}
   if(!v.isEmpty()&&onset<0)onset=received-n;
   if(codes.contains(v)&&v.equals(last))next=v;last=v;
  }
  if(active.isEmpty()&&next.isEmpty()&&onset>=0&&(finalStep||received-onset>=WINDOW))next=codes.get(0);
  if(!next.isEmpty()&&!next.equals(active)){if(!active.isEmpty()){deliver(cut());endSegment();}active=next;}
  long end=finalStep||codes.size()==1?received:Math.max(0,received-(active.isEmpty()?WINDOW:lag));
  if(active.isEmpty()){
   sent=end;
   if(rolling)sink.silenceThrough(sent);
  }else deliver(end);
  int keep=codes.size()==1?0:Math.min(WINDOW,retained);
  int dropped=retained-keep;
  int oldest=(int)((received-retained)%history.length);
  int untilEnd=Math.min(dropped,history.length-oldest);
  Arrays.fill(history,oldest,oldest+untilEnd,(short)0);
  Arrays.fill(history,0,dropped-untilEnd,(short)0);
  retained=keep;
 }
 void finish()throws Exception{if(closed)return;try{step(true);endSegment();}finally{close();}}
 public void close(){if(!closed){closed=true;sink.discard();Arrays.fill(history,(short)0);Arrays.fill(hop,(short)0);}}
}
