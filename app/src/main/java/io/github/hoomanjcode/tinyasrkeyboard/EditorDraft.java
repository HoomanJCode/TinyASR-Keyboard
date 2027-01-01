package io.github.hoomanjcode.tinyasrkeyboard;

import android.os.Build;
import android.text.*;
import android.text.style.UnderlineSpan;
import android.view.inputmethod.*;
import java.util.function.BooleanSupplier;

/** Main-thread, single-take guard. Never select/delete by length or retry an ambiguous write. */
final class EditorDraft {
    private static final int CONTEXT=32;
    private final InputConnection connection;
    private final BooleanSupplier current;
    private int anchor;
    private String left;
    private final String right;
    private final String initialLanguage;
    private String pending="";
    private boolean confirmed,closed,styled,applying;

    private static final class Window {
        final String before,after;
        final int cursor;
        boolean marked,foreign;
        Window(CharSequence text,int at,int offset,int length){
            cursor=offset+at;
            before=text.subSequence(Math.max(0,at-length-CONTEXT),at).toString();
            after=text.subSequence(at,Math.min(text.length(),at+CONTEXT)).toString();
            if(text instanceof Spanned){
                Spanned spans=(Spanned)text;
                for(Object span:spans.getSpans(0,text.length(),Object.class)){
                    if((spans.getSpanFlags(span)&Spanned.SPAN_COMPOSING)==0)continue;
                    if(length>0&&spans.getSpanStart(span)==at-length&&spans.getSpanEnd(span)==at)marked=true;
                    else foreign=true;
                }
            }
        }
    }
    private static Window read(InputConnection c,int length){
        if(Build.VERSION.SDK_INT>=31){
            SurroundingText s=c.getSurroundingText(length+CONTEXT,CONTEXT,InputConnection.GET_TEXT_WITH_STYLES);
            if(s!=null&&s.getOffset()>=0){
                if(s.getSelectionStart()!=s.getSelectionEnd())return null;
                return new Window(s.getText(),s.getSelectionEnd(),s.getOffset(),length);
            }
        }
        // Some older connections omit absolute offsets. Only retain the small window above.
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.hintMaxChars=length+2*CONTEXT;
        request.flags=InputConnection.GET_TEXT_WITH_STYLES;
        ExtractedText e=c.getExtractedText(request,0);
        if(e==null||e.text==null||e.startOffset<0||e.selectionStart!=e.selectionEnd||
                e.selectionEnd<0||e.selectionEnd>e.text.length())return null;
        return new Window(e.text,e.selectionEnd,e.startOffset,length);
    }
    static EditorDraft begin(InputConnection c,String language,BooleanSupplier current){
        try{
            Window w=read(c,0);
            if(w!=null&&!w.foreign)return new EditorDraft(c,w,language,current);
        }catch(RuntimeException ignored){ /* incomplete or disconnected editor */ }
        return null;
    }
    private EditorDraft(InputConnection c,Window window,String language,BooleanSupplier current){
        connection=c;this.current=current;
        anchor=window.cursor;left=window.before;right=window.after;
        initialLanguage=language;
    }
    boolean selection(int start,int end,int from,int to){
        if(closed||applying)return true;
        if(start==end&&end==anchor+pending.length()){
            if(pending.isEmpty()&&from<0&&to<0)return true;
            if(!pending.isEmpty()&&from==anchor&&to==end){
                confirmed=true;
                return true;
            }
        }
        // Selection notifications can lag behind several of our own writes.
        // Recheck the current editor before treating an older notification as a move.
        return guardedMatch();
    }

    private boolean guardedMatch(){
        try{return matches();}catch(RuntimeException disconnected){return false;}
    }
    boolean current(){return guardedMatch();}

    private boolean matches(){
        if(closed||!current.getAsBoolean())return false;
        Window w=read(connection,pending.length());
        if(w==null||w.foreign||(styled&&!w.marked))return false;
        styled=w.marked;
        return w.cursor>=0&&w.cursor==anchor+pending.length()&&w.before.equals(left+pending)&&
                w.after.equals(right)&&(pending.isEmpty()||w.marked||confirmed)&&current.getAsBoolean();
    }
    private static String tail(String s){
        return s.substring(Math.max(0,s.length()-CONTEXT));
    }
    private String insertion(String language,String words){
        if(words.isEmpty()||language.startsWith("zh")||language.startsWith("ja")||language.startsWith("yue")
                ||".,!?،؟؛。！？)]}".indexOf(words.charAt(0))>=0)return words;
        return KeyboardLogic.prefix(left,words);
    }
    boolean update(String words,boolean finish){
        return write(words,initialLanguage,finish,finish);
    }
    boolean preview(String words,String language){
        return write(words,language,false,false);
    }
    boolean commitChunk(String words,String language){
        return write(words,language,true,false);
    }
    private boolean write(String words,String language,boolean commit,boolean finish){
        if(closed||words.length()>8192)return false;
        String value=insertion(language,words);
        if(!commit&&value.equals(pending))return true;
        try{
            if(!matches())return false;
            applying=true;
            connection.beginBatchEdit();
            try{
                // A style-stripping connection needs its verified composition range restored.
                if(!pending.isEmpty()&&!styled&&!connection.setComposingRegion(anchor,anchor+pending.length()))
                    return false;
                if(!current.getAsBoolean()||closed)return false;
                if(commit){
                    if((!value.isEmpty()||!pending.isEmpty())&&!connection.commitText(value,1))
                        return false;
                    anchor+=value.length();
                    left=tail(left+value);
                    pending="";
                    styled=confirmed=false;
                }else{
                    confirmed=confirmed&&pending.length()==value.length();
                    pending=value;
                    SpannableString draft=new SpannableString(value);
                    if(!value.isEmpty())draft.setSpan(new UnderlineSpan(),0,value.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE|Spanned.SPAN_COMPOSING);
                    if(!connection.setComposingText(draft,1))return false;
                }
            }finally{connection.endBatchEdit();}
            // Some filters (including maxLength) return success and silently truncate text.
            if(commit&&!matches())return false;
            if(finish)closed=true;
            return true;
        }catch(RuntimeException ignored){return false;}
        finally{applying=false;}
    }
    // An interrupted live draft is already visible. Release styling only, never delete characters.
    void release(){
        if(closed||pending.isEmpty())return;
        closed=true;
        try{
            Window w=read(connection,pending.length());
            if(w!=null&&!w.foreign&&w.cursor==anchor+pending.length()&&w.before.equals(left+pending)
                    &&w.after.equals(right)&&(w.marked||confirmed))connection.finishComposingText();
        }catch(RuntimeException ignored){}
    }
}
