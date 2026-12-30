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

    private final int type,field,options;
    TermuxInput(EditorInfo e){
        type=e.inputType;
        field=e.fieldId;
        options=e.imeOptions;
    }

    boolean matches(EditorInfo e){
        return eligible(e)&&e.inputType==type&&e.fieldId==field&&e.imeOptions==options;
    }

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
