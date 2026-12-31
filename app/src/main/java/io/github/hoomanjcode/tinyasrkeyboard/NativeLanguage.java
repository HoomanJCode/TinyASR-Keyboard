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
    private static native byte[] run(long ptr,String model,byte[] prompt,boolean words);
    private long ptr;
    private String path;

    synchronized void cancel(){if(ptr!=0)stop(ptr);}
    @Override public synchronized void close(){
        if(ptr!=0)destroy(ptr);
        path=null;
        ptr=0;
    }
    String infer(String file,String prompt,boolean words,AtomicBoolean cancelled){
        Loader.ensure();
        synchronized(this){
            if(cancelled.get())return "";
            if(!file.equals(path)){
                close();
                ptr=create();
                if(ptr==0)return "";
                path=file;
            }
            reset(ptr);
        }
        byte[] answer=run(ptr,file,prompt.getBytes(StandardCharsets.UTF_8),words);
        return answer==null||cancelled.get()?"":new String(answer,StandardCharsets.UTF_8);
    }
}
