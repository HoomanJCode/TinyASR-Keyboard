package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;

final class Writing {
    enum Action {
        CONTINUE("Continue","Finish the sentence with a few new words."),
        CORRECT("Correct","Correct spelling and grammar. Preserve the language and meaning."),
        CONCISE("Concise","Summarize in a few words in the same language."),
        FORMAL("Formal","Rewrite this sentence in formal language."),
        ENGLISH("English","Translate into English."),
        SPANISH("Spanish","Translate into Spanish.");
        final String label,instruction;
        Action(String label,String instruction){this.label=label;this.instruction=instruction;}
    }
    static NativeLanguage.Mode budget(Action action){
        if(action==Action.CONTINUE)return NativeLanguage.Mode.CONTINUE;
        if(action==Action.ENGLISH||action==Action.SPANISH)return NativeLanguage.Mode.TRANSLATE;
        return NativeLanguage.Mode.WRITING;
    }
    static String prompt(LanguageModel model,Action action,String input){
        String source=input.replace('<','＜').replace('>','＞');
        String content=action.instruction+"\n"+source;
        if(action==Action.CONCISE&&source.matches("[\\p{ASCII}]+"))content="Summarize in a few words.\n"+source;
        if(action==Action.CORRECT)content=action.instruction+" Return only the resulting text, without explanations.\n\n"+source;
        if(action==Action.ENGLISH||action==Action.SPANISH){
            String target=action==Action.ENGLISH?"English":"Spanish";
            String language=source.matches("(?s).*[آ-ی].*")?"Persian":action==Action.ENGLISH?"Spanish":"English";
            content="Translate the "+language+" sentence to "+target+".\n"+language+": "+source+"\n"+target+":";
        }
        String chat=model==LanguageModel.QWEN?
            "<|im_start|>user\n"+content+"<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n":
            "<start_of_turn>user\n"+content+"<end_of_turn>\n<start_of_turn>model\n";
        return action==Action.CONTINUE?chat+source:chat;
    }
    static String clean(String generated){
        String s=generated.trim();
        if(s.length()>512||s.contains("\ufffd")||s.contains("<|")||s.contains("<think")||
            s.codePoints().anyMatch(c->(Character.isISOControl(c)&&c!='\n'&&c!='\t')||
                (c>=0x202a&&c<=0x202e)||(c>=0x2066&&c<=0x2069)))return "";
        return s;
    }
    static String proposal(Action action,String input,String output){
        String source=input.trim();
        String answer=clean(output);
        if(action==Action.CONTINUE&&answer.startsWith(source))answer=answer.substring(source.length()).trim();
        if(action==Action.ENGLISH||action==Action.SPANISH||action==Action.FORMAL){
            int paragraph=answer.lastIndexOf("\n\n");
            if(paragraph>0&&answer.substring(0,paragraph).trim().endsWith(":"))answer=answer.substring(paragraph+2).trim();
            answer=answer.replaceFirst("^The (?:Spanish|English) translation is: *","");
            if(!answer.matches("(?s).*[a-zA-Z].*")&&action!=Action.FORMAL)return "";
        }
        if(!source.contains("**"))answer=answer.replace("**","");
        if(answer.length()>1&&answer.startsWith("\"")&&answer.endsWith("\"")&&!source.startsWith("\""))
            answer=answer.substring(1,answer.length()-1).trim();
        if(answer.equalsIgnoreCase(source)||answer.endsWith(":")||answer.length()>190)return "";
        if(action==Action.CORRECT&&source.matches("(?s).*[آ-ی].*")&&!nearCorrection(source,answer))return "";
        return answer;
    }
    // Small models sometimes translate or answer a correction request. Decline large edits.
    private static boolean nearCorrection(String source,String answer){
        if(!answer.matches("(?s).*[آ-ی].*")||
            !source.replaceAll("[^\\p{Nd}]","").equals(answer.replaceAll("[^\\p{Nd}]","")))return false;
        int[] row=new int[answer.length()+1];
        for(int j=0;j<row.length;j++)row[j]=j;
        for(int i=1;i<=source.length();i++){
            int diagonal=row[0];
            row[0]=i;
            for(int j=1;j<row.length;j++){
                int old=row[j];
                int change=source.charAt(i-1)==answer.charAt(j-1)?0:1;
                row[j]=Math.min(diagonal+change,1+Math.min(old,row[j-1]));
                diagonal=old;
            }
        }
        return row[answer.length()]<=Math.max(1,source.length()/5);
    }
    static List<String> completions(String prefix,String output){
        Character.UnicodeScript script=Character.UnicodeScript.of(prefix.codePointAt(0));
        StringBuilder complete=new StringBuilder();
        for(String suffix:output.split("\\n")){
            if(!suffix.isEmpty()&&suffix.codePoints().allMatch(cp->!Character.isLetter(cp)||
                    Character.UnicodeScript.of(cp)==script))complete.append(prefix).append(suffix).append('\n');
        }
        return chips(complete.toString());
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
