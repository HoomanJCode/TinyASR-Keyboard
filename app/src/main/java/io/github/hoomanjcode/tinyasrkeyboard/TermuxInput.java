package io.github.hoomanjcode.tinyasrkeyboard;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;

/** A terminal can consume even a composing flush. It never owns a rich editor draft. */
final class TermuxInput {
    static final String PREFERENCE="termuxVoice";
    private static final int CHARACTER_MODE=InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            |InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;

    // TerminalView in Termux 0.118.x. Equality is deliberate: no text class or extra bits.
    static boolean terminal(EditorInfo e){
        return e!=null&&"com.termux".equals(e.packageName)&&
                (e.inputType==InputType.TYPE_NULL||
                 (e.inputType==CHARACTER_MODE&&(e.imeOptions&EditorInfo.IME_FLAG_NO_FULLSCREEN)!=0));
    }

    static boolean eligible(EditorInfo e){
        return terminal(e)&&(e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0
                &&!KeyboardLogic.password(e.inputType);
    }

    private static final int REVIEW_LIMIT=4096;
    private final int type,field,options;
    private final StringBuilder staged=new StringBuilder();
    private boolean reviewFull;
    TermuxInput(EditorInfo e){
        type=e.inputType;
        field=e.fieldId;
        options=e.imeOptions;
    }

    boolean matches(EditorInfo e){
        return eligible(e)&&e.inputType==type&&e.fieldId==field&&e.imeOptions==options;
    }

    // Hold whole finalized chunks in the IME. Only explicit Insert crosses into the terminal.
    boolean stage(String words){
        if(reviewFull)return false;
        String line=oneLine(words);
        if(line.isEmpty())return true;
        int separator=staged.length()==0?0:1;
        if(line.length()>REVIEW_LIMIT-staged.length()-separator){
            reviewFull=true;
            return false;
        }
        if(separator!=0)staged.append(' ');
        staged.append(line);
        return true;
    }
    boolean reviewFull(){return reviewFull;}
    String line(){return staged.toString();}

    // Show precisely this line for review. Never interpret escape sequences or shell syntax.
    static String oneLine(String words){
        StringBuilder line=new StringBuilder(words.length());
        boolean space=false;
        for(int i=0;i<words.length();){
            int cp=words.codePointAt(i);
            i+=Character.charCount(cp);
            int kind=Character.getType(cp);
            if(Character.isISOControl(cp)||Character.isSpaceChar(cp)||kind==Character.FORMAT||
                    kind==Character.SURROGATE||kind==Character.UNASSIGNED||kind==Character.PRIVATE_USE){
                space=line.length()>0;
                continue;
            }
            if(space)line.append(' ');
            space=false;
            line.appendCodePoint(cp);
        }
        return line.toString();
    }
}
