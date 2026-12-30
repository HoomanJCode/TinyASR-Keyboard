package io.github.hoomanjcode.tinyasrkeyboard;
import java.nio.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;
// Host-only test class mirrors the exact Android JNI descriptors without Android framework stubs.
final class NativeSpeech {
 static {System.loadLibrary("tinyasr_keyboard");}
 static native int version();
 static native byte[] decode(String model,String vad,String language,short[] pcm)throws java.io.IOException;
 public static void main(String[] args)throws Exception{
  if(version()!=10)throw new AssertionError("API version");byte[] b=Files.readAllBytes(Path.of(args[2]));short[] pcm=new short[b.length/2];ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
  long start=System.nanoTime();String result=new String(decode(args[0],args[1],"en",pcm),StandardCharsets.UTF_8);System.out.println(result);System.out.println("audio_seconds="+pcm.length/16000.0+" decode_seconds="+(System.nanoTime()-start)/1e9);if(!result.toLowerCase().contains("country"))throw new AssertionError("Expected country in public speech sample");
  try{decode(args[0],args[1],"zz",pcm);throw new AssertionError("Invalid language accepted");}catch(java.io.IOException expected){System.out.println("Unsupported language correctly rejected");}
  try{decode(args[0],args[1],"en",new short[0]);throw new AssertionError("Empty audio accepted");}catch(java.io.IOException expected){System.out.println("Empty audio correctly rejected");}
  try{decode("missing.tzf",args[1],"en",pcm);throw new AssertionError("Missing model accepted");}catch(java.io.IOException expected){System.out.println("Missing model correctly rejected");}
 }
}
