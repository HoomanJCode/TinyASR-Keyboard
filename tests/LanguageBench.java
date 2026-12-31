package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static io.github.hoomanjcode.tinyasrkeyboard.Writing.Action.*;

/** Synthetic fixtures only. Uses the same JNI, prompts and filters as the keyboard. */
public class LanguageBench {
    static final String[][] fixtures={
        {"English casual","how are you","see you later","thank you so much","let me know","have a good day","what time is it"},
        {"English formal","please find attached","thank you for your consideration","we look forward to hearing","to whom it may concern","as soon as possible","kind regards"},
        {"Persian casual","حالت چطوره","خیلی ممنون از شما","صبح بخیر","کجا می‌ری","دلم برات تنگ شده","به من زنگ بزن"},
        {"Persian formal","با سلام و احترام","با تشکر از شما","به اطلاع می‌رساند","لطفاً توجه فرمایید","خواهشمند است","با احترام"},
        {"Mixed","لطفا فایل PDF","امروز meeting داریم","please send the فایل","مرسی see you","سلام how are you","میشه لینک رو send کنی"}
    };
    public static void main(String[] args) throws Exception {
        LanguageModel model=LanguageModel.valueOf(args[0]);
        String file=".deps/"+model.file;
        AtomicBoolean stop=new AtomicBoolean();
        try(NativeLanguage lm=new NativeLanguage()){
            if(args.length>1&&"--limits".equals(args[1])){
                for(String context:new String[]{"hel","how are y","she is arriv","سلا","فردا به مدرس","لطفا send the fi"}){
                    String word=context.substring(context.lastIndexOf(' ')+1);
                    String output=lm.infer(file,context,NativeLanguage.Mode.PREFIX,stop);
                    System.out.println(context+" | "+Writing.completions(word,output));
                }
                for(String context:new String[]{"جلسه ‌حضور‌ پژوهش‌ علمی‌ فردا‌ احتمالاً‌ برگزار‌ خواهد‌ شد‌ ".repeat(3)+"خبر",
                      "𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷𐐷 how are"}){
                    String output=lm.infer(file,context,NativeLanguage.Mode.NEXT_WORD,stop);
                    System.out.println("Long context | "+Writing.chips(output));
                }
                return;
            }
            ArrayList<Long> times=new ArrayList<>();
            for(String[] group:fixtures){
                int hits=0;
                for(int i=1;i<group.length;i++){
                    int split=group[i].lastIndexOf(' ');
                    String prompt=group[i].substring(0,split),target=group[i].substring(split+1);
                    long now=System.nanoTime();
                    List<String> words=Writing.chips(lm.infer(file,prompt,true,stop));
                    long elapsed=(System.nanoTime()-now)/1000000;
                    times.add(elapsed);
                    System.out.println(prompt+" | "+target+" | "+words+" | "+elapsed);
                    if(words.stream().anyMatch(target::equalsIgnoreCase))hits++;
                }
                System.out.println(group[0]+" "+hits+"/"+(group.length-1));
            }
            System.out.println("Cold ms "+times.remove(0));
            Collections.sort(times);
            System.out.println("Warm ms "+times);
            Writing.Action[] actions={CORRECT,CORRECT,CONTINUE,CONTINUE,ENGLISH,SPANISH,ENGLISH,CONCISE,FORMAL};
            String[] samples={"She go to schol every day.","من دیروز به مدرسه رفتمم.","See you tomorrow at",
                "فردا صبح برای","جلسه ساعت سه شروع می‌شود.","The train leaves at noon.","El tren sale al mediodía.",
                "I am writing to let you know that we have completed the work.","hey can you send the file today?"};
            for(int i=0;i<actions.length;i++){
                long now=System.nanoTime();
                String output=Writing.proposal(actions[i],samples[i],lm.infer(file,Writing.prompt(model,actions[i],samples[i]),Writing.budget(actions[i]),stop));
                System.out.println(actions[i]+" | "+samples[i]+" | "+output+" | "+(System.nanoTime()-now)/1000000);
            }
        }
        java.nio.file.Files.lines(java.nio.file.Path.of("/proc/self/status")).filter(s->s.startsWith("VmHWM")).forEach(System.out::println);
    }
}
