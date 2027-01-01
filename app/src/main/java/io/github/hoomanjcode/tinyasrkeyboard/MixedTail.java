package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.*;
import java.util.regex.*;

/**
 * Dictionary-free FA base / EN alternate selector.
 * One instance per uncommitted segment. Call only from the serial decoder.
 * The caller owns capture, ASR, evidence calibration, the worker and the InputConnection.
 * Times are integer milliseconds from the SAME audio origin. now is monotonic elapsed ms.
 */
public final class MixedTail {
    static final int LIMIT = 24, MAX_CHARS = 240, OPTIONS = 6, LIVE_MS = 620, FINAL_MS = 650;
    static final Pattern WORD = Pattern.compile("\\S+");
    static final Pattern FA = Pattern.compile("[\\p{IsArabic}\\p{M}\\u200C]+");
    static final Pattern EN = Pattern.compile("[A-Za-z]{1,24}(?:[-'’][A-Za-z]{1,24}){0,2}");
    static final Pattern END = Pattern.compile("[.,?!،؛؟…]+$");
    static final Pattern IDS = Pattern.compile("[1-6](,[1-6]){0,2}");

    public static final class Owner {
        final long session;
        final long editorEpoch;
        final long segment;
        Owner(long session, long editorEpoch, long segment) {
            this.session = session;
            this.editorEpoch = editorEpoch;
            this.segment = segment;
        }
        boolean matches(Owner other) { return other!=null && session==other.session && editorEpoch==other.editorEpoch && segment==other.segment; }
    }
    // locked covers manual edits, uncertain words, names, code, etc. Set both sentinels
    // to -1 if calibrated window language evidence and word scores are unavailable.
    public static final class Tick {
        final int start;
        final int end;
        final boolean locked;
        final double english;
        final double confidence;
        Tick(int start, int end, boolean locked, double english, double confidence) {
            if (!score(english) || !score(confidence)) throw new IllegalArgumentException("score");
            this.start = start;
            this.end = end;
            this.locked = locked;
            this.english = english;
            this.confidence = confidence;
        }
        int start(){ return start; }
        int end(){ return end; }
        static boolean score(double x) { return x == -1 || (x >= 0 && x <= 1); }
    }
    public static final class Track {
        final String raw;
        final List<Tick> time;
        Track(String raw, List<Tick> time) {
            this.raw = raw;
            this.time = Collections.unmodifiableList(new ArrayList<>(time));
        }
        List<Tick> time(){ return time; }
    }
    // newSample strictly increases for separate votes. A final may reuse the last audio boundary.
    public static final class Frame {
        final Owner owner;
        final long revision;
        final long newSample;
        final boolean last;
        final Track fa;
        final Track en;
        final boolean eligible;
        Frame(Owner owner, long revision, long newSample, boolean last,
                        Track fa, Track en, boolean eligible) {
            this.owner = owner;
            this.revision = revision;
            this.newSample = newSample;
            this.last = last;
            this.fa = fa;
            this.en = en;
            this.eligible = eligible;
        }
    }
    public static final class Choice {
        final int from;
        final int to;
        final int start;
        final int end;
        final String base;
        final String value;
        final boolean local;
        final double fit;
        final int votes;
        Choice(int from, int to, int start, int end, String base, String value,
                         boolean local, double fit, int votes) {
            this.from = from;
            this.to = to;
            this.start = start;
            this.end = end;
            this.base = base;
            this.value = value;
            this.local = local;
            this.fit = fit;
            this.votes = votes;
        }
        int start(){ return start; }
        int end(){ return end; }
        boolean local(){ return local; }
    }
    public static final class Request {
        final Owner owner;
        final long revision;
        final long deadline;
        final String prompt;
        final List<Choice> choices;
        Request(Owner owner, long revision, long deadline, String prompt,
                          List<Choice> choices) {
            this.owner = owner;
            this.revision = revision;
            this.deadline = deadline;
            this.prompt = prompt;
            this.choices = choices;
        }
        String prompt(){ return prompt; }
        List<Choice> choices(){ return choices; }
    }
    public static final class View {
        final String tail;
        final Request request;
        final String reason;
        View(String tail, Request request, String reason) {
            this.tail = tail;
            this.request = request;
            this.reason = reason;
        }
        String tail(){ return tail; }
        Request request(){ return request; }
        String reason(){ return reason; }
    }
    public static final class Commit {
        final Owner owner;
        final long revision;
        final String tail;
        Commit(Owner owner, long revision, String tail) {
            this.owner = owner;
            this.revision = revision;
            this.tail = tail;
        }
        String tail(){ return tail; }
    }

    private static final class Span {
        final int lo;
        final int hi;
        final int start;
        final int end;
        final String text;
        final double language;
        final double confidence;
        final int firstEnd;
        final int lastStart;
        Span(int lo, int hi, int start, int end, String text,
                        double language, double confidence, int firstEnd, int lastStart) {
            this.lo = lo;
            this.hi = hi;
            this.start = start;
            this.end = end;
            this.text = text;
            this.language = language;
            this.confidence = confidence;
            this.firstEnd = firstEnd;
            this.lastStart = lastStart;
        }
        int start(){ return start; }
        int end(){ return end; }
    }
    private static final class Sample {
        final long number;
        final long at;
        final List<Span> words;
        Sample(long number, long at, List<Span> words) {
            this.number = number;
            this.at = at;
            this.words = words;
        }
    }
    private static final class Held {
        final Choice c;
        final long until;
        Held(Choice c, long until) {
            this.c = c;
            this.until = until;
        }
    }
    private final Owner owner;
    private final Deque<Sample> recent = new ArrayDeque<>(3);
    private final List<Held> held = new ArrayList<>(3);
    private boolean closed, sealed;
    private long revision = -1, audio = -1, nextAsk, stopDeadline, clock;
    private String raw = "", visible = "";
    private Request pending;

    public MixedTail(Owner owner) { this.owner = Objects.requireNonNull(owner); }

    // Offsets refer to exact source UTF-16, not a normalized reconstruction.
    // Windows include up to four adjacent tokens, never internal punctuation or a lock.
    private static List<Span> spans(Track track, boolean english) {
        if (track == null || track.raw.isEmpty() || track.raw.length() > MAX_CHARS
                || track.time.isEmpty() || track.time.size() > LIMIT
                || track.raw.matches("(?s).*[<>@/\\p{Cc}\\p{Zl}\\p{Zp}\\u202A-\\u202E\\u2066-\\u2069].*"))
            return Collections.emptyList();
        var m = WORD.matcher(track.raw);
        int n = track.time.size(), last = 0;
        int[] lo = new int[n], hi = new int[n];
        for (int i=0; i<n; i++) {
            Tick t = track.time.get(i);
            if (!m.find() || t.start < 0 || t.start < last-40 || t.end <= t.start || t.end > 61000)
                return Collections.emptyList();
            lo[i] = m.start(); hi[i] = m.end(); last = t.end;
        }
        if (m.find()) return Collections.emptyList();
        var out = new ArrayList<Span>();
        for (int i=0; i<n; i++) {
            int start = track.time.get(i).start;
            double lid = 1, conf = 1;
            for (int j=i; j<Math.min(i+4,n); j++) {
                Tick t = track.time.get(j);
                if (t.locked || t.end-t.start < 80 || t.end-t.start > 1800 || t.end-start > 2400
                        || (j>i && t.start-track.time.get(j-1).end > 250)) break;
                String word = track.raw.substring(lo[j],hi[j]);
                String core = END.matcher(word).replaceFirst("");
                if (!(english ? EN : FA).matcher(core).matches()
                        || core.codePoints().anyMatch(c -> !Character.isLetter(c)
                            && c != 0x200C && c != '-' && c != '\'' && c != '’'
                            && Character.getType(c) != Character.NON_SPACING_MARK)) break;
                if (english && (t.english >= 0 && t.english < .80
                        || t.confidence >= 0 && t.confidence < .80)) break;
                lid = Math.min(lid, t.english);
                conf = Math.min(conf, t.confidence);
                int to = lo[j]+core.length();
                if (to-lo[i]>42) break;
                if (t.end-start>=180 && to-lo[i]>=2)
                    out.add(new Span(lo[i],to,start,t.end,track.raw.substring(lo[i],to),lid,conf,track.time.get(i).end,t.start));
                if (!word.equals(core)) break;
            }
        }
        return out;
    }
    private static double overlap(int a, int b, int c, int d) {
        return (double)(Math.min(b,d)-Math.max(a,c))/(Math.max(b,d)-Math.min(a,c));
    }
    private int votes(Span e, long sample, long now) {
        int count = 1;
        for (Sample prior : recent) {
            if (prior.number == sample || now-prior.at > 1400) continue;
            for (Span s : prior.words) {
                if (Math.abs(s.start-e.start)<=160 && Math.abs(s.end-e.end)<=160
                        && overlap(s.start,s.end,e.start,e.end)>=.55
                        && s.text.equalsIgnoreCase(e.text)) { count++; break; }
            }
        }
        return count;
    }

    // The decoder may supply only text and timestamps. With no scores, consider only
    // stable multiword/hyphenated terms with a matching consonant sequence, and ask
    // for confirmation. This is a veto, never a translation or a replacement table.
    private static String shape(String s) {
        StringBuilder out = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).replace("x","ks").replace('c','k').toCharArray()) {
            char k; switch(c) {
                case 'ب': case 'b': k='b'; break; case 'پ': case 'p': k='p'; break; case 'ت': case 'ط': case 't': k='t'; break;
                case 'ر': case 'r': k='r'; break; case 'ل': case 'l': k='l'; break; case 'م': case 'm': k='m'; break;
                case 'ن': case 'n': k='n'; break; case 'د': case 'd': k='d'; break; case 'ک': case 'ك': case 'k': k='k'; break;
                case 'س': case 'ص': case 'ث': case 's': k='s'; break; case 'ف': case 'f': k='f'; break; case 'گ': case 'g': k='g'; break;
                case 'ز': case 'ظ': case 'ذ': case 'ض': case 'z': k='z'; break; case 'ج': case 'j': k='j'; break;
                case 'ا': case 'آ': case 'ی': case 'ي': case 'و': case 'َ': case 'ِ': case 'ُ': case 'a': case 'e': case 'i': case 'o': case 'u': case 'y': case ' ': case '-': case '‌': k=0; break;
                default: k='?';
            }
            if (k=='?') return "";
            if (k!=0 && (out.length()==0 || out.charAt(out.length()-1)!=k)) out.append(k);
        }
        return out.toString();
    }
    private static boolean plausible(String base, String alt) {
        if (!(alt.contains(" ") || alt.contains("-"))) return false;
        String a = shape(alt);
        return a.length()>=4 && a.equals(shape(base));
    }
    private static boolean intersects(Choice a, Choice b) {
        return a.from < b.to && b.from < a.to;
    }
    private static boolean same(Choice a, Choice b) {
        return a.from==b.from && a.to==b.to && a.base.equals(b.base)
                && a.value.equals(b.value) && Math.abs(a.start-b.start)<=120
                && Math.abs(a.end-b.end)<=120;
    }
    private List<Choice> candidates(List<Span> fa, List<Span> en, Frame f, long now) {
        List<Choice> result = new ArrayList<>();
        for (Span e : en) {
            int hits = votes(e,f.newSample,now);
            boolean strong = e.language>=.94 && e.confidence>=.91;
            if (hits<2 && !f.last) continue;
            // Avoid guessing common words and arbitrary names from language ID alone.
            boolean acronym = e.text.matches("[A-Z]{2,5}");
            boolean namedTool = e.text.matches("[A-Z][a-z]{2,18} [A-Z]{2,5}");
            if (!namedTool && !acronym && Character.isUpperCase(e.text.charAt(0))) continue;
            Span best = null;
            double top = 0, runner = 0;
            for (Span a : fa) {
                if (Math.abs(a.start-e.start)>160 || Math.abs(a.end-e.end)>160) continue;
                if (e.start > a.firstEnd-.45*(a.firstEnd-a.start) || e.end < a.lastStart+.45*(a.end-a.lastStart)
                        || a.start > e.firstEnd-.45*(e.firstEnd-e.start) || a.end < e.lastStart+.45*(e.end-e.lastStart)) continue;
                double fit = overlap(a.start,a.end,e.start,e.end);
                if (fit>top) { runner=top; top=fit; best=a; }
                else runner=Math.max(runner,fit);
            }
            if (best==null || top<.55 || top-runner<.10) continue;
            boolean sound = plausible(best.text,e.text);
            // No named acronym list. Vowel-only letter sequences should not displace
            // a Persian consonant-bearing phrase, even with a confident alternate.
            boolean vowels = acronym && e.text.matches("[AEIOU]{2,5}");
            boolean vowelAnchor = vowels && best.text.matches("[اآیيو‌ ]{3,10}");
            if (vowels && !vowelAnchor) continue;
            if (namedTool) {
                String stem=shape(e.text.substring(0,e.text.indexOf(' ')));
                if (stem.length()<3 || !shape(best.text.split(" ")[0]).equals(stem)) continue;
            }
            boolean latinRun = e.text.contains(" ") || e.text.contains("-");
            // Final-only entries without numeric confidence need independent
            // phonetic corroboration, near exact alignment and a positive judge.
            boolean backed = f.last && top>=.70 && (sound || namedTool);
            if (hits<2 && !strong && !backed) continue;
            if (!(sound || ((vowelAnchor || namedTool) && (hits>=2 || backed)) || (acronym || latinRun) && e.language>=.88 && e.confidence>=.85))
                continue;
            // Unknown phonetic correspondence requires the judge even with scores.
            boolean local = strong && top>=.64 && (sound || vowelAnchor && e.language>=.97)
                    && (f.last || hits>=3);
            result.add(new Choice(best.lo,best.hi,best.start,best.end,best.text,e.text,local,top,hits));
        }
        result.sort(Comparator.comparing(Choice::local).reversed()
                .thenComparingInt(c -> -(c.to-c.from)).thenComparingDouble(c -> -c.fit));
        return result;
    }
    private boolean free(Choice c) {
        return held.size()<3 && held.stream().noneMatch(h -> intersects(c,h.c))
                && (held.stream().mapToInt(h->h.c.to-h.c.from).sum()+c.to-c.from)*4<=raw.length()*3;
    }
    private void render() {
        StringBuilder text = new StringBuilder(raw);
        held.sort(Comparator.comparingInt(h -> -h.c.from));
        for (Held h : held) text.replace(h.c.from,h.c.to,h.c.value);
        visible = text.toString();
    }
    private View view(String reason) { return new View(visible,pending,reason); }

    // Supply only the editable suffix. eligible must include editor identity, privacy,
    // model readiness, a shared capture origin and absence of user edits.
    public View update(Frame f, long now, boolean judgeIdle) {
        if (closed || sealed || !owner.matches(f.owner) || f.revision<=revision || now<clock
                || f.newSample<audio || f.newSample<0) return new View("",null,"ignored");
        if (!f.eligible || f.fa==null || f.fa.raw.length()>MAX_CHARS || f.fa.time.size()>LIMIT) {
            cancel(); return view("abandon-tail");
        }
        clock=now; revision=f.revision; audio=f.newSample; raw=f.fa.raw; pending=null;
        if (f.last) { sealed=true; stopDeadline=now+FINAL_MS; }
        List<Span> fa=spans(f.fa,false), en=spans(f.en,true);
        var pool=candidates(fa,en,f,now);
        if (!f.last && (recent.isEmpty() || recent.getLast().number!=audio)) {
            if (recent.size()==3) recent.removeFirst();
            recent.addLast(new Sample(audio,now,en));
        }
        // Only carry a decision on an unchanged anchor. Briefly bridge a missing
        // partial, never an explicit contradiction, a lock, or a missing final.
        var keep = new ArrayList<Held>();
        for (Held h : held) {
            Choice c=h.c;
            if (fa.stream().noneMatch(a -> a.lo==c.from && a.hi==c.to && a.text.equals(c.base)
                    && Math.abs(a.start-c.start)<=120 && Math.abs(a.end-c.end)<=120)) continue;
            if (pool.stream().anyMatch(k->same(k,c))) keep.add(new Held(c,now+450));
            else if (!sealed && now<h.until && f.en!=null && f.en.raw.isEmpty()) keep.add(h);
        }
        held.clear(); held.addAll(keep);
        for (Choice c : pool) if (c.local && free(c)) held.add(new Held(c,now+450));
        render();
        if (pool.isEmpty()) return view("no-safe-candidate");
        if (!judgeIdle || !sealed && now<nextAsk) return view("local-only");
        StringBuilder prompt = new StringBuilder("<start_of_turn>user\nKeep base. Select only clearly spoken English. "
                +"No translation. If unsure 0. Reply 0 or up to three comma-separated IDs.\nBase fa ")
                .append(raw).append('\n');
        var options = new ArrayList<Choice>();
        for (Choice c : pool) {
            if (c.local || !free(c)) continue;
            String line = (options.size()+1)+" "+c.base+" -> "+c.value+" ["+c.from+","+c.to+")\n";
            if (line.length()+prompt.length()>444) continue;
            options.add(c); prompt.append(line);
            if (options.size()==OPTIONS) break;
        }
        if (!options.isEmpty()) {
            nextAsk=now+800;
            pending=new Request(owner,revision,sealed?stopDeadline:now+LIVE_MS,
                    prompt.append("<end_of_turn>\n<start_of_turn>model\n").toString(),Collections.unmodifiableList(options));
        }
        return view(pending==null?"local-only":"judge");
    }

    // Only the exact outstanding ticket is valid. Validate all IDs before changing any text.
    public boolean answer(Request ticket, String reply, long now) {
        if (closed || ticket==null || ticket!=pending || now<clock) return false;
        clock=now; pending=null;
        if (now>=ticket.deadline || reply==null || reply.length()>16
                || !IDS.matcher(reply.trim()).matches()) return false;
        var chosen = new ArrayList<Choice>();
        int total = held.stream().mapToInt(h->h.c.to-h.c.from).sum();
        for (String id : reply.trim().split(",")) {
            int n = Integer.parseInt(id);
            if (n>ticket.choices.size()) return false;
            Choice c = ticket.choices.get(n-1);
            if (!free(c) || chosen.stream().anyMatch(k->intersects(k,c))) return false;
            chosen.add(c); total+=c.to-c.from;
        }
        if (held.size()+chosen.size()>3 || total*4>raw.length()*3) return false;
        chosen.forEach(c -> held.add(new Held(c,now+450)));
        render(); return true;
    }
    public String preview() { return visible; }
    // Invoke on reply or a single scheduled deadline. Host must recheck ownership
    // immediately before replacing the composing range, never append a second copy.
    public Optional<Commit> flush(Owner current, long expectedRevision, long now) {
        if (closed || !sealed || now<clock || expectedRevision!=revision
                || !owner.matches(current) || pending!=null && now<stopDeadline) return Optional.empty();
        Commit c = new Commit(owner,revision,visible);
        cancel();
        return Optional.of(c);
    }
    public void cancel() {
        closed=true; held.clear(); recent.clear(); pending=null; raw=""; visible="";
    }
}
