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
    private final boolean ranked;
    private final NavigableMap<String,Integer> words = new TreeMap<>();

    private TypingLexicon(String layout,boolean ranked){
        this.layout=layout;
        this.locale=Locale.forLanguageTag(layout);
        this.ranked=ranked;
    }

    TypingLexicon(String layout, InputStream data) throws IOException {
        this(layout,true);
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

    static TypingLexicon hunspell(String layout,InputStream data)throws IOException{
        TypingLexicon lexicon=new TypingLexicon(layout,false);
        try(BufferedReader rows=new BufferedReader(new InputStreamReader(data,StandardCharsets.UTF_8))){
            String header=rows.readLine();
            if(header==null||!header.replace("\ufeff","").trim().matches("[0-9]{1,6}"))
                throw new IOException("Invalid dictionary header");
            String line;
            int scanned=0;
            while((line=rows.readLine())!=null){
                if(++scanned>120000||line.length()>512)throw new IOException("Dictionary too large");
                int end=0;
                while(end<line.length()&&line.charAt(end)!='/'&&!Character.isWhitespace(line.charAt(end)))end++;
                String word=line.substring(0,end);
                if(word.length()<2||word.length()>30||!word.equals(word.toLowerCase(lexicon.locale)))continue;
                word=lexicon.normalize(word);
                if(word.codePoints().allMatch(cp->Character.UnicodeScript.of(cp)==Character.UnicodeScript.LATIN
                        &&Character.isLetter(cp)))lexicon.words.put(word,1);
            }
            if(lexicon.words.size()<1000)throw new IOException("Dictionary has too few usable letter words");
        }
        return lexicon;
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
            if(ranked&&result.size()>=3&&word.getValue()<325)break;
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
        return autocorrect(typed,keys,wordCorrection,nearbyKeys,TouchStrictness.BALANCED);
    }

    String autocorrect(String typed,TypingLayouts keys,boolean wordCorrection,Map<Integer,List<String>> nearbyKeys,
                       TouchStrictness strictness){
        if(!ranked)return null;
        String word=correctionToken(typed);
        if(word.isEmpty())return null;
        if(word.length()>=strictness.minimumLength&&!nearbyKeys.isEmpty()){
            Substitution touch=new Substitution();
            for(Map.Entry<Integer,List<String>> item:nearbyKeys.entrySet())
                for(String letter:item.getValue())consider(touch,word,item.getKey(),normalize(letter));
            String answer=touch.confident(strictness.frequency(word.length()),strictness.lead(word.length()));
            if(answer!=null)return answer;
        }
        if(!wordCorrection||word.length()<4)return null;
        return fullCorrection(typed,word,keys);
    }

    private String correctionToken(String typed){
        String word=normalize(typed);
        // Preserve existing words and plausible prefixes, including normalized Persian variants.
        // Treat cased and mixed-script tokens as intentional.
        if (word.length() < 2 || word.length() > 24 || !typed.equals(typed.toLowerCase(locale))
                || !word.codePoints().allMatch(Character::isLetter) || viable(word)) return "";
        Character.UnicodeScript script = Character.UnicodeScript.of(word.codePointAt(0));
        return word.codePoints().allMatch(cp->Character.UnicodeScript.of(cp)==script)?word:"";
    }

    private String fullCorrection(String typed,String word,TypingLayouts keys){
        List<String> swaps = transpositions(word);
        Substitution alternatives=spellingChoices(typed,word,keys,swaps);
        if (swaps.size() == 1 && swaps.get(0).equals(alternatives.best))
            return alternatives.confident(COMMON, TOUCH_LEAD);
        return alternatives.confident(STRONG_SUBSTITUTION, SUBSTITUTION_LEAD);
    }

    private Substitution spellingChoices(String typed,String word,TypingLayouts keys,List<String> swaps){
        Substitution alternatives=new Substitution();
        for(String swap:swaps)alternatives.add(swap,words.get(swap));
        Character.UnicodeScript script=Character.UnicodeScript.of(word.codePointAt(0));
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
        return alternatives;
    }

    List<String> correctionChoices(String typed,TypingLayouts keys,boolean spelling,
                                   Map<Integer,List<String>> neighbors,TouchStrictness strictness){
        if(!ranked)return Collections.emptyList();
        String word=correctionToken(typed);
        int length=word.length();
        if(length==0||length<(spelling?4:strictness.minimumLength))return Collections.emptyList();
        Substitution candidates;
        if(spelling)candidates=spellingChoices(typed,word,keys,transpositions(word));
        else{
            candidates=new Substitution();
            for(Map.Entry<Integer,List<String>> cell:neighbors.entrySet())
                for(String letter:cell.getValue())consider(candidates,word,cell.getKey(),normalize(letter));
        }
        // A model gets bounded alternatives, never arbitrary output. Short words need substantial support.
        int floor=length<=3?strictness.frequency(length):spelling?400:360;
        List<String> result=candidates.seen.stream().filter(candidate->words.get(candidate)>=floor)
                .sorted(Comparator.<String>comparingInt(words::get).reversed().thenComparing(x->x))
                .limit(4).collect(java.util.stream.Collectors.toList());
        return result.size()>3?Collections.emptyList():result;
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
        if(!ranked)return false;
        String word=normalize(prefix+literal);
        return prefix.length()>=2&&prefix.length()<24&&word.equals(prefix+literal)
                &&word.codePoints().allMatch(Character::isLetter)&&!viable(word);
    }

    boolean strongTapWord(String prefix,String letter){
        return words.getOrDefault(normalize(prefix+letter),0)>=COMMON;
    }
}
