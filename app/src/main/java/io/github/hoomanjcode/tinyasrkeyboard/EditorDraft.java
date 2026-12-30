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
    private final int anchor;
    private final String left,right;
    private final boolean separate;
    private String pending="";
    private boolean confirmed,closed,styled;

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
        separate=!(language.startsWith("zh")||language.startsWith("ja")||language.startsWith("yue"));
    }
    boolean selection(int start,int end,int from,int to){
        if(closed)return true;
        if(pending.isEmpty())return start==end&&end==anchor&&from<0&&to<0;
        confirmed=from==anchor&&to==anchor+pending.length();
        if(!confirmed)closed=true; // A new composition belongs to the editor.
        return confirmed&&start==end&&end==to;
    }
    private boolean matches(){
        if(closed||!current.getAsBoolean())return false;
        Window w=read(connection,pending.length());
        if(w==null||w.foreign||(styled&&!w.marked)){closed=true;return false;}
        styled=w.marked;
        return w.cursor>=0&&w.cursor==anchor+pending.length()&&w.before.equals(left+pending)&&
                w.after.equals(right)&&(pending.isEmpty()||w.marked||confirmed)&&current.getAsBoolean();
    }
    boolean update(String words,boolean finish){
        if(closed)return false;
        String value=separate?KeyboardLogic.prefix(left,words):words;
        if(!finish&&(value.isEmpty()||value.equals(pending)))return true;
        try{
            if(!matches())return false;
            connection.beginBatchEdit();
            try{
                // End any unreported pre-existing composition without changing its characters.
                // Reassert only our verified range for editors that strip styles in transit.
                if(pending.isEmpty()){
                    if(!connection.finishComposingText())return false;
                }else if(!styled&&!connection.setComposingRegion(anchor,anchor+pending.length()))return false;
                if(!current.getAsBoolean()||closed)return false;
                if(finish){
                    closed=true;
                    return connection.commitText(value,1);
                }
                confirmed=confirmed&&pending.length()==value.length();
                pending=value;
                SpannableString draft=new SpannableString(value);
                draft.setSpan(new UnderlineSpan(),0,value.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE|Spanned.SPAN_COMPOSING);
                return connection.setComposingText(draft,1);
            }finally{connection.endBatchEdit();}
        }catch(RuntimeException ignored){return false;}
    }
    // An interrupted live draft is already visible. Release styling only, never delete characters.
    void release(){
        if(closed||pending.isEmpty())return;
        closed=true;
        try{connection.finishComposingText();}catch(RuntimeException ignored){}
    }
}
