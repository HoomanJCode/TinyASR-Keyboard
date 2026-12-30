package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Exercise the production route and composing controller with mode changes during real partials. */
final class ModeReplayTest implements VoiceComposition.Editor {
    private String draft = "", field = "prefix ";
    private int commits, previews;
    private SpeechMode next = new SpeechMode(Arrays.asList("fa","en"), "en");

    public boolean compose(String s) { draft = s; return true; }
    public boolean commit(String s) { commits++; field += s; draft = ""; return true; }
    public boolean finish() { field += draft; draft = ""; return true; }

    private void replay(Path dir, String file, String lang, String expected) throws Exception {
        SpeechMode capture = next;
        if (!capture.id.equals(lang)) throw new AssertionError("Wrong language at start");
        Map<String,String> paths = new LinkedHashMap<>();
        for (String code : capture.routes()) paths.put(code, dir.resolve("en-fa.tzf").toString());
        byte[] bytes = Files.readAllBytes(dir.resolve(file));
        ShortBuffer pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        String before = field;
        int originalCommits = commits;
        previews = 0;
        VoiceComposition span = new VoiceComposition(this, false);
        try (SpeechRoute route = new SpeechRoute(paths,dir.resolve("silero_vad.onnx").toString(),
                "no-detector-for-single-language", partial -> {
            span.preview(partial);
            if (partial.isEmpty()) return;
            if (++previews == 1) next = next.next();
            if (previews == 2) next = next.follow("fa", code -> true);
            if (!span.ownsSpan() || !field.equals(before) || !draft.equals(partial))
                throw new AssertionError("Preview escaped composing span");
        })) {
            while (pcm.hasRemaining()) {
                short[] chunk = new short[Math.min(pcm.remaining(),1600)];
                pcm.get(chunk);
                route.push(chunk,chunk.length);
            }
            route.finish();
            if (previews<2 || !route.segments.equals(Collections.singletonList(lang))
                    || !route.result().contains(expected)) throw new AssertionError("Route changed mid-stream");
            span.finish(route.result());
            span.preview("late");
            span.finish("duplicate");
            if (!field.equals(before+route.result()) || !draft.isEmpty() || commits!=originalCommits+1)
                throw new AssertionError("Final failed to replace draft exactly once");
            System.out.println(lang+" previews="+previews+", one final, next="+next.id);
        }
    }

    public static void main(String[] args) throws Exception {
        ModeReplayTest test = new ModeReplayTest();
        Path dir = Paths.get(args[0]);
        test.replay(dir,"jfk.pcm","en","country");
        test.replay(dir,"fa-sample.pcm","fa","این");
        if (!test.next.automatic()) throw new AssertionError("Layout overrode queued Auto");
    }
}
