package io.github.hoomanjcode.tinyasrkeyboard;
import java.io.*;import java.util.*;
/** Worker-thread only; no audio or guesses leave the device. */
final class NativeLid implements AutoCloseable {
 static {System.loadLibrary("tinyasr_keyboard");}
 private static native long open(String lid,String vad) throws IOException;
 private static native String classes(long lid);
 private static native String vote(long lid,short[] pcm,int n,String codes)throws IOException;
 private static native void release(long lid);
 private final String candidates;private long id;
 NativeLid(String lid,String vad,List<String> codes)throws IOException{
  candidates=String.join(",",codes);id=open(lid,vad);if(id==0)throw new IOException("Cannot open detector");
  try{validate(codes,Arrays.asList(classes(id).split(",")));}catch(IOException e){close();throw e;}
 }
 static void validate(List<String> codes,List<String> classes)throws IOException{
  Set<String> all=new HashSet<>(),seen=new HashSet<>();for(String c:classes)all.add(norm(c));
  for(String c:codes){String k=norm(c);if(!all.contains(k))k=k.split("-")[0];if(!all.contains(k)||!seen.add(k))throw new IOException("Auto-detection cannot distinguish "+c+" in this selection. Choose one writing variant, or use one speech language manually.");}
 }
 private static String norm(String x){return x.toLowerCase(Locale.ROOT).replace('_','-');}
 String detect(short[] pcm,int n)throws IOException{if(id==0)throw new IOException("Closed detector");return vote(id,pcm,n,candidates);}
 public void close(){if(id!=0){release(id);id=0;}}
}
