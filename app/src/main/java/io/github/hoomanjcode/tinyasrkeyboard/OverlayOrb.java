package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** The entire overlay window is the size of the branded button, even during drag. */
final class OverlayOrb {
    private final WindowManager wm;
    private final WindowManager.LayoutParams attrs;
    private final LinearLayout button;
    private final SharedPreferences prefs;
    private final Runnable failure;
    private final int size,edge,slop,width,height;
    private int startX,startY;
    private float x,y;
    private boolean attached,down,dragging;

    OverlayOrb(Context service,SharedPreferences prefs,Runnable tap,Runnable failure){
        this.prefs=prefs;this.failure=failure;
        int type=WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        Context c=service;
        if(Build.VERSION.SDK_INT>=30){
            Display display=service.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            c=service.createDisplayContext(display).createWindowContext(type,null);
        }
        wm=c.getSystemService(WindowManager.class);
        float density=c.getResources().getDisplayMetrics().density;
        size=Math.round(60*density);edge=Math.round(10*density);
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        if(Build.VERSION.SDK_INT>=30){
            WindowMetrics metrics=wm.getCurrentWindowMetrics();
            Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            width=metrics.getBounds().width()-bars.left-bars.right;
            height=metrics.getBounds().height()-bars.top-bars.bottom;
        }else{
            Point p=new Point();wm.getDefaultDisplay().getSize(p);width=p.x;height=p.y;
        }
        attrs=new WindowManager.LayoutParams(size,size,type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                |WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
        attrs.setTitle("TinyASR voice note");
        attrs.gravity=Gravity.TOP|Gravity.LEFT;
        button=new LinearLayout(c){
            @Override public void onVisibilityAggregated(boolean visible){
                super.onVisibilityAggregated(visible);
                if(!visible)down=false;
            }
        };
        button.setOrientation(LinearLayout.VERTICAL);button.setGravity(Gravity.CENTER);
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff194d76);
        bg.setShape(GradientDrawable.OVAL);bg.setStroke(Math.max(1,Math.round(density)),Color.WHITE);
        button.setBackground(bg);
        Glyph mic=new Glyph(c,"mic",Color.WHITE,22);
        button.addView(mic,-1,Math.round(29*density));
        TextView brand=new TextView(c);
        brand.setText("TinyASR");brand.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,10);
        brand.setTextColor(Color.WHITE);brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(brand,-2,-2);
        button.setContentDescription("TinyASR. Record a voice note. Drag to reposition.");
        button.setFilterTouchesWhenObscured(true);
        button.setFocusable(true);
        button.setOnClickListener(v->{
            if(attached&&VoiceNoteActivity.onScreen(v))tap.run();
        });
        button.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View v,AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(v,info);
                info.setClassName(Button.class.getName());
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN);
            }
            @Override public boolean performAccessibilityAction(View v,int action,Bundle args){
                boolean up=action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId();
                if(up||action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId()){
                    dock(position()+(up?-.15f:.15f),true);return true;
                }
                return super.performAccessibilityAction(v,action,args);
            }
        });
        button.setOnTouchListener(this::touch);
        dock(position(),false);
    }
    private float position(){return prefs.getFloat(VoiceNoteOrb.POSITION,.70f);}
    private void dock(float fraction,boolean save){
        float value=Math.max(0,Math.min(1,fraction));
        if(save)prefs.edit().putFloat(VoiceNoteOrb.POSITION,value).apply();
        move(width-size-edge,VoiceNote.dockY(height,size,edge,value));
    }
    private void move(int left,int top){
        attrs.x=Math.max(0,Math.min(width-size,left));
        attrs.y=Math.max(0,Math.min(height-size,top));
        if(attached)try{wm.updateViewLayout(button,attrs);}
        catch(RuntimeException lost){failure.run();}
    }
    private boolean touch(View v,MotionEvent e){
        int a=e.getActionMasked();
        if(!attached||!VoiceNoteActivity.onScreen(v)){down=false;return true;}
        if(a==MotionEvent.ACTION_CANCEL||e.getPointerCount()!=1||
                (e.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0){
            down=false;dock(position(),false);return true;
        }
        if(a==MotionEvent.ACTION_DOWN){
            down=true;dragging=false;x=e.getRawX();y=e.getRawY();
            startX=attrs.x;startY=attrs.y;return true;
        }
        if(!down)return true;
        float dx=e.getRawX()-x,dy=e.getRawY()-y;
        dragging|=VoiceNote.drag(dx,dy,slop);
        if(dragging)move(startX+Math.round(dx),startY+Math.round(dy));
        if(a==MotionEvent.ACTION_UP){
            down=false;
            if(dragging)dock(VoiceNote.fraction(attrs.y,height,size,edge),true);
            else if(e.getX()>=0&&e.getX()<size&&e.getY()>=0&&e.getY()<size)v.performClick();
        }
        return true;
    }
    void show(){
        if(width<size||height<size)throw new IllegalStateException("Display too small");
        wm.addView(button,attrs);attached=true;
    }
    void remove(){
        if(!attached)return;
        attached=false;down=false;
        try{wm.removeViewImmediate(button);}catch(IllegalArgumentException alreadyRemoved){}
    }
}
