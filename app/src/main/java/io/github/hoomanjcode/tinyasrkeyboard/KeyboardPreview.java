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
    private boolean dark,borders,blue;
    private String demonstrationLanguage;
    private KeyboardDesign.Geometry geometry;
    private KeyboardDesign.Style style;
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
                new LetterRow(getContext(),pattern,dp(geometry.letterGutter()),dark,borders,blue,geometry,style);
        row.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setBaselineAligned(false);
        addView(row);
        return row;
    }
    private void cell(LinearLayout row,View v,KeyFace face,float weight,int h){
        face.apply(v,dark,borders,blue,geometry,style,0,0);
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
        cell(row,new Glyph(getContext(),shape,enter?style.accentInk(dark,blue?0xffffffff:0xff163348):ink,18),
                enter?KeyFace.ENTER:KeyFace.MODIFIER,weight,height);
    }
    void demonstrateLanguage(String language){
        demonstrationLanguage=language;
        refresh();
    }

    void refresh(){
        removeAllViews();
        int theme=prefs.getInt("theme",0);
        dark=theme==2||(theme==0&&(getResources().getConfiguration().uiMode&
                Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        blue=theme==BlueKeyboardTheme.ID;
        style=KeyboardDesign.style(prefs);
        KeyboardDesign.Geometry typingGeometry=KeyboardDesign.geometry(prefs);
        geometry=typingGeometry;
        ink=style.ink(dark,blue?BlueKeyboardTheme.INK:dark?0xffedf2fa:0xff21313e);
        borders=prefs.getBoolean("keyBorders",false);
        int baseHeight=prefs.getInt("height",48);
        int requested=geometry.height(baseHeight,false);
        height=Math.round(requested*.76f);
        int inset=6+geometry.side-KeyboardDesign.Geometry.ORIGINAL.side;
        setPadding(dp(inset),dp(6),dp(inset),dp(6));
        boolean numbers=prefs.getBoolean("numberRow",false);
        boolean shortcut=prefs.getBoolean(NumberPad.SHORTCUT,true);
        List<String> choices=TypingLayouts.sanitize(prefs.getString("typingLayouts","en,fa"));
        String active=prefs.getString("typingActive",prefs.getBoolean("persianText",false)?"fa":"en");
        TypingLayouts layout=TypingLayouts.by(demonstrationLanguage!=null?demonstrationLanguage:
                choices.contains(active)?active:choices.get(0));
        boolean en=layout.id.equals("en"),fa=layout.id.equals("fa");
        String digits=layout.arabicScript()?"۱۲۳۴۵۶۷۸۹۰":"1234567890";
        GradientDrawable board=new GradientDrawable();
        board.setCornerRadius(dp(16));
        board.setColor(style.board(dark,blue?BlueKeyboardTheme.BOARD:dark?0xff232832:0xffdae4ee));
        setBackground(board);
        if(numbers){
            LinearLayout line=row(LetterRow.Pattern.EVEN);
            for(char digit:digits.toCharArray())label(line,""+digit,null,KeyFace.LETTER,1,height-6);
        }
        for(int i=0;i<layout.rows.length;i++){
            LetterRow.Pattern pattern=en&&i==1?LetterRow.Pattern.HOME:
                    en&&i==2?LetterRow.Pattern.SHIFT:LetterRow.Pattern.EVEN;
            LinearLayout line=row(en||fa?pattern:null);
            if(i==2&&!fa&&!layout.id.equals("he"))icon(line,"shift",1.5f);
            for(int j=0;j<layout.rows[i].length;j++){
                String hint=!numbers&&(en||fa)&&i==0?(j<10?digits.substring(j,j+1):""):null;
                label(line,layout.rows[i][j],hint,KeyFace.LETTER,1,height);
            }
            if(i==2)icon(line,"back",fa?1:1.5f);
        }
        LinearLayout bottom=row(null);
        label(bottom,"?123",null,KeyFace.MODIFIER,1.5f,height);
        label(bottom,layout.arabicScript()?"،":",",null,KeyFace.LETTER,.9f,height);
        icon(bottom,"globe",1);
        label(bottom,layout.label.split(" · ")[0],null,KeyFace.SPACE,prefs.getBoolean("quickSwitch",true)?2.84f:4.2f,height);
        if(prefs.getBoolean("quickSwitch",true))icon(bottom,"wave",1.36f);
        label(bottom,".",null,KeyFace.LETTER,.9f,height);
        icon(bottom,"enter",1.5f);
        // Apply typing geometry only to the manual rows. The voice pad retains its own size.
        geometry=KeyboardDesign.Geometry.ORIGINAL;
        height=Math.round(48*.76f);
        String previewDescription=demonstrationLanguage==null&&typingGeometry==KeyboardDesign.Geometry.ORIGINAL
                &&style==KeyboardDesign.Style.CLASSIC?"":", "+typingGeometry.label+" layout, "+style.label+" keys";
        LinearLayout line=row(null);
        line.setPadding(0,dp(9),0,0);
        line.setLayoutDirection(prefs.getBoolean("mirrorVoice",false)?LAYOUT_DIRECTION_RTL:LAYOUT_DIRECTION_LTR);
        if(blue){
            icon(line,"left",BlueKeyboardTheme.LEFT);
            icon(line,"right",BlueKeyboardTheme.RIGHT);
            icon(line,"back",BlueKeyboardTheme.ENTER);
            LinearLayout buttons=row(null);
            buttons.setLayoutDirection(line.getLayoutDirection());
            boolean quick=prefs.getBoolean("quickSwitch",true);
            if(shortcut)label(buttons,"123",null,KeyFace.MODIFIER,BlueKeyboardTheme.NUMBER,height);
            label(buttons,layout.arabicScript()?"،":",",null,KeyFace.LETTER,BlueKeyboardTheme.COMMA,height);
            float space=BlueKeyboardTheme.SPACE+(shortcut?0:BlueKeyboardTheme.NUMBER)
                    +(quick?0:BlueKeyboardTheme.SWITCH);
            label(buttons,"Space",null,KeyFace.SPACE,space,height);
            if(quick)icon(buttons,"keyboard",BlueKeyboardTheme.SWITCH);
            label(buttons,".",null,KeyFace.LETTER,BlueKeyboardTheme.PERIOD,height);
            icon(buttons,"enter",BlueKeyboardTheme.ENTER);
            setContentDescription("Keyboard preview, "+layout.label+", blue, "+requested
                    +" dp, borders "+(borders?"on":"off")+previewDescription);
            return;
        }
        if(shortcut)label(line,"123",null,KeyFace.MODIFIER,1,height);
        icon(line,"left",shortcut?1:2);
        icon(line,"compose",2.7f);
        icon(line,"right",1);
        icon(line,"back",1);
        LinearLayout aux=row(null);
        aux.setLayoutDirection(line.getLayoutDirection());
        boolean quick=prefs.getBoolean("quickSwitch",true);
        label(aux,layout.arabicScript()?"،":",",null,KeyFace.MODIFIER,quick?1:2,height);
        if(quick)icon(aux,"keyboard",1);
        label(aux,"Space",null,KeyFace.LETTER,2.7f,height);
        label(aux,".",null,KeyFace.MODIFIER,1,height);
        icon(aux,"enter",1);
        setContentDescription("Keyboard preview, "+layout.label+", "+(dark?"dark":"light")+
                ", "+requested+" dp, borders "+(borders?"on":"off")+
                ", quick switch "+(quick?"on":"off")+", number row "+(numbers?"on":"off")+", number pad shortcut "+(shortcut?"on":"off")+previewDescription);
    }
}
