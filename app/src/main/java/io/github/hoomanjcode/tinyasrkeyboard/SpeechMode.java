package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.util.function.Predicate;

/** A preference for the next utterance. The selected set and Auto's route order belong to Settings. */
final class SpeechMode {
    static final String AUTO = "auto";
    final List<String> selected;
    final String id;
    private final List<String> group;

    SpeechMode(List<String> codes, String saved) {this(codes,saved,Collections.emptyList());}
    SpeechMode(List<String> codes,String saved,List<String> active) {
        if (codes.isEmpty()) throw new IllegalArgumentException("Choose a speech language");
        selected = Collections.unmodifiableList(new ArrayList<>(codes));
        group=active.size()==2&&selected.containsAll(active)&&!active.get(0).equals(active.get(1))
                ?Collections.unmodifiableList(new ArrayList<>(active)):selected;
        id = selected.size() == 1 ? selected.get(0) : selected.contains(saved) ? saved : AUTO;
    }

    private SpeechMode(SpeechMode original,List<String> usable){
        selected=original.selected;
        group=Collections.unmodifiableList(new ArrayList<>(usable));
        id=AUTO;
    }
    SpeechMode available(List<String> usable){return new SpeechMode(this,usable);}
    boolean automatic() { return AUTO.equals(id); }

    List<String> routes() {
        return automatic() ? group : Collections.singletonList(id);
    }

    SpeechMode next() {
        List<String> cycle = new ArrayList<>(selected);
        Collections.sort(cycle);
        int index = cycle.indexOf(id) + 1;
        return new SpeechMode(selected, index == cycle.size() ? AUTO : cycle.get(index));
    }

    // Prefer an exact code. A regional variant can follow its base layout only if unambiguous.
    String match(String layout) {
        if (selected.contains(layout)) return layout;
        if(layout.equals("en-GB")||layout.equals("fr-CA"))layout=layout.substring(0,2);
        if(selected.contains(layout))return layout;
        String match = null;
        for (String code : selected) {
            if (!code.split("[-_]", 2)[0].equals(layout)) continue;
            if (match != null) return null;
            match = code;
        }
        return match;
    }

    SpeechMode follow(String layout, Predicate<String> ready) {
        if (automatic()) return this;
        String code = match(layout);
        return code != null && ready.test(code) ? new SpeechMode(selected, code) : this;
    }

    // Auto starts with the entire enabled set. A layout change can focus a ready pair.
    // Cycling through the individual languages back to Auto restores the entire group.
    SpeechMode focus(String layout,Predicate<List<String>> ready){
        String code=match(layout);
        if(code==null)return this;
        if(!automatic())return follow(layout,c->ready.test(Collections.singletonList(c)));
        if(selected.size()<3||group.size()==2&&group.contains(code)&&ready.test(group))return this;
        LinkedHashSet<String> companions=new LinkedHashSet<>();
        if(selected.contains("en"))companions.add("en");
        companions.addAll(group);companions.addAll(selected);
        for(String other:companions){
            if(other.equals(code))continue;
            List<String> pair=Arrays.asList(other,code);
            if(ready.test(pair))return new SpeechMode(selected,AUTO,pair);
        }
        return this;
    }

    String label() {
        if (!automatic()) return id.toUpperCase(Locale.ROOT);
        if(group.size()==1)return group.get(0).toUpperCase(Locale.ROOT)+" Auto";
        if (group.size() == 2) {
            List<String> pair = new ArrayList<>(group);
            Collections.sort(pair);
            String names = String.join("+", pair);
            if (names.length() <= 7) return names.toUpperCase(Locale.ROOT) + " Auto";
        }
        return "Auto · " + group.size();
    }
}
