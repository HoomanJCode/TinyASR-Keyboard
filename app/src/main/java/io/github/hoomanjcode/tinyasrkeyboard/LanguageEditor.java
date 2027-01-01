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
    /** Learning never falls back to the editor's potentially unbounded extracted text. */
    static LanguageEditor forCorrection(EditorInfo e, InputConnection c) {
        if (Build.VERSION.SDK_INT < 31 || c == null || e == null) return null;
        try {
            SurroundingText result = c.getSurroundingText(48, 40, InputConnection.GET_TEXT_WITH_STYLES);
            if (result == null) return null;
            CharSequence text = result.getText();
            int start = result.getSelectionStart(), end = result.getSelectionEnd();
            if (text == null || start > 48 || end < start || end > text.length() ||
                    end - start > 24 || text.length() - end > 40) return null;
            return checked(e, c, text, start, end, result.getOffset());
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    boolean ownedBy(LanguageEditor other) {
        return sameField(other.editor, other.connection);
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
    /** A correction must belong to a whole prose token, away from URL and identifier separators. */
    String correctionWord(boolean afterPeriod) {
        if (start != end || (!after.isEmpty() && !Character.isWhitespace(after.codePointAt(0))))
            return "";
        int wordEnd = before.length();
        if (afterPeriod) {
            if (!before.endsWith(".")) return "";
            wordEnd--;
        }
        int wordStart = wordEnd;
        while (wordStart > 0 && wordCharacter(before.codePointBefore(wordStart)))
            wordStart -= Character.charCount(before.codePointBefore(wordStart));
        if (wordStart == wordEnd) return "";
        if (wordStart == 0 ? start != before.length()
                : !Character.isWhitespace(before.codePointBefore(wordStart))) return "";
        String word = before.substring(wordStart, wordEnd);
        return word.length() <= 24 && word.codePoints().allMatch(Character::isLetter) ? word : "";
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
        if(start!=end||(before.isEmpty()||" .,،!?؟؛;。".indexOf(before.charAt(before.length()-1))<0)||(!after.isEmpty()&&Character.isLetterOrDigit(after.charAt(0))))return "";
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
    boolean restoreBoundary(String word,BooleanSupplier owns){
        if(start!=end||word.isEmpty()||!before.endsWith(word))return false;
        try{
            if(!owns.getAsBoolean())return false;
            LanguageEditor now=read(editor,connection);
            if(equivalent(now))return owns.getAsBoolean();
            // Only collapse a verified selection we just made. No destructive retry.
            if(now==null||now.start!=start-word.length()||now.end!=end||
                    !now.selected.equals(word)||!now.after.equals(after)||
                    !now.before.endsWith(before.substring(0,before.length()-word.length())))return false;
            return owns.getAsBoolean() && connection.setSelection(start,start) &&
                    owns.getAsBoolean() && matches(editor,connection) && owns.getAsBoolean();
        }catch(RuntimeException disconnected){return false;}
    }
    private boolean hasReplacementSelection(LanguageEditor current,int from,int to){
        if(current==null||current.start!=from||current.end!=to||!current.after.equals(after))return false;
        int prefixLength=before.length()-(start-from);
        String prefix=before.substring(0,prefixLength);
        return current.selected.equals(before.substring(prefixLength)+selected)
                && (before.length()==LIMIT?current.before.endsWith(prefix):current.before.equals(prefix));
    }

    /** Revalidate and restore a nonempty selection if a bounded edit is rejected. */
    boolean replace(int from,int to,String replacement,BooleanSupplier owns){
        if(from<0||from>start||to!=end||start-from>before.length()||!owns.getAsBoolean())return false;
        boolean batch=false, moved=false, committed=false;
        try{
            batch=connection.beginBatchEdit();
            if(!owns.getAsBoolean()||!matches(editor,connection))return false;
            if(from!=start){
                moved=true;
                if(!connection.setSelection(from,to)||!owns.getAsBoolean()
                        ||!hasReplacementSelection(read(editor,connection),from,to))return false;
            }
            committed=owns.getAsBoolean()&&connection.commitText(replacement,1);
            return committed;
        }catch(RuntimeException ignored){return false;}
        finally{
            if(moved&&!committed)try{
                if(owns.getAsBoolean()&&hasReplacementSelection(read(editor,connection),from,to))
                    connection.setSelection(start,end);
            }catch(RuntimeException ignored){}
            if(batch)try{connection.endBatchEdit();}catch(RuntimeException ignored){}
        }
    }
}
