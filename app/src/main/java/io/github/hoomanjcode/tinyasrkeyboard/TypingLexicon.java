package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Compact, immutable frequency table for the active typing layout. */
final class TypingLexicon {
    private static final int COMMON = 425;
    private static final int STRONG_SUBSTITUTION = 520;
    private static final int SUBSTITUTION_LEAD = 105;
    private static final int TOUCH_LEAD = 36;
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

    List<String> suggest(String typed){return suggest(typed,3);}

    List<String> suggest(String typed,int limit){
        String token=normalize(typed);
        List<String> result=new ArrayList<>(limit);
        if(token.length()<2||token.length()>30)return result;
        // A correction is useful alongside completions, but typed text stays literal here.
        if(!words.containsKey(token)){
            List<String> fixes=transpositions(token);
            if(!fixes.isEmpty())result.add(matchCase(typed,fixes.get(0)));
        }
        List<Map.Entry<String,Integer>> best=new ArrayList<>(limit);
        for(Map.Entry<String,Integer> word:words.tailMap(token,true).entrySet()){
            if(!word.getKey().startsWith(token))break;
            if(word.getKey().equals(token))continue;
            int i=0;
            while(i<best.size()&&best.get(i).getValue()>=word.getValue())i++;
            if(i<limit){
                best.add(i,word);
                if(best.size()>limit)best.remove(limit);
            }
        }
        for(Map.Entry<String,Integer> word:best){
            if(result.size()==limit)break;
            if(result.size()>=3&&word.getValue()<325)break;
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

    String autocorrect(String typed, TypingLayouts keys, boolean wordCorrection,
            Map<Integer,List<String>> nearbyKeys) {
        String word = normalize(typed);
        // Preserve existing words and plausible prefixes, including normalized Persian variants.
        // Treat cased and mixed-script tokens as intentional.
        if (word.length() < 4 || word.length() > 24 || !typed.equals(typed.toLowerCase(locale))
                || !word.codePoints().allMatch(Character::isLetter) || viable(word)) return null;
        Character.UnicodeScript script = Character.UnicodeScript.of(word.codePointAt(0));
        if (!word.codePoints().allMatch(cp -> Character.UnicodeScript.of(cp) == script))
            return null;

        if (!nearbyKeys.isEmpty()) {
            Substitution touch = new Substitution();
            for (Map.Entry<Integer,List<String>> item : nearbyKeys.entrySet())
                for(String letter : item.getValue()) consider(touch,word,item.getKey(),normalize(letter));
            String answer = touch.confident(COMMON, TOUCH_LEAD);
            if (answer != null) return answer;
        }
        if (!wordCorrection) return null;

        List<String> swaps = transpositions(word);
        Substitution alternatives = new Substitution();
        for (String swap : swaps) alternatives.add(swap, words.get(swap));
        // Only propose letters on this layout or its held variants. Limit candidates to one edit.
        // A change of normalization length is safe to leave literal.
        if (typed.length() == word.length()) {
            Set<String> letters = new HashSet<>();
            for (String[] row : keys.rows) {
                for (String key : row) {
                    letters.add(normalize(key));
                    keys.variants(key).codePoints().filter(Character::isLetter)
                            .mapToObj(cp -> new String(Character.toChars(cp)))
                            .map(this::normalize).forEach(letters::add);
                }
            }
            for(int i=0;i<=word.length();){
                for(String letter:letters){
                    if(letter.codePointCount(0,letter.length())!=1 || Character.UnicodeScript.of(letter.codePointAt(0))!=script)continue;
                    if(i<word.length())consider(alternatives,word,i,letter);
                    attest(alternatives,word.substring(0,i)+letter+word.substring(i));
                }
                if(i==word.length())break;
                int next=i+Character.charCount(word.codePointAt(i));
                attest(alternatives,word.substring(0,i)+word.substring(next));
                i=next;
            }
        }
        if (swaps.size() == 1 && swaps.get(0).equals(alternatives.best))
            return alternatives.confident(COMMON, TOUCH_LEAD);
        return alternatives.confident(STRONG_SUBSTITUTION, SUBSTITUTION_LEAD);
    }

    private void consider(Substitution choices, String word, int index, String letter) {
        if (index < 0 || index >= word.length() || letter.codePointCount(0, letter.length()) != 1
                || Character.isLowSurrogate(word.charAt(index))) return;
        int from = word.codePointAt(index);
        int to = letter.codePointAt(0);
        if (from == to || Character.UnicodeScript.of(from) != Character.UnicodeScript.of(to)) return;
        String candidate = word.substring(0, index) + letter
                + word.substring(index + Character.charCount(from));
        attest(choices,candidate);
    }

    private void attest(Substitution choices,String candidate){
        Integer score=words.get(candidate);
        if(score!=null)choices.add(candidate,score);
    }

    private static final class Substitution {
        private final Set<String> seen=new HashSet<>();
        private String best;
        private int high, second;

        private void add(String word, int score) {
            if(!seen.add(word))return;
            if (score > high) {
                second = high;
                high = score;
                best = word;
            } else if (score > second) second = score;
        }

        private String confident(int minimum, int lead) {
            return high >= minimum && high - second >= lead ? best : null;
        }
    }

    int frequency(String word){return words.getOrDefault(normalize(word),0);}

    boolean attested(String word){return frequency(word)>0;}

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
