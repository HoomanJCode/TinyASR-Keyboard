package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.widget.TextView;

/** Shared by the manual key layer and the non-interactive Theme sample. */
enum KeyFace {
    LETTER(10,0xffffffff,0xff393f49),
    MODIFIER(11,0xffd2dfed,0xff485364),
    SPACE(14,0xffd2dfed,0xff485364),
    ENTER(12,0xffb4d8fa,0xffa8d5ff);

    private final int radius,lightFill,darkFill;
    KeyFace(int radius,int lightFill,int darkFill){
        this.radius=radius;
        this.lightFill=lightFill;
        this.darkFill=darkFill;
    }

    void apply(View key,boolean dark,boolean borders){
        apply(key,dark,borders,false,0,0);
    }

    void apply(View key,boolean dark,boolean borders,boolean blue){
        apply(key,dark,borders,blue,0,0);
    }
    void apply(View key,boolean dark,boolean borders,boolean blue,int left,int right){
        apply(key,dark,borders,blue,KeyboardDesign.Geometry.ORIGINAL,KeyboardDesign.Style.CLASSIC,left,right);
    }
    void apply(View key,boolean dark,boolean borders,boolean blue,KeyboardDesign.Geometry geometry,
               KeyboardDesign.Style style,int left,int right){
        float d=key.getResources().getDisplayMetrics().density;
        GradientDrawable face=new GradientDrawable();
        face.setCornerRadius(style.radius(blue?BlueKeyboardTheme.RADIUS:radius)*d);
        int fill=blue?(this==ENTER?BlueKeyboardTheme.ACCENT:BlueKeyboardTheme.KEY):dark?darkFill:lightFill;
        fill=this==ENTER?style.accent(dark,fill):this==LETTER?style.key(dark,fill):style.modifier(dark,fill);
        face.setColor(KeyboardService.pressColors(fill));
        if(borders||style.forceBorder()){
            int stroke=blue?(this==ENTER?BlueKeyboardTheme.ACCENT:BlueKeyboardTheme.LINE):dark?(this==ENTER?0xff61748a:0xffa0b4cb):0xff586e84;
            face.setStroke(Math.max(1,Math.round(d)),style.ink(dark,stroke));
        }
        // The visible gap and any extra reach at the row ends stay clickable.
        int x=Math.round(geometry.gapX*d),y=Math.round(geometry.gapY*d);
        key.setBackground(new InsetDrawable(face,x+left,y,x+right,y));
        key.setPadding(x+left,key instanceof Numbered?Math.round(12*d):y,x+right,y);
    }

    /** The hint shares the letter's touch and accessibility target. */
    static final class Numbered extends TextView {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String digit;
        private final float density;

        Numbered(Context context,String digit,boolean dark){
            super(context);
            this.digit=digit;
            density=getResources().getDisplayMetrics().density;
            ink.setColor(dark?0xffc4cfdf:0xff526477);
            ink.setTextAlign(Paint.Align.RIGHT);
            ink.setTextSize(10*density);
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            canvas.drawText(digit,getWidth()-getPaddingRight()-4*density,13*density,ink);
        }
    }
}
