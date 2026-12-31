package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;

final class Writing {
    enum Action {
        CONTINUE("Continue","Write only a short continuation in the same language. Do not repeat the input."),
        CORRECT("Correct","Correct spelling and grammar. Preserve the language and meaning."),
        CONCISE("Concise","Make this shorter in the same language. Preserve the meaning."),
        FORMAL("Formal","Rewrite formally in the same language. Preserve the meaning."),
        ENGLISH("English","Translate into English."),
        PERSIAN("فارسی","Translate into Persian.");
        final String label,instruction;
        Action(String label,String instruction){this.label=label;this.instruction=instruction;}
    }
    static String prompt(LanguageModel model,Action action,String input){
        String source=input.replace('<','＜').replace('>','＞');
        String content=action.instruction+" Return only the resulting text, without explanations.\n\n"
            +source;
        String chat=model==LanguageModel.QWEN?
            "<|im_start|>user\n"+content+"<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n":
            "<start_of_turn>user\n"+content+"<end_of_turn>\n<start_of_turn>model\n";
        return action==Action.CONTINUE?chat+source:chat;
    }
    static String clean(String generated){
        String s=generated.trim();
        if(s.length()>512||s.contains("\ufffd")||s.contains("<|")||s.contains("<think")||
            s.matches("(?s).*[\\p{Cc}&&[^\\n\\t]\\u202a-\\u202e\\u2066-\\u2069].*"))return "";
        return s;
    }
    static List<String> chips(String output){
        Set<String> seen=new HashSet<>();
        List<String> words=new ArrayList<>();
        for(String word:output.split("\n")){
            if(word.length()<=24&&word.matches("\\p{L}[\\p{L}\\p{M}]*(?:[’'‌-]\\p{L}[\\p{L}\\p{M}]*)*")
                &&seen.add(word.toLowerCase(Locale.ROOT)))words.add(word);
            if(words.size()==3)break;
        }
        return words;
    }
}
