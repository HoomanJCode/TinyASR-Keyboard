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
        check(Writing.proposal(CONTINUE,"See you tomorrow at",
                " **brightly**.  \n\nIt’s a cheerful and optimistic way to end a message! 😊").isEmpty());
        check(Writing.proposal(CONTINUE,"See you tomorrow at"," the station.\n").equals("the station."));
        check(Writing.proposal(ENGLISH,"hola","**Hello**").equals("Hello"));
        check(Writing.proposal(CORRECT,"The meeting start at nine tomorrow.","9").isEmpty());
        check(Writing.proposal(CORRECT,"She go to schol every day.","She goes to school every day.").equals("She goes to school every day."));
        check(Writing.proposal(CORRECT,"The meeting start at 7.","The meeting starts at 9.").isEmpty());
        check(Writing.proposal(FORMAL,"میشه جلسه رو عوض کنی؟","Please move the meeting.").isEmpty());
        check(Writing.proposal(ENGLISH,"سلام ساعت ۳ می‌رسم","I will arrive at 3.").equals("I will arrive at 3."));
        check(Writing.proposal(ENGLISH,"سلام ساعت ۳ می‌رسم","I will arrive at 4.").isEmpty());
        check(Writing.proposal(SPANISH,"My sister buys two books.","The translation is: My sister buys two books.").isEmpty());
        check(Writing.composed("یک پیام برای مریم بنویس","مریم، سپاسных.").isEmpty());
        check(Writing.composed("Write a short greeting","Hello there!").equals("Hello there!"));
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
