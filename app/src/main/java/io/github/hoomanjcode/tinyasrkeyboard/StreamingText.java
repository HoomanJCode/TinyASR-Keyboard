package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/**
 * Snapshot of this utterance only. Android replaces the single owned composing span; commits
 * it once on Stop. Stable decoder segments accumulate, but partials always replace, never append.
 * This handles full-context corrections even when a host coalesces intermediate UI updates.
 */
final class StreamingText {
    private String stable = "", draft = "";
    private int revision;
    private final String language;
    StreamingText(String language) { this.language = language; }
    private boolean compact() {return language.startsWith("zh") || language.startsWith("ja") || language.startsWith("yue");}
    private String words(String prefix, JSONArray words) throws JSONException {
        if (words == null) return prefix;
        StringBuilder text = new StringBuilder(prefix);
        for (int i=0; i<words.length(); i++) {
            JSONObject word=words.getJSONObject(i);
            String s=word.getString("text");
            if (s.isEmpty()) continue;
            if (text.length()>0 && !compact() && !word.optBoolean("join") &&
                    !Character.isWhitespace(text.charAt(text.length()-1)) && !Character.isWhitespace(s.charAt(0))) text.append(' ');
            text.append(s);
        }
        return text.toString();
    }
    void apply(byte[] json) throws JSONException {
        JSONArray events = new JSONArray(new String(json, StandardCharsets.UTF_8));
        for (int i=0; i<events.length(); i++) {
            JSONObject event=events.getJSONObject(i);
            switch (event.getString("type")) {
                case "partial": draft=words(words(stable,event.optJSONArray("open")),event.optJSONArray("tail")); revision++; break;
                case "commit":  stable=words(stable,event.getJSONArray("words")); draft=stable; revision++; break;
                case "replace": stable=words("",event.getJSONArray("words")); draft=stable; revision++; break;
                default: break; // eou does not contain words
            }
        }
    }
    String fileText(byte[] json)throws JSONException{JSONArray pieces=new JSONArray(new String(json,StandardCharsets.UTF_8));String out="";for(int i=0;i<pieces.length();i++)out=words(out,pieces.getJSONArray(i));return out.trim();}
    String preview(){return draft;}
    String finalText(){return stable.trim();}
    int revision(){return revision;}
}
