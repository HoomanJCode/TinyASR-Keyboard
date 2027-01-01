package io.github.hoomanjcode.tinyasrkeyboard;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/** Event-driven seams. One bounded PCM ring and one shared judge slot. */
public final class Pipes {
    private Pipes() {}
    public enum Status { OK, ENDED, OVERRUN, DETACHED }
    /** 16 kHz mono, 20 ms. Consumers receive owned scratch buffers. */
    public static final class Pcm {
        public static final int SAMPLES=320, SLOTS=16;
        private final short[][] ring=new short[SLOTS][SAMPLES];
        private final int[] lengths=new int[SLOTS];
        private final long[] offsets=new long[SLOTS];
        private final long[] next;
        private long head, samples;
        private boolean stopped;
        public Pcm(int lanes) {
            if (lanes<1 || lanes>3) throw new IllegalArgumentException();
            next=new long[lanes];
        }
        /** Capture thread only. Never wait for a decoder. A slow primary ends capture
         * explicitly so the owner can report the error and drain the accepted prefix. */
        public synchronized Status offer(short[] buffer,int length) {
            if (stopped) return Status.ENDED;
            if (length<=0 || length>SAMPLES || length>buffer.length) throw new IllegalArgumentException();
            if (head-next[0]>=SLOTS) { stop(); return Status.OVERRUN; }
            for (int k=1;k<next.length;k++) if (head-next[k]>=SLOTS) next[k]=-1;
            int i=(int)(head%SLOTS);
            System.arraycopy(buffer,0,ring[i],0,length);
            offsets[i]=samples; lengths[i]=length;
            samples+=length; head++;
            notifyAll(); return Status.OK;
        }
        public static final class Block {
            public final short[] data=new short[SAMPLES];
            public long firstSample;
            public int length;
        }
        /** One blocking decoder thread per lane. Call native push outside the monitor. */
        public synchronized Status take(int lane, Block b) throws InterruptedException {
            while (!stopped && next[lane]==head) wait();
            if (next[lane]<0) return Status.DETACHED;
            if (next[lane]==head) return Status.ENDED;
            int i=(int)(next[lane]++%SLOTS);
            b.firstSample=offsets[i]; b.length=lengths[i];
            System.arraycopy(ring[i],0,b.data,0,b.length);
            return Status.OK;
        }
        public synchronized void stop() { stopped=true; notifyAll(); }
        public synchronized void cancel() {
            stop();
            java.util.Arrays.fill(next,-1);
            for(short[] row:ring) java.util.Arrays.fill(row,(short)0);
        }
    }

    @FunctionalInterface public interface Judge {
        // Implement with cooperative native cancellation and the absolute deadline.
        String choose(String prompt, long deadline) throws Exception;
    }
    public static final class SingleFlight implements AutoCloseable {
        private final AtomicBoolean busy=new AtomicBoolean();
        private final ExecutorService worker=Executors.newSingleThreadExecutor();
        private volatile boolean closed;
        public boolean idle() { return !closed && !busy.get(); }
        /** Completion is marshalled to the owner. A late result cannot extend a deadline.
         * If the model ignores interrupts, keep the slot occupied rather than queue work. */
        public boolean offer(MixedTail.Request ticket, Judge model, Executor owner,
                             BiConsumer<MixedTail.Request,String> done) {
            Objects.requireNonNull(ticket);
            if (closed || !busy.compareAndSet(false,true)) return false;
            try {
                worker.execute(() -> {
                    String result=null;
                    try { if (!closed) result=model.choose(ticket.prompt(),ticket.deadline); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    catch (Exception failure) { /* no content in diagnostics */ }
                    finally { busy.set(false); }
                    String reply=result;
                    if (!closed) owner.execute(() -> { if (!closed) done.accept(ticket,reply); });
                });
                return true;
            } catch (RejectedExecutionException e) {
                busy.set(false); return false;
            }
        }
        public void close() { closed=true; worker.shutdownNow(); }
    }
}
