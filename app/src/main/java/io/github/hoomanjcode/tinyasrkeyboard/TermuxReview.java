package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A non-editable, scrollable view of the exact printable line awaiting confirmation. */
final class TermuxReview extends LinearLayout {
    private final TextView preview;
    private String line;

    TermuxReview(Context context,String text,int ink,int face,int secondary,int accent,
                 Runnable cancel,Runnable insert){
        super(context);
        line=text;
        setOrientation(VERTICAL);
        ScrollView scroll=new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackground(plate(face,10,3,3));
        preview=new TextView(context);
        preview.setTextColor(ink);
        preview.setTextSize(16);
        preview.setPadding(dp(12),dp(7),dp(12),dp(7));
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        preview.setTextAlignment(TEXT_ALIGNMENT_TEXT_START);
        preview.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        preview.setText(line);
        scroll.addView(preview,new ScrollView.LayoutParams(-1,-2));
        addView(scroll,new LayoutParams(-1,dp(64)));

        LinearLayout row=new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row,new LayoutParams(-1,dp(48)));
        Glyph close=new Glyph(context,"close",ink,22);
        close.setBackground(plate(secondary,18,7,7));
        control(close,"Discard Termux preview",cancel);
        row.addView(close,dp(48),dp(48));
        Button confirm=new Button(context);
        confirm.setAllCaps(false);
        confirm.setText("Insert");
        confirm.setTypeface(Typeface.DEFAULT_BOLD);
        confirm.setTextColor(0xff163348);
        confirm.setTextSize(15);
        confirm.setPadding(0,0,0,0);
        confirm.setBackground(plate(accent,20,4,5));
        control(confirm,"Insert one line into Termux without Enter",insert);
        row.addView(confirm,new LayoutParams(0,-1,2));
        TextView hint=new TextView(context);
        hint.setGravity(Gravity.CENTER);
        hint.setTextColor(ink);
        hint.setTextSize(14);
        hint.setText("Termux · No Enter");
        row.addView(hint,new LayoutParams(0,-1,3));
    }

    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private InsetDrawable plate(int color,int radius,int x,int y){
        GradientDrawable face=new GradientDrawable();
        face.setCornerRadius(dp(radius));
        face.setColor(KeyboardService.pressColors(color));
        return new InsetDrawable(face,dp(x),dp(y),dp(x),dp(y));
    }
    private void control(View v,String label,Runnable action){
        v.setContentDescription(label);
        v.setFocusable(true);
        v.setOnClickListener(key->{
            if(key.isAttachedToWindow()&&key.isShown()&&key.isEnabled()&&!line.isEmpty())action.run();
        });
    }
    String line(){return line;}
    void clear(){line="";preview.setText("");}
}
