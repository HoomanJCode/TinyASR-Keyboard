package io.github.hoomanjcode.tinyasrkeyboard;

import android.os.Build;
import android.text.Spanned;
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
                SurroundingText s=c.getSurroundingText(LIMIT,GUARD,InputConnection.GET_TEXT_WITH_STYLES);
                if(s==null||s.getOffset()<0)return extracted(e,c);
                text=s.getText();a=s.getSelectionStart();b=s.getSelectionEnd();offset=s.getOffset();
            }else return extracted(e,c);
            return checked(e,c,text,a,b,offset);
        }catch(RuntimeException ignored){return null;}
    }
    private static LanguageEditor extracted(EditorInfo e,InputConnection c){
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.flags=InputConnection.GET_TEXT_WITH_STYLES;
        request.hintMaxChars=2*LIMIT+GUARD;
        ExtractedText s=c.getExtractedText(request,0);
        if(s==null||s.partialStartOffset>=0||s.startOffset!=0)return null;
        return checked(e,c,s.text,s.selectionStart,s.selectionEnd,0);
    }
    private static LanguageEditor checked(EditorInfo e,InputConnection c,CharSequence text,int a,int b,int offset){
        if(text==null||offset<0||a<0||b<a||b>text.length()||b-a>LIMIT||offset>Integer.MAX_VALUE-b)return null;
        if(text instanceof Spanned){
            Spanned spans=(Spanned)text;
            for(Object span:spans.getSpans(Math.max(0,a-LIMIT),Math.min(text.length(),b+GUARD),Object.class))
                if((spans.getSpanFlags(span)&Spanned.SPAN_COMPOSING)!=0)return null;
        }
        return new LanguageEditor(e,c,text,a,b,offset);
    }
    boolean sameField(EditorInfo e,InputConnection c){
        return e==editor&&c==connection&&e.inputType==type&&e.fieldId==field&&e.imeOptions==options;
    }
    boolean matches(EditorInfo e,InputConnection c){
        if(!sameField(e,c))return false;
        LanguageEditor now=read(e,c);
        return equivalent(now);
    }
    boolean equivalent(LanguageEditor now){
        return now!=null&&sameField(now.editor,now.connection)&&now.start==start&&now.end==end&&before.equals(now.before)
            &&selected.equals(now.selected)&&after.equals(now.after);
    }
    String currentWord(){
        if(start!=end||(!after.isEmpty()&&wordCharacter(after.codePointAt(0))))return "";
        int index=before.length();
        while(index>0){
            int cp=before.codePointBefore(index);
            if(!wordCharacter(cp))break;
            index-=Character.charCount(cp);
        }
        if(index==0&&start!=before.length())return "";
        String word=before.substring(index);
        if(word.isEmpty()||!Character.isLetter(word.codePointAt(0)))return "";
        return word.length()<=30?word:"";
    }
    private static boolean wordCharacter(int cp){
        return Character.isLetterOrDigit(cp)||Character.getType(cp)==Character.NON_SPACING_MARK||
            Character.getType(cp)==Character.COMBINING_SPACING_MARK||cp==0x200c||cp=='\''||cp=='’';
    }
    boolean endsInsideWord(){return !after.isEmpty()&&wordCharacter(after.codePointAt(0));}
    String prefixPrompt(){
        if(currentWord().isEmpty())return "";
        return predictionTail();
    }
    boolean followsEdit(LanguageEditor original,String removed,String added){
        if(!original.sameField(editor,connection)||start!=end||
                start!=original.start-removed.length()+added.length()||!after.equals(original.after))return false;
        if(!original.before.endsWith(removed))return false;
        String expected=original.before.substring(0,original.before.length()-removed.length())+added;
        String suffix=expected.substring(Math.max(0,expected.length()-LIMIT));
        return original.before.length()<LIMIT?before.equals(suffix):before.endsWith(suffix);
    }
    String prediction(){
        if(start!=end||!before.endsWith(" ")||(!after.isEmpty()&&Character.isLetterOrDigit(after.charAt(0))))return "";
        String str=predictionTail();
        if(str.isEmpty()||!str.matches("(?s).*\\p{L}.*"))return "";
        return str;
    }
    private String predictionTail(){
        int index=Math.max(0,before.length()-96);
        if(index>0&&wordCharacter(before.codePointBefore(index))){
            // Avoid beginning inside a truncated word or a UTF-16 surrogate pair.
            if(Character.isLowSurrogate(before.charAt(index)))index++;
            while(index<before.length()&&wordCharacter(before.codePointAt(index)))
                index+=Character.charCount(before.codePointAt(index));
        }
        if(index<before.length()&&Character.isLowSurrogate(before.charAt(index)))index++;
        return before.substring(index).trim();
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
                if(!connection.setSelection(from,to)||!owns.getAsBoolean())return false;
                LanguageEditor check=read(editor,connection);
                if(check==null||check.start!=from||check.end!=to||!check.after.equals(after)||
                        !check.selected.equals((before+selected).substring(before.length()+selected.length()-(to-from))))return false;
            }
            return owns.getAsBoolean()&&connection.commitText(replacement,1);
        }catch(RuntimeException ignored){return false;}
        finally{if(batch)try{connection.endBatchEdit();}catch(RuntimeException ignored){}}
    }
}
