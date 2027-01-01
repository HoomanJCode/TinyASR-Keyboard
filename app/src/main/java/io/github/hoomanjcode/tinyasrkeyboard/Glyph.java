package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Independent, monochrome toolbar glyphs. Do not rely on vendor emoji fonts for critical controls. */
final class Glyph extends View {
    private String shape;
    private int tint;
    final float size;final Paint p=new Paint(1);
    Glyph(Context c,String shape,int tint,float size){super(c);this.shape=shape;this.tint=tint;this.size=size;}
    void updateShift(boolean caps,int ink){
        shape=caps?"caps":"shift";
        tint=ink;
        invalidate();
    }
    private void points(Canvas c,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float px=Math.min(size*getResources().getDisplayMetrics().density,Math.min(getWidth(),getHeight())*.7f);c.save();c.translate((getWidth()+getPaddingLeft()-getPaddingRight()-px)/2,(getHeight()-px)/2);c.scale(px/24f,px/24f);p.setColor(tint);p.setStrokeWidth(1.75f);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);
        switch(shape){
        case "writing":points(c,4,19,5,14,16,3,20,7,9,18,4,19);points(c,13,6,17,10);c.drawLine(13,20,21,20,p);break;
        case "mic":c.drawRoundRect(9,2,15,15,3,3,p);c.drawArc(5,5,19,18,0,180,false,p);c.drawLine(12,18,12,22,p);c.drawLine(8,22,16,22,p);break;
        case "stop":p.setStyle(Paint.Style.FILL);c.drawRoundRect(5,5,19,19,2,2,p);break;
        case "check":points(c,4,12,10,18,20,6);break;
        case "return":points(c,20,12,4,12,11,5);points(c,4,12,11,19);break;
        case "forward":points(c,9,6,15,12,9,18);break;
        case "sliders":
            points(c,3,7,8,7);points(c,12,7,21,7);points(c,3,17,13,17);points(c,17,17,21,17);
            c.drawCircle(10,7,2,p);c.drawCircle(15,17,2,p);break;
        case "lock":
            c.drawRoundRect(5,10,19,21,2.5f,2.5f,p);c.drawArc(8,3,16,11,180,180,false,p);
            points(c,8,7,8,10);points(c,16,7,16,10);points(c,12,14,12,17);break;
        case "info":
            c.drawCircle(12,12,9,p);c.drawPoint(12,8,p);points(c,12,12,12,17);break;
        case "audioFile":
            points(c,14,2,4,2,4,22,20,22,20,8,14,2,14,8,20,8);
            c.drawLine(8,13,8,16,p);c.drawLine(12,10,12,19,p);c.drawLine(16,12,16,17,p);break;
        case "files":
            points(c,3,6,10,6,12,8,21,8,21,19,3,19,3,6);points(c,3,11,21,11);break;
        case "battery":
            c.drawRoundRect(6,5,18,22,2,2,p);points(c,10,2,14,2);
            points(c,13,9,10,14,14,14,11,18);break;
        case "download":
            points(c,12,3,12,14);points(c,7,9,12,14,17,9);points(c,4,15,4,20,20,20,20,15);break;
        case "borders":
            for(int x:new int[]{3,13})c.drawRoundRect(x,6,x+8,18,2,2,p);break;
        case "copy":
            c.drawRoundRect(8,8,20,21,2,2,p);points(c,5,16,4,16,4,3,16,3,16,5);break;
        case "cut":
            c.drawCircle(6,6,3,p);c.drawCircle(6,18,3,p);
            points(c,8,8,20,20);points(c,8,16,20,4);break;
        case "feedback":
            c.drawRoundRect(8,4,16,20,2,2,p);points(c,4,8,4,16);points(c,20,8,20,16);break;
        case "code":
            points(c,7,7,2,12,7,17);points(c,17,7,22,12,17,17);points(c,14,4,10,20);break;
        case "numbers":
            points(c,10,4,7,20);points(c,17,4,14,20);points(c,4,9,21,9);points(c,3,15,20,15);break;
        case "clipboard":
            c.drawRoundRect(5,5,19,21,2,2,p);c.drawRoundRect(9,3,15,7,1,1,p);
            c.drawLine(9,12,15,12,p);c.drawLine(9,16,13,16,p);break;
        case "edit":
            points(c,9,4,15,4);points(c,9,20,15,20);points(c,12,4,12,20);
            points(c,6,9,3,12,6,15);points(c,18,9,21,12,18,15);break;
        case "theme":c.drawCircle(12,12,9,p);p.setStyle(Paint.Style.FILL);c.drawArc(3,3,21,21,90,180,true,p);break;
        case "hand":
            c.drawRoundRect(5,2,19,22,3,3,p);c.drawLine(10,18,14,18,p);
            points(c,12,8,9,11,12,14);points(c,9,11,16,11);break;
        case "resize":
            points(c,5,3,19,3);points(c,5,21,19,21);points(c,9,9,12,6,15,9);
            points(c,9,15,12,18,15,15);points(c,12,6,12,18);break;
        case "layouts":
            points(c,3,18,8,5,13,18);points(c,5,13,11,13);
            c.drawCircle(17.5f,14.5f,3.5f,p);c.drawLine(21,11,21,18,p);break;
        case "left":case "up":case "down":case "right":
            c.rotate(shape.equals("right")?180:shape.equals("up")?90:shape.equals("down")?-90:0,12,12);
            points(c,20,12,4,12,10,6);points(c,4,12,10,18);break;
        case "undo":case "redo":
            if(shape.equals("redo"))c.scale(-1,1,12,12);
            points(c,9,4,4,9,9,14);points(c,4,9,15,9);c.drawArc(10,9,20,19,-90,180,false,p);points(c,15,19,9,19);break;
        case "tools":for(int x:new int[]{4,14})for(int y:new int[]{4,14})c.drawRoundRect(x,y,x+6,y+6,1.3f,1.3f,p);break;
        case "globe":c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);c.drawLine(3,12,21,12,p);break;
        case "back":points(c,2,12,8,5,21,5,21,19,8,19,2,12);points(c,11,9,16,15);points(c,16,9,11,15);break;
        case "enter":points(c,20,6,20,13,5,13,10,8);points(c,5,13,10,18);break;
        case "shift":points(c,2,12,12,3,22,12,17,12,17,20,7,20,7,12,2,12);break;
        case "caps":points(c,3,11,12,3,21,11,16,11,16,16,8,16,8,11,3,11);c.drawLine(7,21,17,21,p);break;
        case "emoji":c.drawCircle(12,12,9,p);c.drawPoint(9,9,p);c.drawPoint(15,9,p);c.drawArc(7,8,17,17,18,144,false,p);break;
        case "switch":points(c,3,8,20,8,16,4);points(c,21,16,4,16,8,20);break;
        case "keyboard":c.drawRoundRect(2,5,22,19,2,2,p);for(int x=6;x<21;x+=4)c.drawPoint(x,9,p);c.drawLine(7,15,17,15,p);break;
        case "trash":points(c,4,6,20,6);points(c,9,5,9,3,15,3,15,5);
            points(c,6,6,7,21,17,21,18,6);points(c,10,10,10,17);points(c,14,10,14,17);break;
        case "close":points(c,6,6,18,18);points(c,18,6,6,18);break;
        case "settings":
            Path gear=new Path();
            for(int i=0;i<8;i++){
                for(int k=0;k<4;k++){
                    double angle=Math.PI*(i*45+new int[]{-17,-11,11,17}[k])/180;
                    float radius=k==0||k==3?7.8f:10;
                    float x=12+radius*(float)Math.cos(angle),y=12+radius*(float)Math.sin(angle);
                    if(i==0&&k==0)gear.moveTo(x,y);else gear.lineTo(x,y);
                }
            }
            gear.close();c.drawPath(gear,p);c.drawCircle(12,12,3.1f,p);break;
        case "compose":
            c.drawRoundRect(5,3,11,15,3,3,p);c.drawArc(2,5,14,18,0,180,false,p);
            points(c,8,18,8,22);points(c,5,22,11,22);
            p.setStyle(Paint.Style.FILL);
            points(c,18,1,19.5f,5,23,6,19.5f,7.5f,18,11,16.6f,7.5f,13,6,16.6f,5,18,1);
            points(c,20,12,21,14,23,15,21,16,20,18,19,16,17,15,19,14,20,12);break;
        case "wave":int i=0;for(int v:new int[]{5,10,17,10,5}){int x=4+i++*4;c.drawLine(x,12-v/2f,x,12+v/2f,p);}break;
        }
        c.restore();
    }
}
