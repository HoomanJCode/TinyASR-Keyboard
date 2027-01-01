package io.github.hoomanjcode.tinyasrkeyboard;

/** Claim before starting any reader. Never queue a note behind a recording. */
final class CaptureOwner {
    static final CaptureOwner shared=new CaptureOwner();
    // LiveDictation also uses this separate lock until AudioRecord has physically closed.
    // Keep lease checks off that monitor so a tap never blocks the UI.
    final Object hardware=new Object();
    private Object current;
    synchronized boolean claim(Object token){
        if(current!=null||token==null)return false;
        current=token;
        return true;
    }
    synchronized boolean owns(Object token){return token!=null&&current==token;}
    synchronized void release(Object token){if(owns(token))current=null;}
}
