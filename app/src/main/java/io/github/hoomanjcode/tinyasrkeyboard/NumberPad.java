package io.github.hoomanjcode.tinyasrkeyboard;

import android.text.InputType;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Editor requests outrank the optional shortcut. PIN and phone keys always send ASCII. */
final class NumberPad {
    static final String SHORTCUT="numberPadShortcut";
    static boolean requested(int type){
        int kind=type&InputType.TYPE_MASK_CLASS;
        return kind==InputType.TYPE_CLASS_NUMBER||kind==InputType.TYPE_CLASS_PHONE||
                kind==InputType.TYPE_CLASS_DATETIME;
    }
    static String symbols(int type,Locale locale){
        if(KeyboardLogic.password(type))return "";
        int kind=type&InputType.TYPE_MASK_CLASS;
        if(kind==InputType.TYPE_CLASS_PHONE)return "*#+,;";
        if(kind==InputType.TYPE_CLASS_DATETIME){
            switch(type&InputType.TYPE_MASK_VARIATION){
                case InputType.TYPE_DATETIME_VARIATION_DATE:return "/-.";
                case InputType.TYPE_DATETIME_VARIATION_TIME:return ":";
                default:return "/:-. ";
            }
        }
        boolean free=kind!=InputType.TYPE_CLASS_NUMBER;
        String extra="";
        if(free||(type&InputType.TYPE_NUMBER_FLAG_DECIMAL)!=0){
            char separator=DecimalFormatSymbols.getInstance(locale).getDecimalSeparator();
            extra+=separator;
            if(separator!='.')extra+=".";
        }
        if(free||(type&InputType.TYPE_NUMBER_FLAG_SIGNED)!=0)extra+="-+";
        return extra;
    }
}
