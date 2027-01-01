package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.SharedPreferences;
import java.text.Normalizer;
import java.util.*;

/** Bounded counts for completed manual word pairs and confirmed manual corrections. */
final class PersonalWords {
    static final String LEARN="learnPairs",DATA="wordPairs", CLEAR="learnedWordsCleared";
    private final SharedPreferences prefs;
    private String previousTwo="",previous="",partial="",layout="";
    private boolean skip;
    PersonalWords(SharedPreferences p){prefs=p;}
    void reset(){previousTwo=previous=partial=layout="";skip=false;}
    private static String normalized(String locale,String s){
        String lower=s.toLowerCase(Locale.forLanguageTag(locale));
        return locale.equals("fa")?PersianPairs.normalize(lower):Normalizer.normalize(lower,Normalizer.Form.NFC);
    }
    void key(String id,String value){
        if(!prefs.getBoolean(LEARN,true)){reset();return;}
        if(!layout.equals(id)){reset();layout=id;}
        if(value.matches("[\\p{L}\\p{M}\\u200c]+")){
            if(partial.length()+value.length()<=24&&!skip)partial+=value;
            else skip=true;
            return;
        }
        if(!value.matches("[ .,،!?؟؛;。]")){reset();skip=true;return;}
        if(skip){reset();return;}
        if(partial.isEmpty())return;
        String word=normalized(id,partial);partial="";
        if(word.length()<2||RecentClip.privateValue(word)||!word.codePoints().allMatch(c->
                Character.isLetter(c)||c==0x200c||Character.getType(c)==Character.NON_SPACING_MARK)){
            previousTwo=previous="";return;
        }
        if(!previous.isEmpty()){
            if(previousTwo.isEmpty())increment(id+" "+previous+" "+word);
            else increment(id+" "+previous+" "+word,id+" # "+previousTwo+" "+previous+" "+word);
        }
        previousTwo=previous;
        previous=word;
    }
    void rememberCorrection(String id, String original, String revised) {
        String word = normalized(id, revised);
        if (!prefs.getBoolean(LEARN, true) || word.equals(normalized(id, original))
                || word.length() < 2 || word.length() > 24 || !Character.isLetter(word.codePointAt(0))
                || !word.matches("[\\p{L}\\p{M}\\u200c]+") || RecentClip.privateValue(word)) return;
        increment(id + " * " + word);
    }

    void accept(String id,String context,String selection){
        if(!prefs.getBoolean(LEARN,true))return;
        String word=normalized(id,selection);
        if(!learnable(word))return;
        String[] tokens=normalized(id,context).trim().split("\\s+");
        int last=tokens.length-1;
        // Context in the editor might have come from a paste, note, or another keyboard.
        if(!layout.equals(id)||previous.isEmpty()||!previous.equals(tokens[last])){
            increment(id+" * "+word);
            return;
        }
        if(last>0&&!previousTwo.isEmpty()&&previousTwo.equals(tokens[last-1]))
            increment(id+" * "+word,id+" "+previous+" "+word,id+" # "+previousTwo+" "+previous+" "+word);
        else increment(id+" * "+word,id+" "+previous+" "+word);
    }

    String authoredContext(String id,String before){
        if(!layout.equals(id)||previous.isEmpty())return "";
        String context=normalized(id,before.trim());
        if(!context.equals(previous)&&!context.endsWith(" "+previous))return "";
        String two=previousTwo.isEmpty()?"":previousTwo+" "+previous;
        return !two.isEmpty()&&(context.equals(two)||context.endsWith(" "+two))?two:previous;
    }

    Map<String,Integer> rankingCounts(){
        return prefs.getBoolean(LEARN,true)?read():Collections.emptyMap();
    }

    static int rankingBoost(Map<String,Integer> counts,String id,String context,String candidate){
        if(counts.isEmpty())return 0;
        String word=normalized(id,candidate);
        String[] tokens=normalized(id,context).split("[^\\p{L}\\p{M}\\u200c]+");
        int accepted=counts.getOrDefault(id+" * "+word,0);
        int pair=0,trigram=0;
        int last=tokens.length-1;
        if(last>=0)pair=counts.getOrDefault(id+" "+tokens[last]+" "+word,0);
        if(last>0)trigram=counts.getOrDefault(id+" # "+tokens[last-1]+" "+tokens[last]+" "+word,0);
        int contextual=trigram>0?Math.min(14,9+3*trigram):Math.min(10,4*pair);
        return Math.min(10,3*accepted)+contextual;
    }

    private static boolean learnable(String word){
        return word.length()>=2&&word.length()<=24&&Character.isLetter(word.codePointAt(0))
                &&word.matches("[\\p{L}\\p{M}\\u200c]+")&&!RecentClip.privateValue(word);
    }

    boolean protectedSpelling(String id,String typed){
        String word=normalized(id,typed);
        Map<String,Integer> words=read();
        return words.containsKey(id+" ! "+word)||words.containsKey(id+" * "+word);
    }

    boolean forget(String id,String typed){
        if(!prefs.getBoolean(LEARN,true))return false;
        String word=normalized(id,typed);
        LinkedHashMap<String,Integer> rows=read();
        boolean removed=rows.keySet().removeIf(key->{
            String[] tokens=key.split(" ");
            if(tokens.length<3||!id.equals(tokens[0]))return false;
            for(int i=1;i<tokens.length;i++)if(word.equals(tokens[i]))return true;
            return false;
        });
        if(removed){
            reset();
            prefs.edit().putString(DATA,serialize(rows)).apply();
        }
        return removed;
    }

    void rememberRejected(String id,String typed){
        String word=normalized(id,typed);
        if(prefs.getBoolean(LEARN,true)&&word.length()>=4&&word.length()<=24
                &&word.codePoints().allMatch(Character::isLetter)&&!RecentClip.privateValue(word))
            increment(id+" ! "+word);
    }

    private void increment(String... keys) {
        LinkedHashMap<String, Integer> rows = read();
        for(String key:keys){
            int count=rows.getOrDefault(key,0);
            rows.remove(key);
            rows.put(key,Math.min(count+1,255));
            if(rows.size()>256)rows.remove(rows.keySet().iterator().next());
        }
        prefs.edit().putString(DATA,serialize(rows)).apply();
    }

    static String serialize(Map<String,Integer> rows){
        StringBuilder saved=new StringBuilder();
        rows.forEach((row,value)->saved.append(row).append(' ').append(value).append('\n'));
        return saved.toString();
    }

    List<String> completions(String id, String typed) {
        if (!prefs.getBoolean(LEARN, true) || typed.isEmpty()) return Collections.emptyList();
        String prefix = normalized(id, typed);
        String key = id + " * ";
        List<String> results = new ArrayList<>(3);
        for (Map.Entry<String, Integer> row : ranked()) {
            if (!row.getKey().startsWith(key + prefix) || row.getKey().equals(key + prefix)) continue;
            String word = row.getKey().substring(key.length());
            if (word.length() > 24 || !word.matches("[\\p{L}\\p{M}\\u200c]+")) continue;
            Locale locale = Locale.forLanguageTag(id);
            if (typed.codePoints().anyMatch(Character::isUpperCase)) {
                if (typed.equals(typed.toUpperCase(locale))) word = word.toUpperCase(locale);
                else if (Character.isUpperCase(typed.codePointAt(0))) {
                    int first = word.offsetByCodePoints(0, 1);
                    word = word.substring(0, first).toUpperCase(locale) + word.substring(first);
                }
            }
            results.add(word);
            if (results.size() == 3) break;
        }
        return results;
    }

    private LinkedHashMap<String,Integer> read(){
        LinkedHashMap<String,Integer> rows=new LinkedHashMap<>();
        String saved;
        try{saved=prefs.getString(DATA,"");}catch(ClassCastException invalid){return rows;}
        if(saved==null||saved.length()>64*1024)return rows;
        for(String row:saved.split("\n")){
            if(rows.size()>=256)break;
            int split=row.lastIndexOf(' ');
            // A single damaged counter must never take down every prediction on the UI thread.
            if(split<=0||split>128||row.length()-split>4)continue;
            int count;
            try{count=Integer.parseInt(row.substring(split+1));}catch(NumberFormatException invalid){continue;}
            if(count>0&&count<=255)rows.put(row.substring(0,split),count);
        }
        return rows;
    }
    List<String> next(String id,String prompt){
        if(!prefs.getBoolean(LEARN,true)||!prefs.contains(DATA))return Collections.emptyList();
        String[] words=normalized(id,prompt).split("[^\\p{L}\\p{M}\\u200c]+");
        if(words.length==0)return Collections.emptyList();
        String last=words[words.length-1];
        List<Map.Entry<String,Integer>> ranked=ranked();
        LinkedHashSet<String> hits=new LinkedHashSet<>();
        if(words.length>=2)collect(ranked,id+" # "+words[words.length-2]+" "+last+" ",hits);
        collect(ranked,id+" "+last+" ",hits);
        return new ArrayList<>(hits);
    }

    private static void collect(List<Map.Entry<String,Integer>> rows,String context,Set<String> hits){
        for(Map.Entry<String,Integer> row:rows){
            if(hits.size()>=3)return;
            if(row.getKey().startsWith(context))hits.add(row.getKey().substring(context.length()));
        }
    }

    private List<Map.Entry<String,Integer>> ranked(){
        ArrayList<Map.Entry<String,Integer>> ranked=new ArrayList<>(read().entrySet());
        Collections.reverse(ranked);
        ranked.sort((a,b)->b.getValue().compareTo(a.getValue()));
        return ranked;
    }
}
