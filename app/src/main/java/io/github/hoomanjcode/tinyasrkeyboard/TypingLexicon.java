package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Compact, immutable frequency table for the active typing layout. */
final class TypingLexicon {
    private static final int COMMON = 425;
    private final String layout;
    private final Locale locale;
    private final NavigableMap<String,Integer> words = new TreeMap<>();

    TypingLexicon(String layout, InputStream data) throws IOException {
        this.layout=layout;
        locale=Locale.forLanguageTag(layout);
        try(BufferedReader rows=new BufferedReader(new InputStreamReader(
                new GZIPInputStream(data),StandardCharsets.UTF_8))){
            String line;
            while((line=rows.readLine())!=null){
                int tab=line.indexOf('\t');
                if(tab<1)throw new IOException("Invalid typing lexicon");
                words.put(line.substring(0,tab),Integer.parseInt(line.substring(tab+1)));
            }
        }
    }

    String normalize(String text){
        String lower=text.toLowerCase(locale);
        return layout.equals("fa")?PersianPairs.normalize(lower):Normalizer.normalize(lower,Normalizer.Form.NFC);
    }

    private String matchCase(String typed,String word){
        if(typed.equals(typed.toUpperCase(locale)))return word.toUpperCase(locale);
        if(Character.isUpperCase(typed.codePointAt(0)))
            return word.substring(0,1).toUpperCase(locale)+word.substring(1);
        return word;
    }

    List<String> suggest(String typed){
        String token=normalize(typed);
        List<String> result=new ArrayList<>(3);
        if(token.length()<2||token.length()>30)return result;
        // A correction is useful alongside completions, but typed text stays literal here.
        if(!words.containsKey(token)){
            List<String> fixes=transpositions(token);
            if(!fixes.isEmpty())result.add(matchCase(typed,fixes.get(0)));
        }
        List<Map.Entry<String,Integer>> best=new ArrayList<>(3);
        for(Map.Entry<String,Integer> word:words.tailMap(token,true).entrySet()){
            if(!word.getKey().startsWith(token))break;
            if(word.getKey().equals(token))continue;
            int i=0;
            while(i<best.size()&&best.get(i).getValue()>=word.getValue())i++;
            if(i<3){
                best.add(i,word);
                if(best.size()>3)best.remove(3);
            }
        }
        for(Map.Entry<String,Integer> word:best){
            if(result.size()==3)break;
            result.add(matchCase(typed,word.getKey()));
        }
        return result;
    }

    private List<String> transpositions(String token){
        List<String> matches=new ArrayList<>();
        if(token.length()<3)return matches;
        for(int i=0;i<token.length()-1;i++){
            char a=token.charAt(i),b=token.charAt(i+1);
            if(a==b||!Character.isLetter(a)||!Character.isLetter(b))continue;
            String candidate=token.substring(0,i)+b+a+token.substring(i+2);
            if(words.containsKey(candidate)&&!matches.contains(candidate))matches.add(candidate);
        }
        matches.sort(Comparator.comparingInt((String word)->words.get(word)).reversed());
        return matches;
    }

    String autocorrect(String typed){
        String word=normalize(typed);
        if(word.length()<4||word.length()>30||!word.equals(typed)||!word.codePoints().allMatch(Character::isLetter)
                ||viable(word))return null;
        List<String> fixes=transpositions(word);
        return fixes.size()==1&&words.get(fixes.get(0))>=COMMON?fixes.get(0):null;
    }

    boolean attested(String word){return words.containsKey(normalize(word));}

    private boolean viable(String word){
        String following=words.ceilingKey(word);
        return following!=null&&following.startsWith(word);
    }

    boolean mayCorrectTap(String prefix,String literal){
        String word=normalize(prefix+literal);
        return prefix.length()>=2&&prefix.length()<24&&word.equals(prefix+literal)
                &&word.codePoints().allMatch(Character::isLetter)&&!viable(word);
    }

    boolean strongTapWord(String prefix,String letter){
        return words.getOrDefault(normalize(prefix+letter),0)>=COMMON;
    }
}
