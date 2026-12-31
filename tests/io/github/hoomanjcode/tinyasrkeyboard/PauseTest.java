package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Real JNI timing measures the first 100 ms block after a pause, excluding microphone/UI. */
public final class PauseTest {
    static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    static void transitions() throws Exception {
        DictationState s=new DictationState();
        check(!s.keepAwake(true) && !s.accept() && !s.resume() && s.start() && !s.start());
        int first=s.awaitCapture();
        check(s.recording(first) && s.keepAwake(true) && !s.keepAwake(false));
        check(s.pause() && !s.recording(first) && !s.pause() && !s.keepAwake(true));
        FutureTask<Integer> reader=new FutureTask<>(s::awaitCapture);
        new Thread(reader).start();
        try { reader.get(30,TimeUnit.MILLISECONDS); throw new AssertionError("Paused read"); }
        catch (TimeoutException expected) {}
        check(s.resume() && !s.resume() && !s.recording(first));
        int next=reader.get(1,TimeUnit.SECONDS);
        check(s.recording(next) && s.accept() && !s.accept() && !s.recording(next));
        check(!s.resume() && !s.pause() && !s.keepAwake(true) && s.complete() && !s.complete());
        s=new DictationState();
        check(s.start()&&!s.review()&&!s.insert()&&s.accept()&&!s.insert()&&s.review());
        check(!s.review()&&!s.accept()&&!s.resume()&&!s.pause()&&!s.complete());
        check(!s.keepAwake(true)&&s.awaitCapture()<0&&s.insert()&&!s.insert()&&s.idle());
        for (int phase=0;phase<5;phase++) {
            s=new DictationState();
            s.start();
            if (phase>0) s.pause();
            if (phase==2) check(s.accept());
            if (phase==3) { s.limit(); check(!s.resume()); }
            if (phase==4) check(s.accept()&&s.review());
            s.cancel();
            check(!s.insert());
            check(!s.keepAwake(true) && s.awaitCapture()<0 && !s.accept() && !s.complete() && !s.start());
        }
        System.out.println("Pause, ticket invalidation, visible-only awake, limit, finish and cancellation passed.");
    }

    // A strict replay failure must distinguish a changed route from a decoder revision.
    static final class Replay {
        final List<String> segments;
        final String text;
        Replay(SpeechRoute route) {
            segments = List.copyOf(route.segments);
            text = route.result();
        }

        String difference(Replay other) {
            if (!segments.equals(other.segments))
                return "route " + segments + " vs " + other.segments;
            if (text.equals(other.text)) return "";
            int i = 0;
            while (i < Math.min(text.length(), other.text.length()) && text.charAt(i) == other.text.charAt(i)) i++;
            // Only the four public host fixtures reach this code.
            String kind = words().equals(other.words()) ? "punctuation/spacing only" : "words differ";
            return "route " + segments + ", " + kind + ", first text difference at " + i +
                    " (uninterrupted vs paused): " + excerpt(i) + " vs " + other.excerpt(i);
        }

        private String words() {
            return text.replaceAll("[\\p{P}\\p{Z}\\s]+", " ").strip();
        }

        private String excerpt(int i) {
            return "'" + text.substring(Math.max(0, i - 12), Math.min(text.length(), i + 20)) + "'";
        }
    }

    static Replay run(Path root,String file,String languages,boolean pause) throws Exception {
        ShortBuffer audio=ByteBuffer.wrap(Files.readAllBytes(root.resolve(file))).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        Map<String,String> packs=new LinkedHashMap<>();
        for (String code:languages.split(",")) packs.put(code,root.resolve("en-fa.tzf").toString());
        DictationState s=new DictationState();
        s.start();
        List<Long> warm=new ArrayList<>();
        long first=0;
        try (SpeechRoute route=new SpeechRoute(packs,root.resolve("silero_vad.onnx").toString(),
                root.resolve("tinylid.bin").toString(),x->{})) {
            for (int i=0;audio.hasRemaining();i++) {
                short[] samples=new short[Math.min(1600,audio.remaining())];
                audio.get(samples);
                boolean resume=pause && i>=45 && i%10==5 && samples.length==1600;
                if (resume) {
                    int id=s.awaitCapture();
                    check(s.pause());
                    Thread.sleep(25);
                    check(!s.recording(id) && s.resume() && !s.recording(id));
                }
                check(s.recording(s.awaitCapture()));
                long start=System.nanoTime();
                route.push(samples,samples.length);
                long elapsed=System.nanoTime()-start;
                if (i==0) first=elapsed;
                if (resume) warm.add(elapsed);
            }
            check(s.pause() && s.accept());
            route.finish();
            check(s.complete() && !s.complete() && !route.result().isEmpty());
            if (pause) {
                Collections.sort(warm);
                System.out.printf(Locale.ROOT,"%s %s route=%s firstPush=%.3fms warm n=%d median=%.3fms max=%.3fms%n",
                    file,languages,route.segments,first/1e6,warm.size(),warm.get(warm.size()/2)/1e6,warm.get(warm.size()-1)/1e6);
            }
            return new Replay(route);
        }
    }
    public static void main(String[] args) throws Exception {
        transitions();
        if(args.length==0)return;
        Path root=Paths.get(args[0]);
        List<String> failures = new ArrayList<>();
        for(String[] a:new String[][]{{"jfk.pcm","en"},{"fa-sample.pcm","fa"},{"92.pcm","fa,en"},{"163.pcm","fa,en"}}) {
            Replay baseline = run(root,a[0],a[1],false);
            String difference = baseline.difference(run(root,a[0],a[1],true));
            if (!difference.isEmpty()) failures.add(a[0] + " " + difference);
        }
        if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
        System.out.println("All paused results and routes match uninterrupted replays.");
    }
}
