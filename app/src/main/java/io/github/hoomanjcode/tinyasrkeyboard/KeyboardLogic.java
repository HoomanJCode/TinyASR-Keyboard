package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.Locale;
final class KeyboardLogic {
 static final String[][] NUM={"1 2 3 4 5 6 7 8 9 0".split(" "),"@ # $ % & - + ( ) /".split(" "),"* \" ' : ; ! ? ،".split(" ")};
 static final String[][] EXTRA={"~ ` | • √ π ÷ × ¶ ∆".split(" "),"£ € ¥ ^ ° = { } [ ]".split(" "),"< > _ \\ © ® ™ ؟".split(" ")};
 static final String[][] EMOJI={"😀 😂 🙂 😍 😎 🥰 😢 😡".split(" "),"👍 🙏 👋 ❤️ 🎉 ✅ ⭐ 🔥".split(" "),"🤔 💪 💻 🎮 ☕ 🌷 🌍 😊".split(" ")};
 static String[][] rows(boolean fa,int mode){
  if(fa&&(mode==1||mode==2)){
   String[][] result=(mode==1?NUM:EXTRA).clone();
   result[2]=result[2].clone();
   if(mode==1)result[2][6]="؟";else result[2][7]="?";
   return result;
  }
  return mode==1?NUM:mode==2?EXTRA:mode==3?EMOJI:TypingLayouts.by(fa?"fa":"en").rows;
 }
 static String key(String s,boolean shift,boolean fa,int mode){return shift&&!fa&&mode==0?s.toUpperCase(Locale.ROOT):s;}
 static boolean password(int type){int cls=type&15,var=type&0xff0;return (cls==1&&(var==0x80||var==0x90||var==0xe0))||(cls==2&&var==0x10);}
 static String prefix(CharSequence before,String text){if(before==null||before.length()==0||text.isEmpty())return text;char c=before.charAt(before.length()-1);return Character.isWhitespace(c)||Character.isWhitespace(text.charAt(0))?text:" "+text;}
}
