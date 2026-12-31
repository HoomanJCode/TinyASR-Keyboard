package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.IOException;

/** Native calls must stay on the owning decoder thread. UTF-8 bytes avoid JNI modified-UTF handling. */
final class NativeSpeech implements AutoCloseable {
    static { System.loadLibrary("tinyasr_keyboard"); }
    static native int version();
    static native byte[] decode(String model,String vad,String language,short[] pcm) throws IOException;
    private static native long loadModel(String model,String vad) throws IOException;
    private static native void freeModel(long handle);
    private static native long liveOpen(long model, String lang) throws IOException;
    private static native byte[] livePush(long handle, short[] samples, int count) throws IOException;
    private static native byte[] liveFinish(long handle) throws IOException;
    private static native void liveClose(long handle);
    private long handle;
    private boolean finished;
    /** Worker-confined, one pack at a time. Never cache session state or audio. */
    static final class Model implements AutoCloseable {
        private String path,gate;
        private long weights;
        void prepare(String model,String vad) throws IOException {
            if(weights!=0&&model.equals(path)&&vad.equals(gate))return;
            close();
            if(version()!=10)throw new IOException("Unexpected TinyASR engine version");
            weights=loadModel(model,vad);
            if(weights==0)throw new IOException("Cannot load speech pack");
            path=model;
            gate=vad;
        }
        private long session(String model,String vad,String language) throws IOException {
            prepare(model,vad);
            long stream=liveOpen(weights,language);
            if(stream==0)throw new IOException("Could not start TinyASR");
            return stream;
        }
        @Override public void close(){
            if(weights!=0)freeModel(weights);
            weights=0;
            path=gate=null;
        }
    }
    NativeSpeech(String model,String vad,String lang) throws IOException {
        // Standalone callers give up the cache reference. The session owns its own reference.
        try(Model temporary=new Model()){handle=temporary.session(model,vad,lang);}
    }
    NativeSpeech(Model cache,String model,String vad,String lang) throws IOException {
        handle=cache.session(model,vad,lang);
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
