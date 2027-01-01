package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
/** Independently authored mobile letter layers; no Gboard assets or platform layout dumps. */
final class TypingLayouts {
 static final Map<String,TypingLayouts> all=new LinkedHashMap<>();
 final String id,label;final String[][] rows;final boolean rtl;
 private TypingLayouts(String id,String label,boolean rtl,String...r){this.id=id;this.label=label;this.rtl=rtl;rows=new String[r.length][];for(int i=0;i<r.length;i++)rows[i]=r[i].codePoints().mapToObj(Character::toChars).map(String::new).toArray(String[]::new);all.put(id,this);}
 String wordList(){return id.equals("fr-CA")?"fr":id.equals("en-GB")?"en":id;}
 boolean arabicScript(){return rtl&&!id.equals("he");}
 private static void latin(String code,String name){
  new TypingLayouts(code,name+" · QWERTY",false,"qwertyuiop","asdfghjkl","zxcvbnm");
 }
 static{
  new TypingLayouts("en","English · QWERTY",false,"qwertyuiop","asdfghjkl","zxcvbnm");
  latin("nl","Nederlands");latin("pl","Polski");latin("ro","Română");
  latin("id","Indonesia");latin("ms","Melayu");latin("fil","Filipino");
  latin("sw","Kiswahili");latin("ca","Català");latin("af","Afrikaans");
  latin("en-GB","English (UK)");latin("fr-CA","Français (Canada)");
  new TypingLayouts("zh-Hans","中文 · Pinyin",false,"qwertyuiop","asdfghjkl","zxcvbnm");
  new TypingLayouts("he","עברית",true,"קראטוןםפ","שדגכעיחלךף","זסבהנמצתץ");
  new TypingLayouts("uk","Українська",false,"йцукенгшщзхї","фівапролджє","ячсмитьбю");
  new TypingLayouts("cs","Čeština · QWERTZ",false,"qwertzuiop","asdfghjkl","yxcvbnm");
  new TypingLayouts("hr","Hrvatski · QWERTZ",false,"qwertzuiopš","asdfghjklčć","yxcvbnmđž");
  new TypingLayouts("hu","Magyar · QWERTZ",false,"qwertzuiopőú","asdfghjkléá","íyxcvbnmöü");
  for(String code:new String[]{"fi","sv"})
   new TypingLayouts(code,code.equals("fi")?"Suomi":"Svenska",false,"qwertyuiopå","asdfghjklöä","zxcvbnm");
  new TypingLayouts("da","Dansk",false,"qwertyuiopå","asdfghjklæø","zxcvbnm");
  new TypingLayouts("no","Norsk",false,"qwertyuiopå","asdfghjkløæ","zxcvbnm");
  new TypingLayouts("fa","فارسی",true,"ضصثقفغعهخحج","شسیبلاتنمکگ","ظطزرذدپوچژ");
  new TypingLayouts("ar","العربية",true,"ضصثقفغعهخحجد","شسيبلاتنمكط","ئءؤرلىةوزظ");
  new TypingLayouts("fr","Français · AZERTY",false,"azertyuiop","qsdfghjklm","wxcvbn");
  new TypingLayouts("de","Deutsch · QWERTZ",false,"qwertzuiopü","asdfghjklöä","yxcvbnmß");
  new TypingLayouts("es","Español · QWERTY",false,"qwertyuiop","asdfghjklñ","zxcvbnm");
  new TypingLayouts("it","Italiano · QWERTY",false,"qwertyuiop","asdfghjkl","zxcvbnm");
  new TypingLayouts("pt","Português · QWERTY",false,"qwertyuiop","asdfghjklç","zxcvbnm");
  new TypingLayouts("tr","Türkçe · Q",false,"qwertyuıopğü","asdfghjklşi","zxcvbnmöç");
  new TypingLayouts("ru","Русский · ЙЦУКЕН",false,"йцукенгшщзхъ","фывапролджэ","ячсмитьбю");
  new TypingLayouts("el","Ελληνικά",false,"ςερτυθιοπ","ασδφγηξκλ","ζχψωβνμ");
 }
 static TypingLayouts by(String id){return all.getOrDefault(id,all.get("en"));}
 static List<String> sanitize(String csv){List<String> r=new ArrayList<>();for(String c:csv.split(","))if(all.containsKey(c)&&!r.contains(c))r.add(c);if(r.isEmpty())r.add("en");return r;}
 static String accents(String c){switch(c){case "a":return "àáâäãåæ";case "e":return "èéêë";case "i":return "ìíîï";case "o":return "òóôöõœ";case "u":return "ùúûü";case "c":return "ç";case "n":return "ñ";case "ا":return "آأإٱ";case "ي":return "ىئ";case "و":return "ؤ";case "ه":return "ۀة";case "е":return "ё";default:return "";}}
 String variants(String letter){
  if(id.equals("fa")){
   switch(letter){
    case "ا":return accents(letter)+"ء\u0654";
    case "ی":return "ئ";
    case "ز":return "ژ";
    case "ج":return "چ";
   }
  }
  if(id.equals("uk")&&letter.equals("г"))return "ґ";
  if(id.equals("pl")||id.equals("cs")||id.equals("ro")||id.equals("hu")||id.equals("hr")){
   switch(letter){
    case "a":return "ąăâá";case "c":return "ćč";case "d":return "ďđ";case "e":return "ęěé";
    case "i":return "íî";case "l":return "ł";case "n":return "ńň";case "o":return "óöő";
    case "r":return "ř";case "s":return "śšș";case "t":return "ťț";case "u":return "úůüű";
    case "y":return "ý";case "z":return "źżž";
   }
  }
  if(id.equals("en-GB")&&letter.equals("p"))return "£";
  if(id.equals("ca")&&letter.equals("l"))return "·";
  if(id.equals("he")||id.equals("uk")||id.equals("zh-Hans"))return "";
  return accents(letter);
 }
 static String key(String s,boolean shift,String lang){return shift?s.toUpperCase(Locale.forLanguageTag(lang)):s;}
}
