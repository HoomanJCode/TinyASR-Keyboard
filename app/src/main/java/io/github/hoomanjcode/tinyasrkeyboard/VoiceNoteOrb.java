package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** Own-window control. No detached overlay window, service or touch listener on the host. */
final class VoiceNoteOrb {
    static final String POSITION="note.orb.y";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final FrameLayout parent;
    private final Glyph button;
    private final int diameter,edge,slop;
    private float fraction,downX,downY,oldY,oldX;
    private boolean dragging,active;

    VoiceNoteOrb(Activity host,SharedPreferences prefs,FrameLayout parent){
        this.activity=host;this.prefs=prefs;this.parent=parent;
        float density=host.getResources().getDisplayMetrics().density;
        diameter=Math.round(52*density);edge=Math.round(10*density);
        slop=ViewConfiguration.get(host).getScaledTouchSlop();
        fraction=prefs.getFloat(POSITION,.70f);
        button=new Glyph(host,"mic",0xffffffff,26);
        GradientDrawable background=new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(0xff275e89);
        button.setBackground(background);
        button.setElevation(5*density);
        button.setFocusable(true);
        button.setFilterTouchesWhenObscured(true);
        button.setContentDescription("Record a voice note. Drag to reposition.");
        button.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View v,AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(v,info);
                info.setClassName(Button.class.getName());
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN);
            }
            @Override public boolean performAccessibilityAction(View v,int action,android.os.Bundle args){
                if(action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId()
                        ||action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId()){
                    place(fraction+(action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId()?-.15f:.15f));
                    return true;
                }
                return super.performAccessibilityAction(v,action,args);
            }
        });
        button.setOnClickListener(v->{
            if(VoiceNoteActivity.onScreen(v)&&prefs.getBoolean(VoiceNote.ENABLED,false))VoiceNoteActivity.open(activity,true);
        });
        button.setOnTouchListener(this::touch);
        parent.addView(button,new FrameLayout.LayoutParams(diameter,diameter,Gravity.TOP|Gravity.LEFT));
        parent.addOnLayoutChangeListener(layout);
        button.post(this::dock);
    }
    private final View.OnLayoutChangeListener layout=(v,a,b,c,d,e,f,g,h)->{
        if(!active)dock();
    };
    void remove(){
        parent.removeOnLayoutChangeListener(layout);
        parent.removeView(button);
    }
    private int right(){return Math.max(0,parent.getWidth()-diameter-edge);}
    private void dock(){
        if(button.getParent()!=parent)return;
        button.setX(right());
        button.setY(VoiceNote.dockY(parent.getHeight(),diameter,edge,fraction));
    }
    private void place(float y){
        fraction=Math.max(0f,Math.min(1f,y));
        prefs.edit().putFloat(POSITION,fraction).apply();
        dock();
    }
    private boolean touch(View view,MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            active=true;dragging=false;view.setPressed(true);
            downX=event.getRawX();downY=event.getRawY();
            oldX=view.getX();oldY=view.getY();return true;
        }
        if(!active)return true;
        if(action==MotionEvent.ACTION_CANCEL||event.getPointerCount()!=1){
            active=false;view.setPressed(false);dock();return true;
        }
        float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
        dragging|=VoiceNote.drag(dx,dy,slop);
        if(dragging){
            view.setPressed(false);
            view.setX(Math.max(0,Math.min(right(),oldX+dx)));
            view.setY(Math.max(0,Math.min(parent.getHeight()-diameter,oldY+dy)));
        }
        if(action==MotionEvent.ACTION_UP){
            active=false;view.setPressed(false);
            if(dragging)place(VoiceNote.fraction(view.getY(),parent.getHeight(),diameter,edge));
            else if(event.getX()>=0 && event.getX()<diameter && event.getY()>=0
                    && event.getY()<diameter)view.performClick();
        }
        return true;
    }
}
