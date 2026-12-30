package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Host experiment only. Emit timed Persian words and two contextual English hypotheses. */
public class WordProbe {
    static String model = ".deps/smoke/en-fa.tzf", vad = ".deps/smoke/silero_vad.onnx";
    static JSONArray events(byte[] b) { return new JSONArray(new String(b, StandardCharsets.UTF_8)); }
    static void collect(List<JSONObject> words, byte[] data) {
        for (Object o : events(data)) {
            JSONObject event = (JSONObject)o;
            String kind = event.getString("type");
            if (kind.equals("replace")) words.clear();
            if (kind.equals("commit") || kind.equals("replace"))
                for (Object word : event.getJSONArray("words")) words.add((JSONObject)word);
        }
    }

    static void probe(Path path) throws Exception {
        byte[] b = Files.readAllBytes(path);
        short[] pcm = new short[b.length/2];
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        List<JSONObject> words = new ArrayList<>();
        try (NativeSpeech fa = new NativeSpeech(model, vad, "fa")) {
            for (int i=0; i<pcm.length; i+=1600) {
                short[] chunk = Arrays.copyOfRange(pcm,i,Math.min(i+1600,pcm.length));
                collect(words, fa.push(chunk,chunk.length));
            }
            collect(words, fa.finish());
        }
        int budget = 12;
        for (JSONObject word : words) {
            double start=word.getDouble("start"), end=word.getDouble("end");
            if (end-start < .20 || end-start > 1.0 || word.optBoolean("join") || budget==0) continue;
            budget--;
            for (int pad : new int[]{280,620}) {
                int left = Math.max(0,(int)Math.round(start*16000)-pad*16);
                int right = Math.min(pcm.length,(int)Math.round(end*16000)+pad*16);
                if (left>=right) continue;
                short[] slice = Arrays.copyOfRange(pcm,left,right);
                JSONArray english = new JSONArray();
                for (Object piece : events(NativeSpeech.decode(model,vad,"en",slice))) {
                    for (Object item : (JSONArray)piece) {
                        JSONObject w=(JSONObject)item;
                        for (String edge : new String[]{"start","end"})
                            w.put(edge,w.getDouble(edge)+left/16000.);
                        english.put(w);
                    }
                }
                word.put("pad"+pad,english);
            }
        }
        System.out.println(new JSONObject().put("file",path.getFileName().toString()).put("words",words));
    }
    public static void main(String[] args) throws Exception {
        for (String arg : args) probe(Paths.get(arg));
    }
}
