package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/**
 * Transcript for one native recognizer session. Native commit and replace events can revise
 * this session's text until it is sealed. Live dictation then inserts it into the editor and
 * opens a fresh session. Partial text always replaces the current preview.
 */
final class StreamingText {
    private String stable = "", draft = "";
    private int revision;
    private final String language;
    StreamingText(String language) { this.language = language; }
    // Keep timing metadata only for the bounded parallel recognition window.
    private boolean timed;
    private List<MixedTail.Tick> committed=Collections.emptyList(), ticks=committed;
    private List<MixedTail.Tick> building;
    StreamingText(String language,boolean timed) {this(language);this.timed=timed;}
    private void start(boolean reset) {
        if(timed)building=reset?new ArrayList<>():new ArrayList<>(committed);
    }
    private void seal(boolean partial) {
        if(!timed)return;
        ticks=building;
        if(!partial)committed=ticks;
        building=null;
    }
    private static int millis(double sec) {
        return Double.isFinite(sec)&&sec>=0&&sec<=61?(int)Math.round(sec*1000):-1;
    }
    MixedTail.Track snapshot(boolean last) {
        return new MixedTail.Track(last?finalText():preview(),last?committed:ticks);
    }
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
            if(building!=null && building.size()<=MixedTail.LIMIT) {
                int start=millis(word.optDouble("start",Double.NaN));
                int end=millis(word.optDouble("end",Double.NaN));
                // Do not treat a subtoken joined to a prior word as a new offset.
                if(text.length()>0 && !Character.isWhitespace(text.charAt(text.length()-1))
                    && !Character.isWhitespace(s.charAt(0)) && !building.isEmpty()) {
                    MixedTail.Tick previous=building.remove(building.size()-1);
                    start=previous.start;
                    if(previous.end<0)end=-1;
                }
                building.add(new MixedTail.Tick(start,end,false,-1,-1));
            }
            text.append(s);
        }
        return text.toString();
    }
    void apply(byte[] json) throws JSONException {
        JSONArray events = new JSONArray(new String(json, StandardCharsets.UTF_8));
        for (int i=0; i<events.length(); i++) {
            JSONObject event=events.getJSONObject(i);
            switch (event.getString("type")) {
                case "partial": start(false); draft=words(words(stable,event.optJSONArray("open")),event.optJSONArray("tail")); seal(true); revision++; break;
                case "commit": start(false);  stable=words(stable,event.getJSONArray("words")); draft=stable; seal(false); revision++; break;
                case "replace": start(true); stable=words("",event.getJSONArray("words")); draft=stable; seal(false); revision++; break;
                default: break; // eou does not contain words
            }
        }
    }
    String fileText(byte[] json)throws JSONException{JSONArray pieces=new JSONArray(new String(json,StandardCharsets.UTF_8));String out="";for(int i=0;i<pieces.length();i++)out=words(out,pieces.getJSONArray(i));return out.trim();}
    String preview(){return draft;}
    String finalText(){return stable.trim();}
    int revision(){return revision;}
}
