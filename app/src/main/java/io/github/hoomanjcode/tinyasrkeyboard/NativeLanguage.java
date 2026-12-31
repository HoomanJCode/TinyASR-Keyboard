package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single decoder worker. The UI can signal cancellation but never frees a live handle. */
final class NativeLanguage implements AutoCloseable {
    private static final class Loader {
        static { System.loadLibrary("tiny_language"); }
        static void ensure() {}
    }
    private static native long create();
    private static native void stop(long ptr);
    private static native void reset(long ptr);
    private static native void destroy(long ptr);
    enum Mode { WRITING, NEXT_WORD, PREFIX, CONTINUE, TRANSLATE }
    private static native byte[] runMode(long ptr,String model,byte[] prompt,int mode);
    private long ptr;
    private String path;

    synchronized void cancel(){if(ptr!=0)stop(ptr);}
    @Override public void close(){
        long old;
        synchronized(this){
            old=ptr;
            path=null;
            ptr=0;
        }
        // Unmapping hundreds of MB must never hold the UI cancellation lock.
        if(old!=0)destroy(old);
    }
    String infer(String file,String prompt,boolean words,AtomicBoolean cancelled){
        return infer(file,prompt,words?Mode.NEXT_WORD:Mode.WRITING,cancelled);
    }
    String infer(String file,String prompt,Mode mode,AtomicBoolean cancelled){
        Loader.ensure();
        if(cancelled.get())return "";
        if(!file.equals(path)){
            close();
            long fresh=create();
            if(fresh==0)return "";
            synchronized(this){ptr=fresh;path=file;}
        }
        synchronized(this){
            if(cancelled.get())return "";
            reset(ptr);
        }
        byte[] answer=runMode(ptr,file,prompt.getBytes(StandardCharsets.UTF_8),mode.ordinal());
        return answer==null||cancelled.get()?"":new String(answer,StandardCharsets.UTF_8);
    }
}
