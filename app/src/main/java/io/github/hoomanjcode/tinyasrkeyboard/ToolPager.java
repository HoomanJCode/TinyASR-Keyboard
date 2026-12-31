package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import java.util.function.IntConsumer;

/** Discrete pages. Interception sends CANCEL to the pressed tile before a page can change. */
final class ToolPager extends LinearLayout {
    private final int slop;
    private final IntConsumer move;
    private float x,y;
    private boolean horizontal,canceled;

    ToolPager(Context context,IntConsumer move){
        super(context);
        this.move=move;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setMotionEventSplittingEnabled(false);
        setClickable(true);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                x=e.getX();y=e.getY();horizontal=canceled=false;break;
            case MotionEvent.ACTION_POINTER_DOWN:
                canceled=true;return true;
            case MotionEvent.ACTION_MOVE:
                float dx=Math.abs(e.getX()-x),dy=Math.abs(e.getY()-y);
                if(dy>slop&&dy>dx)canceled=true;
                horizontal=!canceled&&dx>slop&&dx>dy;
                return horizontal||canceled;
        }
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getPointerCount()>1||e.getActionMasked()==MotionEvent.ACTION_CANCEL)canceled=true;
        if(e.getActionMasked()==MotionEvent.ACTION_UP&&!canceled){
            float dx=e.getX()-x;
            if(Math.abs(dx)>Math.max(2*slop,getWidth()*.13f)&&Math.abs(dx)>Math.abs(e.getY()-y)){
                boolean forward=(dx<0)!=(getLayoutDirection()==LAYOUT_DIRECTION_RTL);
                move.accept(forward?1:-1);
            }
        }
        return true;
    }
}
