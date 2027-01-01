package io.github.hoomanjcode.tinyasrkeyboard;

import android.animation.*;
import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.function.IntConsumer;

/** Only the tile viewport translates. The indicator stays under the user's finger. */
final class ToolPager extends LinearLayout {
    private final FrameLayout pages;
    private final int slop,fling,direction;
    private final IntConsumer settled;
    private int page;
    private float x,y,position;
    private boolean drag,blocked;
    private VelocityTracker velocity;
    private ValueAnimator animation;

    ToolPager(Context c,int initial,int height,int direction,IntConsumer settled){
        super(c);
        this.settled=settled;this.direction=direction;
        setLayoutDirection(direction);
        page=initial;position=initial;
        ViewConfiguration config=ViewConfiguration.get(c);
        slop=config.getScaledTouchSlop();
        fling=Math.max(config.getScaledMinimumFlingVelocity(),Math.round(550*getResources().getDisplayMetrics().density));
        setOrientation(VERTICAL);
        setMotionEventSplittingEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        pages=new FrameLayout(c);
        addView(pages,-1,height);
    }
    void addPage(View pageView){pages.addView(pageView,-1,-1);place(position);}
    private int sign(){return direction==LAYOUT_DIRECTION_RTL?-1:1;}
    private int bound(int target){return Math.max(0,Math.min(pages.getChildCount()-1,target));}
    private void place(float p){
        position=p;
        for(int i=0;i<pages.getChildCount();i++){
            View child=pages.getChildAt(i);
            child.setTranslationX(sign()*(i-p)*getWidth());
            child.setVisibility(Math.abs(i-p)<1?VISIBLE:INVISIBLE);
            child.setImportantForAccessibility(i==page?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        place(position);
    }
    private void cancelAnimation(){
        if(animation!=null){ValueAnimator old=animation;animation=null;old.cancel();}
    }
    private void finish(int target){
        int old=page;page=target;place(page);
        if(old!=page)settled.accept(page);
    }
    void go(int target){
        target=bound(target);
        cancelAnimation();
        final int to=target;
        if(position==to||getWidth()==0||!ValueAnimator.areAnimatorsEnabled()){
            finish(to);return;
        }
        animation=ValueAnimator.ofFloat(position,to);
        animation.setDuration(Math.round(110+105*Math.abs(position-to)));
        animation.setInterpolator(new DecelerateInterpolator());
        animation.addUpdateListener(a->place((Float)a.getAnimatedValue()));
        animation.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator a){
                if(animation==a){animation=null;finish(to);}
            }
        });
        animation.start();
    }
    private void recycle(){
        if(velocity!=null){velocity.recycle();velocity=null;}
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            recycle();x=e.getX();y=e.getY();drag=false;
            blocked=animation!=null;
            velocity=VelocityTracker.obtain();
        }
        if(velocity!=null)velocity.addMovement(e);
        if(e.getPointerCount()>1)blocked=true;
        if(!blocked && (action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP)){
            float dx=e.getX()-x,dy=e.getY()-y;
            if(!drag && Math.max(Math.abs(dx),Math.abs(dy))>slop){
                drag=Math.abs(dx)>Math.abs(dy)*1.15f;
                blocked=!drag;
            }
            if(drag && getWidth()>0){
                float shift=Math.max(-1f,Math.min(1f,-sign()*dx/getWidth()));
                place(Math.max(0,Math.min(pages.getChildCount()-1,page+shift)));
            }
        }
        boolean handled=super.dispatchTouchEvent(e);
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            if(drag){
                int delta=0;
                if(!blocked&&action==MotionEvent.ACTION_UP){
                    float dx=-sign()*(e.getX()-x);
                    velocity.computeCurrentVelocity(1000);
                    float vx=-sign()*velocity.getXVelocity();
                    if(Math.abs(vx)>=fling&&Math.abs(dx)>2*slop)delta=vx>0?1:-1;
                    else if(Math.abs(dx)>getWidth()*.30f)delta=dx>0?1:-1;
                }
                go(page+delta);
            }
            recycle();drag=false;blocked=false;
        }
        return handled;
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){return drag||blocked;}
    @Override public boolean onTouchEvent(MotionEvent e){return true;}
    @Override protected void onDetachedFromWindow(){
        cancelAnimation();recycle();drag=false;blocked=false;place(page);
        super.onDetachedFromWindow();
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node){
        super.onInitializeAccessibilityNodeInfo(node);
        node.setScrollable(pages.getChildCount()>1);
        if(page>0)node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if(page+1<pages.getChildCount())node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }
    @Override public boolean performAccessibilityAction(int action,Bundle args){
        int d=action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?1:action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD?-1:0;
        if(d==0)return super.performAccessibilityAction(action,args);
        if(drag||animation!=null||bound(page+d)==page)return false;
        go(page+d);return true;
    }
}
