package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;

public class SpeechModeTest {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        List<String> pair = Arrays.asList("fa","en");
        SpeechMode auto = new SpeechMode(pair, SpeechMode.AUTO);
        SpeechMode en = auto.next(), fa = en.next();
        check(auto.label().equals("EN+FA Auto") && auto.routes().equals(pair));
        check(en.id.equals("en") && fa.id.equals("fa") && fa.next().automatic());
        check(auto.follow("fa", x -> {throw new AssertionError();}) == auto);
        check(en.follow("fa", x -> true).id.equals("fa"));
        check(en.follow("fa", x -> false) == en && en.follow("fr", x -> true) == en);
        check(new SpeechMode(pair, "de").automatic());
        SpeechMode one = new SpeechMode(Arrays.asList("de"), "auto");
        check(!one.automatic() && one.next().id.equals("de"));
        List<String> many = new ArrayList<>(Arrays.asList("fr","ar-EG","tr","zh-Hant","de"));
        SpeechMode recording = new SpeechMode(many, "tr");
        SpeechMode pending = recording.follow("ar", x -> true);
        check(pending.id.equals("ar-EG"));
        Set<String> cycle = new HashSet<>();
        for (int i=0; i<=many.size(); i++) {
            check(cycle.add(pending.id));
            pending = pending.next();
        }
        check(cycle.containsAll(many) && cycle.contains("auto") && pending.id.equals("ar-EG"));
        many.clear();
        check(recording.routes().equals(Collections.singletonList("tr")));
        check(new SpeechMode(Arrays.asList("ar-EG","ar-IQ"), "ar-EG").match("ar") == null);
        check(new SpeechMode(Arrays.asList("ar","ar-IQ"), "ar-IQ").match("ar").equals("ar"));
        System.out.println("Speech mode cycle, fallback, Auto, variants and snapshot checks passed");
    }
}
