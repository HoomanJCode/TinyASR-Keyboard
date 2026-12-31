package io.github.hoomanjcode.tinyasrkeyboard;

import android.os.Build;
import android.view.inputmethod.*;
import java.util.function.BooleanSupplier;

/** A short-lived snapshot, owned by a visible input view. Unsupported editors fail closed. */
final class LanguageEditor {
    private static final int LIMIT=192, GUARD=24;
    private final EditorInfo editor;
    private final InputConnection connection;
    private final int type,field,options;
    final int start,end;
    final String before,selected,after;

    private LanguageEditor(EditorInfo e,InputConnection c,CharSequence text,int a,int b,int offset){
        editor=e;connection=c;type=e.inputType;field=e.fieldId;options=e.imeOptions;
        start=offset+a;end=offset+b;
        before=text.subSequence(Math.max(a-LIMIT,0),a).toString();
        selected=text.subSequence(a,b).toString();
        after=text.subSequence(b,Math.min(text.length(),b+GUARD)).toString();
    }
    static LanguageEditor read(EditorInfo e,InputConnection c){
        if(e==null||c==null)return null;
        try{
            int a,b,offset;
            CharSequence text;
            if(Build.VERSION.SDK_INT>=31){
                SurroundingText s=c.getSurroundingText(LIMIT,GUARD,0);
                if(s==null)return null;
                text=s.getText();a=s.getSelectionStart();b=s.getSelectionEnd();offset=s.getOffset();
            }else{
                ExtractedTextRequest request=new ExtractedTextRequest();
                request.hintMaxChars=2*LIMIT+GUARD;
                ExtractedText s=c.getExtractedText(request,0);
                if(s==null||s.partialStartOffset>=0||s.startOffset!=0)return null;
                text=s.text;a=s.selectionStart;b=s.selectionEnd;offset=0;
            }
            if(text==null||offset<0||a<0||b<a||b>text.length()||b-a>LIMIT||offset>Integer.MAX_VALUE-b)return null;
            return new LanguageEditor(e,c,text,a,b,offset);
        }catch(RuntimeException ignored){return null;}
    }
    boolean matches(EditorInfo e,InputConnection c){
        if(e!=editor||c!=connection||e.inputType!=type||e.fieldId!=field||e.imeOptions!=options)return false;
        LanguageEditor now=read(e,c);
        return now!=null&&now.start==start&&now.end==end&&before.equals(now.before)
            &&selected.equals(now.selected)&&after.equals(now.after);
    }
    String prediction(){
        if(start!=end||!before.endsWith(" ")||(!after.isEmpty()&&Character.isLetterOrDigit(after.charAt(0))))return "";
        String str=before.substring(Math.max(0,before.length()-96)).trim();
        if(str.isEmpty()||!str.matches("(?s).*\\p{L}.*"))return "";
        return str;
    }
    String passage(){
        if(start!=end)return selected;
        // Never silently rewrite a truncated paragraph. Ask for an explicit selection.
        int line=before.lastIndexOf('\n');
        if(line<0&&before.length()!=start)return "";
        return before.substring(line+1);
    }
    /** The caller must revalidate the editor before and during the batch. */
    boolean replace(int from,int to,String replacement,BooleanSupplier owns){
        if(from<0||to<from||!owns.getAsBoolean())return false;
        boolean batch=false;
        try{
            batch=connection.beginBatchEdit();
            if(!owns.getAsBoolean()||!matches(editor,connection))return false;
            if(from!=start||to!=end){
                if(!connection.setSelection(from,to))return false;
                LanguageEditor check=read(editor,connection);
                if(check==null||check.start!=from||check.end!=to||!check.after.equals(after)||
                        !check.selected.equals((before+selected).substring(before.length()+selected.length()-(to-from))))return false;
            }
            return owns.getAsBoolean()&&connection.commitText(replacement,1);
        }catch(RuntimeException ignored){return false;}
        finally{if(batch)try{connection.endBatchEdit();}catch(RuntimeException ignored){}}
    }
}
