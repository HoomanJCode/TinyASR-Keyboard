package io.github.hoomanjcode.tinyasrkeyboard;
public class LogicTest {
 public static void main(String[] args){
  int count=0;
  for(int type:new int[]{0x81,0x91,0xe1,0x12}){if(!KeyboardLogic.password(type))throw new AssertionError("Password "+type);count++;}
  for(int type:new int[]{1,0x21,0x31,2,0x11}){if(KeyboardLogic.password(type))throw new AssertionError("Nonpassword "+type);count++;}
  if(!KeyboardLogic.key("q",true,false,0).equals("Q"))throw new AssertionError();count++;
  if(!KeyboardLogic.key("ش",true,true,0).equals("ش"))throw new AssertionError();count++;
  if(!KeyboardLogic.prefix("a","hello").equals(" hello"))throw new AssertionError();count++;
  if(!KeyboardLogic.prefix(" ","hello").equals("hello"))throw new AssertionError();count++;
  if(!KeyboardLogic.prefix(null,"hello").equals("hello"))throw new AssertionError();count++;
  for(int m=0;m<4;m++)for(boolean fa:new boolean[]{false,true}){if(KeyboardLogic.rows(fa,m).length!=3)throw new AssertionError();count++;}
  if(!KeyboardLogic.rows(true,1)[2][6].equals("؟")||!KeyboardLogic.rows(true,2)[2][7].equals("?")
          ||!KeyboardLogic.rows(false,1)[2][6].equals("?"))throw new AssertionError("question mark");count++;
  String[] expected={"ضصثقفغعهخحج","شسیبلاتنمکگ","ظطزرذدپوچژ"};
  for(int i=0;i<3;i++){
   if(!String.join("",KeyboardLogic.rows(true,0)[i]).equals(expected[i]))throw new AssertionError("Persian row "+i);
   count++;
  }
  TypingLayouts fa=TypingLayouts.by("fa");
  if(!fa.variants("ا").contains("\u0654")||!fa.variants("ز").contains("ژ")||!fa.variants("ج").contains("چ"))throw new AssertionError("Persian holds");count++;
  if(!TypingLayouts.by("ar").variants("ج").isEmpty())throw new AssertionError("Locale-specific holds");count++;
  System.out.println("Keyboard logic: "+count+" checks passed");
 }
}
