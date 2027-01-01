package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
public class PreferencesTest{
 static int n;static void ok(boolean v,String s){if(!v)throw new AssertionError(s);n++;}
 static class P implements PackPlanner.Entry{List<String> langs;long size;P(long s,String... l){size=s;langs=Arrays.asList(l);}public List<String>languages(){return langs;}public long downloadBytes(){return size;}}
 public static void main(String[] args){
  List<P> p=Arrays.asList(new P(0,"en"),new P(20,"fa"),new P(10,"fa","en"),new P(15,"en","de"),new P(7,"de","fr"),new P(0,"fr","de"));
  ok(new PackPlanner(p).solve(Arrays.asList("en","fa")).equals(Arrays.asList(2)),"one shared bundle");ok(new PackPlanner(p).solve(Arrays.asList("fr","de")).equals(Arrays.asList(5)),"existing bundle preferred");
  List<Integer> ids=new PackPlanner(p).solve(Arrays.asList("en","fa","fr","de"));ok(ids.size()==2&&ids.contains(2)&&ids.contains(5),"two distinct files");ok(new PackPlanner(p).solve(Arrays.asList("en","en")).equals(Arrays.asList(0)),"duplicate language");
  try{new PackPlanner(p).solve(Arrays.asList("zz"));throw new AssertionError();}catch(IllegalArgumentException ex){n++;}
  ok(TypingLayouts.all.size()==32&&TypingLayouts.by("he").rtl&&TypingLayouts.by("pl").variants("l").contains("ł"),"layout registry and accents");ok(TypingLayouts.sanitize("fa,ar,fa,x").equals(Arrays.asList("fa","ar")),"independent ordered language subset");ok(TypingLayouts.sanitize("").equals(Arrays.asList("en")),"always one usable layout");
  ok(TypingLayouts.by("fa").rtl&&TypingLayouts.by("ar").rtl&&!TypingLayouts.by("fr").rtl,"RTL layouts");ok(Arrays.asList(TypingLayouts.by("ar").rows[1]).contains("ي")&&Arrays.asList(TypingLayouts.by("fa").rows[1]).contains("ی"),"distinct Persian/Arabic yeh");
  ok(String.join("",TypingLayouts.by("fr").rows[0]).startsWith("azerty")&&String.join("",TypingLayouts.by("de").rows[0]).startsWith("qwertz"),"standard Latin variants");
  ok(TypingLayouts.key("i",true,"tr").equals("İ"),"Turkish locale upper case");ok(TypingLayouts.accents("a").contains("á")&&TypingLayouts.accents("ا").contains("آ"),"alternate characters");
  System.out.println("Model plan and layout checks: "+n+" passed");
 }
}
