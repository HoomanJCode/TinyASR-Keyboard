package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class Compare {
    static String chat(LanguageModel m,String user){
        return m==LanguageModel.QWEN?
            "<|im_start|>user\n"+user+"<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n":
            "<start_of_turn>user\n"+user+"<end_of_turn>\n<start_of_turn>model\n";
    }
    static String infer(NativeLanguage lm,LanguageModel m,String prompt,boolean raw){
        return lm.infer(".deps/"+m.file,prompt,raw,new AtomicBoolean());
    }
    public static void main(String[] args)throws Exception{
        LanguageModel m=LanguageModel.valueOf(args[0]);
        try(NativeLanguage lm=new NativeLanguage()){
            for(String line:Files.readAllLines(Path.of("tests/persian/"+args[1]+".tsv"))){
                String[] row=line.split("\t");
                if(row.length==2){
                    String src=row[1].substring(0,row[1].lastIndexOf(' '));
                    System.out.println(line+"\tRAW "+Writing.chips(infer(lm,m,src,true))+"\tCUE "+
                        Writing.chips(infer(lm,m,"متن فارسی:\n"+src,true))+"\tCHAT "+
                        Writing.clean(infer(lm,m,chat(m,"فقط یک کلمه بعدی را به فارسی بنویس.\n"+src),false)).replace('\n',' '));
                }else{
                    boolean correct=row[0].equals("correct");
                    String a=correct?Writing.prompt(m,Writing.Action.CORRECT,row[1]):
                        chat(m,"Translate to Persian. Only output the translation.\n"+row[1]);
                    String b=chat(m,(correct?"غلط‌های املایی و دستوری را اصلاح کن. فقط متن درست را بنویس.\n":
                        "فقط ترجمهٔ فارسی این جمله را بنویس.\n")+row[1]);
                    System.out.println(line+"\tEN "+Writing.clean(infer(lm,m,a,false)).replace('\n',' ')+
                        "\tFA "+Writing.clean(infer(lm,m,b,false)).replace('\n',' '));
                }
            }
        }
    }
}
