package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** A display-only sample of the active letters and voice controls. No IME or editor. */
final class KeyboardPreview extends LinearLayout {
    private final SharedPreferences prefs;
    private boolean dark,borders;
    private int height,ink;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}

    KeyboardPreview(Context context,SharedPreferences prefs){
        super(context);
        this.prefs=prefs;
        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setPadding(dp(6),dp(6),dp(6),dp(6));
        refresh();
    }
    private LinearLayout row(LetterRow.Pattern pattern){
        LinearLayout row=pattern==null?new LinearLayout(getContext()):
                new LetterRow(getContext(),pattern,dp(3),dark,borders);
        row.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setBaselineAligned(false);
        addView(row);
        return row;
    }
    private void cell(LinearLayout row,View v,KeyFace face,float weight,int h){
        face.apply(v,dark,borders);
        row.addView(v,new LayoutParams(0,dp(h),weight));
        v.setOnTouchListener(null);
        v.setClickable(false);
        v.setFocusable(false);
    }
    private void label(LinearLayout row,String value,String hint,KeyFace face,float weight,int h){
        TextView text=hint==null?new TextView(getContext()):new KeyFace.Numbered(getContext(),hint,dark);
        text.setText(value);
        text.setGravity(Gravity.CENTER);
        text.setIncludeFontPadding(false);
        text.setTextColor(ink);
        text.setMaxLines(1);
        text.setAutoSizeTextTypeUniformWithConfiguration(8,value.length()>1?12:17,1,
                android.util.TypedValue.COMPLEX_UNIT_DIP);
        cell(row,text,face,weight,h);
    }
    private void icon(LinearLayout row,String shape,float weight){
        boolean enter=shape.equals("enter");
        cell(row,new Glyph(getContext(),shape,enter?0xff163348:ink,18),
                enter?KeyFace.ENTER:KeyFace.MODIFIER,weight,height);
    }
    void refresh(){
        removeAllViews();
        int theme=prefs.getInt("theme",0);
        dark=theme==2||(theme==0&&(getResources().getConfiguration().uiMode&
                Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        ink=dark?0xffedf2fa:0xff21313e;
        borders=prefs.getBoolean("keyBorders",false);
        int requested=prefs.getInt("height",48);
        height=Math.round(requested*.76f);
        boolean numbers=prefs.getBoolean("numberRow",false);
        boolean shortcut=prefs.getBoolean(NumberPad.SHORTCUT,true);
        List<String> choices=TypingLayouts.sanitize(prefs.getString("typingLayouts","en,fa"));
        String active=prefs.getString("typingActive",prefs.getBoolean("persianText",false)?"fa":"en");
        TypingLayouts layout=TypingLayouts.by(choices.contains(active)?active:choices.get(0));
        boolean en=layout.id.equals("en"),fa=layout.id.equals("fa");
        String digits=layout.rtl?"۱۲۳۴۵۶۷۸۹۰":"1234567890";
        GradientDrawable board=new GradientDrawable();
        board.setCornerRadius(dp(16));
        board.setColor(dark?0xff232832:0xffdae4ee);
        setBackground(board);
        if(numbers){
            LinearLayout line=row(LetterRow.Pattern.EVEN);
            for(char digit:digits.toCharArray())label(line,""+digit,null,KeyFace.LETTER,1,height-6);
        }
        for(int i=0;i<layout.rows.length;i++){
            LetterRow.Pattern pattern=en&&i==1?LetterRow.Pattern.HOME:
                    en&&i==2?LetterRow.Pattern.SHIFT:LetterRow.Pattern.EVEN;
            LinearLayout line=row(en||fa?pattern:null);
            if(i==2&&!fa)icon(line,"shift",1.5f);
            for(int j=0;j<layout.rows[i].length;j++){
                String hint=!numbers&&(en||fa)&&i==0?(j<10?digits.substring(j,j+1):""):null;
                label(line,layout.rows[i][j],hint,KeyFace.LETTER,1,height);
            }
            if(i==2)icon(line,"back",fa?1:1.5f);
        }
        LinearLayout bottom=row(null);
        label(bottom,"?123",null,KeyFace.MODIFIER,1.5f,height);
        label(bottom,layout.rtl?"،":",",null,KeyFace.LETTER,.9f,height);
        icon(bottom,"globe",1);
        label(bottom,layout.label.split(" · ")[0],null,KeyFace.SPACE,2.84f,height);
        icon(bottom,"wave",1.36f);
        label(bottom,".",null,KeyFace.LETTER,.9f,height);
        icon(bottom,"enter",1.5f);
        // Keep the voice pad distinct from the typing layout.
        LinearLayout line=row(null);
        line.setPadding(0,dp(9),0,0);
        line.setLayoutDirection(prefs.getBoolean("mirrorVoice",false)?LAYOUT_DIRECTION_RTL:LAYOUT_DIRECTION_LTR);
        label(line,"Space",null,KeyFace.SPACE,1.25f,height);
        label(line,layout.rtl?"،":",",null,KeyFace.MODIFIER,1,height);
        label(line,".",null,KeyFace.MODIFIER,1,height);
        icon(line,"back",1);
        if(shortcut)label(line,"123",null,KeyFace.MODIFIER,1,height);
        icon(line,"keyboard",1);
        icon(line,"enter",1);
        setContentDescription("Keyboard preview, "+layout.label+", "+(dark?"dark":"light")+
                ", "+requested+" dp, borders "+(borders?"on":"off")+
                ", opens on "+(prefs.getBoolean("openTyping",false)?"Keyboard":"Voice")+", number row "+(numbers?"on":"off")+", number pad shortcut "+(shortcut?"on":"off"));
    }
}
