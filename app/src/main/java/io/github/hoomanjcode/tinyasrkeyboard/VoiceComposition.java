package io.github.hoomanjcode.tinyasrkeyboard;

/** Pure Java ownership logic shared with fake-editor tests. All calls occur on the IME main thread. */
final class VoiceComposition {
    interface Editor { boolean compose(String value); boolean commit(String value); boolean finish(); }
    private final Editor editor;
    private final String leading;
    private boolean open=true, owned=false, supported=true;
    private String previous="";
    VoiceComposition(Editor editor, boolean needsSpace) {this.editor=editor; this.leading=needsSpace?" ":"";}
    boolean preview(String words) {
        if(!open || !supported || words.equals(previous)) return supported;
        if(words.isEmpty()&&!owned)return true;
        String next=words.isEmpty()?"":leading+words;
        if(!editor.compose(next)){supported=false;return false;}
        previous=words;owned=!next.isEmpty();return true;
    }
    boolean finish(String words) {
        if(!open)return false;open=false;
        if(words.isEmpty()){
            // Keep a useful draft in an editor if the decoder yielded no final segment.
            if(owned)editor.finish();
            return false;
        }
        // commitText replaces our composing span; editors which rejected composing get one insertion only.
        boolean inserted=editor.commit(leading+words);
        if(owned)editor.finish();
        return inserted;
    }
    void cancel(boolean discardDraft) {
        if(!open)return;open=false;
        if(owned){if(discardDraft)editor.compose("");editor.finish();}
    }
    static boolean mayWrite(int current,int capture,Object original,Object active,boolean shown,boolean restricted){return current==capture&&shown&&!restricted&&original!=null&&original==active;}
    boolean ownsSpan(){return open&&owned;}
}
