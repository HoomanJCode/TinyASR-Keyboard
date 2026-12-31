package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Print synthetic fixtures only. One process per model. See plan.md. */
public class HeldOut {
    static boolean hit(List<String> words,String label){
        return words.stream().anyMatch(w->PersianPairs.normalize(w).equalsIgnoreCase(PersianPairs.normalize(label)));
    }
    static String raw(NativeLanguage lm,LanguageModel m,String prompt){
        return lm.infer(".deps/"+m.file,prompt,true,new AtomicBoolean());
    }
    public static void main(String[] args)throws Exception{
        LanguageModel m=LanguageModel.valueOf(args[0]);
        System.out.println(m);
        long load=System.nanoTime();
        PersianPairs pairs=new PersianPairs(Files.newInputStream(Path.of("app/src/main/assets",PersianPairs.ASSET)));
        System.out.println("Index load us "+(System.nanoTime()-load)/1000);
        Map<String,int[]> stats=new LinkedHashMap<>();
        List<Long> times=new ArrayList<>(),lookup=new ArrayList<>();
        try(NativeLanguage lm=new NativeLanguage()){
            for(String line:Files.readAllLines(Path.of("tests/persian/heldout.tsv"))){
                String[] row=line.split("\t");
                if(row.length==3){
                    boolean correct=row[0].equals("correct");
                    String prompt=correct?Writing.prompt(m,Writing.Action.CORRECT,row[1]):
                        Compare.chat(m,"Translate to Persian. Only output the translation.\n"+row[1]);
                    long now=System.nanoTime();
                    String answer=Writing.clean(Compare.infer(lm,m,prompt,false)).replace('\n',' ');
                    String preview=correct?Writing.proposal(Writing.Action.CORRECT,row[1],answer):"disabled";
                    System.out.println(line+"\tgenerated="+answer+"\tpreview="+preview+"\tms="+(System.nanoTime()-now)/1000000);
                    continue;
                }
                int split=row[1].lastIndexOf(' ');
                String prefix=row[1].substring(0,split),label=row[1].substring(split+1);
                String layout=row[0].equals("english")?"en":"fa";
                boolean fa=PersianPairs.applicable(layout,prefix);
                String input=fa?PersianPairs.normalize(prefix):prefix;
                long now=System.nanoTime();
                List<String> dict=fa?pairs.lookup(input):Collections.emptyList();
                if(fa)lookup.add((System.nanoTime()-now)/1000);
                List<String> model=Writing.chips(raw(lm,m,input));
                List<String> assisted=new ArrayList<>(dict);
                assisted.addAll(fa?PersianPairs.remaining(dict,model):model);
                long elapsed=(System.nanoTime()-now)/1000000;
                times.add(elapsed);
                int[] counts=stats.computeIfAbsent(row[0],k->new int[4]);
                counts[0]++;
                if(hit(model,label))counts[1]++;
                if(hit(dict,label))counts[2]++;
                if(hit(assisted,label))counts[3]++;
                System.out.println(line+"\tmodel="+model+"\tpairs="+dict+"\tcombined="+assisted+"\tms="+elapsed);
            }
        }
        stats.forEach((name,v)->System.out.println(name+" [total, model, dictionary, combined] "+Arrays.toString(v)));
        System.out.println("Cold ms "+times.remove(0));Collections.sort(times);Collections.sort(lookup);
        System.out.println("Warm ms "+times);System.out.println("Lookup us "+lookup);
        Files.lines(Path.of("/proc/self/status")).filter(s->s.startsWith("VmHWM")).forEach(System.out::println);
    }
}
