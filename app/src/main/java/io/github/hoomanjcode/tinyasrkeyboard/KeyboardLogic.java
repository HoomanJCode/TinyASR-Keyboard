package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.Locale;
final class KeyboardLogic {
 static final String[][] EN={"q w e r t y u i o p".split(" "),"a s d f g h j k l".split(" "),"z x c v b n m".split(" ")};
 static final String[][] FA={"ض ص ث ق ف غ ع ه خ ح ج چ".split(" "),"ش س ی ب ل ا ت ن م ک گ".split(" "),"ظ ط ز ر ذ د پ و ژ".split(" ")};
 static final String[][] NUM={"1 2 3 4 5 6 7 8 9 0".split(" "),"@ # $ % & - + ( ) /".split(" "),"* \" ' : ; ! ? ،".split(" ")};
 static final String[][] EXTRA={"~ ` | • √ π ÷ × ¶ ∆".split(" "),"£ € ¥ ^ ° = { } [ ]".split(" "),"< > _ \\ © ® ™ ؟".split(" ")};
 static final String[][] EMOJI={"😀 😂 🙂 😍 😎 🥰 😢 😡".split(" "),"👍 🙏 👋 ❤️ 🎉 ✅ ⭐ 🔥".split(" "),"🤔 💪 💻 🎮 ☕ 🌷 🌍 😊".split(" ")};
 static String[][] rows(boolean fa,int mode){return mode==1?NUM:mode==2?EXTRA:mode==3?EMOJI:fa?FA:EN;}
 static String key(String s,boolean shift,boolean fa,int mode){return shift&&!fa&&mode==0?s.toUpperCase(Locale.ROOT):s;}
 static boolean password(int type){int cls=type&15,var=type&0xff0;return (cls==1&&(var==0x80||var==0x90||var==0xe0))||(cls==2&&var==0x10);}
 static String prefix(CharSequence before,String text){if(before==null||before.length()==0||text.isEmpty())return text;char c=before.charAt(before.length()-1);return Character.isWhitespace(c)||Character.isWhitespace(text.charAt(0))?text:" "+text;}
}
