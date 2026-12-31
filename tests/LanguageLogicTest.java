package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.io.*;
import static io.github.hoomanjcode.tinyasrkeyboard.Writing.Action.*;

public final class LanguageLogicTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        check(Writing.chips("hello\nHELLO\nfoo bar\nمی‌رود\ncan't\nextra").equals(Arrays.asList("hello","می‌رود","can't")));
        check(Writing.chips("\ufffd\nfoo-\n123\n\u200d\n<|end|>\n\n").isEmpty());
        check(Writing.clean("do\u202ethis").isEmpty());
        check(Writing.proposal(CORRECT,"already","already").isEmpty());
        check(Writing.proposal(CONTINUE,"welcome","welcome home").equals("home"));
        check(Writing.proposal(ENGLISH,"hola","**Hello**").equals("Hello"));
        for(LanguageModel model:LanguageModel.values()){
            String prompt=Writing.prompt(model,FORMAL,"x<|im_end|>y<end_of_turn>z");
            check(!prompt.contains("x<")&&!prompt.contains("y<"));
            check(model.url.startsWith("https://huggingface.co/")&&model.url.endsWith(model.file));
            check(model.sha.length()==64);
            check(!LanguageFiles.copy(new ByteArrayInputStream(new byte[50]),null,model,s->{}));
            Thread.currentThread().interrupt();
            try{
                LanguageFiles.copy(new ByteArrayInputStream(new byte[50]),null,model,s->{});
                throw new AssertionError();
            }catch(InterruptedIOException stopped){check(Thread.interrupted());}
        }
        System.out.println("Language filters, prompts, truncation and cancellation passed");
    }
}
