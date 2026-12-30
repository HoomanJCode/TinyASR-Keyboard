package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
/** Causal selected-language routing. Disjoint audio ranges, bounded lookback, one open recognizer. */
final class LanguageRouter implements AutoCloseable {
 static final int HOP=6400,WINDOW=38400,SESSION=960000;
 interface Detect {String vote(short[] window,int n)throws Exception;}
 interface Sink {void begin(String language)throws Exception;void audio(short[] pcm,int n)throws Exception;void end()throws Exception;void discard();}
 private final short[] history=new short[WINDOW+HOP],hop=new short[HOP];
 private final List<String> codes;private final Detect detector;private final Sink sink;
 private int retained,used,received,sent,start,onset=-1;private boolean open,closed;private String active="",last="";
 LanguageRouter(List<String> languages,Detect d,Sink s){if(languages.isEmpty())throw new IllegalArgumentException();codes=new ArrayList<>(languages);detector=d;sink=s;}
 void push(short[] p,int n)throws Exception{if(closed||n<0||n>p.length)throw new IllegalStateException();for(int i=0;i<n;){int take=Math.min(n-i,HOP-used);System.arraycopy(p,i,hop,used,take);i+=take;used+=take;if(used==HOP||codes.size()==1)step(false);}}
 private void deliver(int end)throws Exception{
  while(sent<end){if(!open){start=sent;sink.begin(active);open=true;}
   int n=Math.min(1600,Math.min(end-sent,start+SESSION-sent));int off=sent-(received-retained);short[] b=Arrays.copyOfRange(history,off,off+n);
   try{sink.audio(b,n);}finally{Arrays.fill(b,(short)0);}sent+=n;if(sent-start==SESSION)endSegment();}
 }
 private void endSegment()throws Exception{if(open){sink.end();open=false;}}
 private int cut(){int target=received-WINDOW/2-HOP;
  int quiet=0,best=0,where=target,origin=received-retained;
  for(int n=640;n<=retained-2*HOP;n+=640){int peak=0;for(int j=n-640;j<n;j++)peak=Math.max(peak,Math.abs((int)history[j]));
   if(peak<328){quiet+=640;int mid=origin+n-quiet/2;if(quiet>=2560&&(quiet>best||(quiet==best&&Math.abs(mid-target)<Math.abs(where-target)))){where=mid;best=quiet;}}else quiet=0;}
  return Math.max(sent,Math.min(received,where));
 }
 private void step(boolean finalStep)throws Exception{
  int n=used;System.arraycopy(hop,0,history,retained,n);retained+=n;received+=n;used=0;
  if(received==0)return;String next="";
  if(codes.size()==1)next=codes.get(0);
  else if((n>0&&!finalStep)||(finalStep&&active.isEmpty())){
   int count=Math.min(WINDOW,retained);short[] w=Arrays.copyOfRange(history,retained-count,retained);String v;
   try{v=detector.vote(w,count);}finally{Arrays.fill(w,(short)0);}
   if(!v.isEmpty()&&onset<0)onset=received-n;
   if(codes.contains(v)&&v.equals(last))next=v;last=v;
  }
  if(active.isEmpty()&&next.isEmpty()&&onset>=0&&(finalStep||received-onset>=WINDOW))next=codes.get(0);
  if(!next.isEmpty()&&!next.equals(active)){if(!active.isEmpty()){deliver(cut());endSegment();}active=next;}
  int end=finalStep||codes.size()==1?received:Math.max(0,received-WINDOW);
  if(active.isEmpty())sent=end;else deliver(end);
  int keep=codes.size()==1?0:Math.min(WINDOW,retained);
  if(keep<retained){System.arraycopy(history,retained-keep,history,0,keep);Arrays.fill(history,keep,retained,(short)0);retained=keep;}
 }
 void finish()throws Exception{if(closed)return;try{step(true);endSegment();}finally{close();}}
 public void close(){if(!closed){closed=true;sink.discard();Arrays.fill(history,(short)0);Arrays.fill(hop,(short)0);}}
}
