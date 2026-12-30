package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.util.function.Predicate;

/** A preference for the next utterance. The selected set and Auto's route order belong to Settings. */
final class SpeechMode {
    static final String AUTO = "auto";
    final List<String> selected;
    final String id;

    SpeechMode(List<String> codes, String saved) {
        if (codes.isEmpty()) throw new IllegalArgumentException("Choose a speech language");
        selected = Collections.unmodifiableList(new ArrayList<>(codes));
        id = selected.size() == 1 ? selected.get(0) : selected.contains(saved) ? saved : AUTO;
    }

    boolean automatic() { return AUTO.equals(id); }

    List<String> routes() {
        return automatic() ? selected : Collections.singletonList(id);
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

    String label() {
        if (!automatic()) return id.toUpperCase(Locale.ROOT);
        if (selected.size() == 2) {
            List<String> pair = new ArrayList<>(selected);
            Collections.sort(pair);
            String names = String.join("+", pair);
            if (names.length() <= 7) return names.toUpperCase(Locale.ROOT) + " Auto";
        }
        return "Auto · " + selected.size();
    }
}
