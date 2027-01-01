package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.view.View;
import android.view.MotionEvent;
import android.widget.HorizontalScrollView;

/** The same logical offset stays visible when new slots fill or are appended in either direction. */
final class CandidateScroll extends HorizontalScrollView {
    private int previousRange;
    private boolean trackingTouch;

    CandidateScroll(Context context) {
        super(context);
        setFocusable(false);
        setHorizontalScrollBarEnabled(false);
        setHorizontalFadingEdgeEnabled(true);
        setSaveEnabled(false);
        setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
    }

    boolean trackingTouch(){return trackingTouch;}

    @Override public boolean shouldDelayChildPressedState(){return false;}

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int phase=event.getActionMasked();
        if(phase==MotionEvent.ACTION_DOWN)trackingTouch=true;
        try{return super.dispatchTouchEvent(event);}
        finally{if(phase==MotionEvent.ACTION_UP||phase==MotionEvent.ACTION_CANCEL)trackingTouch=false;}
    }

    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
        boolean rtl=getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
        int fromStart=rtl?Math.max(0,previousRange-getScrollX()):getScrollX();
        super.onLayout(changed,left,top,right,bottom);
        View content=getChildAt(0);
        previousRange=content==null?0:Math.max(0,content.getWidth()-getWidth());
        int offset=Math.min(fromStart,previousRange);
        scrollTo(rtl?previousRange-offset:offset,0);
    }
}
