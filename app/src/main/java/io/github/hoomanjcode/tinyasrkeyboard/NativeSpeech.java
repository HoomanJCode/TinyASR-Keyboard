package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.IOException;

/** Native calls must stay on the owning decoder thread. UTF-8 bytes avoid JNI modified-UTF handling. */
final class NativeSpeech implements AutoCloseable {
    static { System.loadLibrary("tinyasr_keyboard"); }
    static native int version();
    static native byte[] decode(String model,String vad,String language,short[] pcm) throws IOException;
    private static native long liveOpen(String model, String vad, String lang) throws IOException;
    private static native byte[] livePush(long handle, short[] samples, int count) throws IOException;
    private static native byte[] liveFinish(long handle) throws IOException;
    private static native void liveClose(long handle);
    private long handle;
    private boolean finished;
    NativeSpeech(String model, String vad, String lang) throws IOException {
        if (version() != 10) throw new IOException("Unexpected TinyASR engine version");
        handle = liveOpen(model, vad, lang);
        if (handle == 0) throw new IOException("Could not start TinyASR");
    }
    byte[] push(short[] samples, int count) throws IOException {
        if (handle == 0 || finished) throw new IOException("Speech stream is closed");
        return livePush(handle, samples, count);
    }
    byte[] finish() throws IOException {
        if (handle == 0 || finished) throw new IOException("Speech stream is closed");
        finished = true;
        return liveFinish(handle);
    }
    @Override public void close() {
        if (handle != 0) {liveClose(handle); handle = 0;}
    }
}
