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
    SPACE(32,0xffd2dfed,0xff485364),
    ENTER(17,0xffb4d8fa,0xffa8d5ff);

    private final int radius,lightFill,darkFill;
    KeyFace(int radius,int lightFill,int darkFill){
        this.radius=radius;
        this.lightFill=lightFill;
        this.darkFill=darkFill;
    }

    void apply(View key,boolean dark,boolean borders){
        float d=key.getResources().getDisplayMetrics().density;
        GradientDrawable face=new GradientDrawable();
        face.setCornerRadius(radius*d);
        face.setColor(KeyboardService.pressColors(dark?darkFill:lightFill));
        if(borders){
            int stroke=dark?(this==ENTER?0xff61748a:0xffa0b4cb):0xff586e84;
            face.setStroke(Math.max(1,Math.round(d)),stroke);
        }
        // Keep the entire weighted cell clickable, including the visible gap.
        int x=Math.round(2*d),y=Math.round(3*d);
        key.setBackground(new InsetDrawable(face,x,y,x,y));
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
            canvas.drawText(digit,getWidth()-6*density,13*density,ink);
        }
    }
}
