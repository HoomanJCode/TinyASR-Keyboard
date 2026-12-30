package io.github.hoomanjcode.tinyasrkeyboard;
import java.nio.charset.StandardCharsets;
import org.json.*;
final class NativeSpeech {
  static { System.loadLibrary("tinyasr_keyboard"); }
  static native int version();
  static native byte[] decode(String model,String vad,String language,short[] pcm) throws java.io.IOException;
  static String transcribe(String model,String vad,String language,short[] pcm) throws Exception {
    if(version()!=10) throw new IllegalStateException("Unsupported native version");
    JSONArray pieces=new JSONArray(new String(decode(model,vad,language,pcm),StandardCharsets.UTF_8));
    StringBuilder text=new StringBuilder();
    for(int i=0;i<pieces.length();i++) {JSONArray words=pieces.getJSONArray(i);for(int j=0;j<words.length();j++){
      JSONObject w=words.getJSONObject(j);String t=w.getString("text");if(t.isEmpty())continue;
      if(text.length()>0&&!w.optBoolean("join",false)&&!Character.isWhitespace(t.charAt(0))&&!noSpace(language))text.append(' ');text.append(t);
    }}return text.toString().trim();
  }
  static boolean noSpace(String lang){return lang.startsWith("zh")||lang.startsWith("yue")||lang.startsWith("ja");}
}
