package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;

/** Shared palette and shapes for the two shortcuts and the secure dialog. */
final class NoteStyle {
    final boolean dark;
    final int surface,card,ink,quiet,accent,onAccent,stop,onStop;
    final Context context;
    NoteStyle(Context c,SharedPreferences prefs){
        context=c;
        int theme=prefs.getInt("theme",0);
        dark=theme==2||theme==0&&(c.getResources().getConfiguration().uiMode&
                Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        surface=dark?0xff1b1e24:theme==3?0xffdfedfc:0xffeef2f7;
        card=dark?0xff2b3038:Color.WHITE;
        ink=dark?0xfff0f3f9:0xff203041;
        quiet=dark?0xffbdc5d3:0xff526477;
        accent=dark?0xffa8d5ff:theme==3?0xff155eae:0xff305a7b;
        onAccent=dark?0xff103451:Color.WHITE;
        stop=dark?0xffffb8af:0xffa42d31;
        onStop=dark?0xff551618:Color.WHITE;
    }
    int dp(int value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    RippleDrawable button(int color){
        return new RippleDrawable(ColorStateList.valueOf(0x3383baf4),shape(color,32),null);
    }
    void orb(View view){
        GradientDrawable d=shape(surface,32);
        d.setShape(GradientDrawable.OVAL);d.setStroke(dp(2),accent);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),d,null));
    }
    Drawable icon(String symbol,int color,int size){
        Glyph glyph=new Glyph(context,symbol,color,size);
        int side=dp(size);
        glyph.layout(0,0,dp(32),dp(32));
        return new Drawable(){
            @Override public void draw(Canvas canvas){
                Rect box=getBounds();
                canvas.save();canvas.translate(box.exactCenterX()-dp(16),box.exactCenterY()-dp(16));
                glyph.draw(canvas);canvas.restore();
            }
            @Override public int getIntrinsicWidth(){return side;}
            @Override public int getIntrinsicHeight(){return side;}
            @Override public void setAlpha(int alpha){glyph.p.setAlpha(alpha);}
            @Override public void setColorFilter(ColorFilter filter){glyph.p.setColorFilter(filter);}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
}
