package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Independent, monochrome toolbar glyphs. Do not rely on vendor emoji fonts for critical controls. */
final class Glyph extends View {
    final String shape;final int tint;final float size;final Paint p=new Paint(1);
    Glyph(Context c,String shape,int tint,float size){super(c);this.shape=shape;this.tint=tint;this.size=size;}
    private void points(Canvas c,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float px=Math.min(size*getResources().getDisplayMetrics().density,Math.min(getWidth(),getHeight())*.7f);c.save();c.translate((getWidth()-px)/2,(getHeight()-px)/2);c.scale(px/24f,px/24f);p.setColor(tint);p.setStrokeWidth(1.9f);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);
        switch(shape){
        case "mic":c.drawRoundRect(9,2,15,15,3,3,p);c.drawArc(5,5,19,18,0,180,false,p);c.drawLine(12,18,12,22,p);c.drawLine(8,22,16,22,p);break;
        case "pause":p.setStrokeWidth(3);c.drawLine(8,5,8,19,p);c.drawLine(16,5,16,19,p);break;
        case "play":p.setStyle(Paint.Style.FILL);points(c,7,4,20,12,7,20,7,4);break;
        case "check":points(c,4,12,10,18,20,6);break;
        case "cycle":c.drawArc(4,4,20,20,45,110,false,p);c.drawArc(4,4,20,20,225,110,false,p);points(c,15,9,20,9,20,4);points(c,4,20,4,15,9,15);break;
        case "tools":for(int x:new int[]{4,14})for(int y:new int[]{4,14})c.drawRoundRect(x,y,x+6,y+6,1.3f,1.3f,p);break;
        case "globe":c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);c.drawLine(3,12,21,12,p);break;
        case "back":points(c,2,12,8,5,21,5,21,19,8,19,2,12);points(c,11,9,16,15);points(c,16,9,11,15);break;
        case "enter":points(c,20,6,20,13,5,13,10,8);points(c,5,13,10,18);break;
        case "shift":points(c,2,12,12,3,22,12,17,12,17,20,7,20,7,12,2,12);break;
        case "caps":points(c,3,11,12,3,21,11,16,11,16,16,8,16,8,11,3,11);c.drawLine(7,21,17,21,p);break;
        case "emoji":c.drawCircle(12,12,9,p);c.drawPoint(9,9,p);c.drawPoint(15,9,p);c.drawArc(7,8,17,17,18,144,false,p);break;
        case "keyboard":c.drawRoundRect(2,5,22,19,2,2,p);for(int x=6;x<21;x+=4)c.drawPoint(x,9,p);c.drawLine(7,15,17,15,p);break;
        case "close":points(c,6,6,18,18);points(c,18,6,6,18);break;
        case "settings":c.drawCircle(12,12,7,p);c.drawCircle(12,12,2.4f,p);for(int i=0;i<8;i++){c.drawLine(12,2,12,5,p);c.rotate(45,12,12);}break;
        case "wave":int i=0;for(int v:new int[]{5,10,17,10,5}){int x=4+i++*4;c.drawLine(x,12-v/2f,x,12+v/2f,p);}break;
        }
        c.restore();
    }
}
