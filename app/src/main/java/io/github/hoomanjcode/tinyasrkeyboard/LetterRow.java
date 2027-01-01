package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import java.util.ArrayList;

/** Shared pixel boundaries for the English and Persian letter layers. */
final class LetterRow extends LinearLayout {
    enum Pattern { EVEN, HOME, SHIFT }

    private final Pattern pattern;
    private final int gutter;
    private final boolean dark,borders,blue;
    private final KeyboardDesign.Geometry geometry;
    private final KeyboardDesign.Style style;
    private final ArrayList<Runnable> labels=new ArrayList<>();
    private int edgeInset=-1;

    LetterRow(Context context,Pattern pattern,int gutter,boolean dark,boolean borders,boolean blue){
        this(context,pattern,gutter,dark,borders,blue,KeyboardDesign.Geometry.ORIGINAL,KeyboardDesign.Style.CLASSIC);
    }

    LetterRow(Context context,Pattern pattern,int gutter,boolean dark,boolean borders,boolean blue,
              KeyboardDesign.Geometry geometry,KeyboardDesign.Style style){
        super(context);
        this.pattern=pattern;
        this.gutter=gutter;
        this.dark=dark;
        this.borders=borders;
        this.blue=blue;
        this.geometry=geometry;
        this.style=style;
        // Reclaim the surface's side gutters, leaving the inactive one-handed area alone.
        LayoutParams params=new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);
        params.leftMargin=params.rightMargin=-gutter;
        setLayoutParams(params);
        setBaselineAligned(false);
        setMotionEventSplittingEnabled(true);
    }

    void onShift(Runnable update){labels.add(update);}
    void refreshLabels(){for(Runnable label:labels)label.run();}

    @Override public void onViewAdded(View child){
        super.onViewAdded(child);
        child.setOnTouchListener(LetterRow::release);
    }

    // Android owns DOWN, slop on MOVE, CANCEL, long presses and split pointer dispatch.
    // Complete a valid UP synchronously so a posted click or unpress cannot race the next tap.
    static boolean release(View key,MotionEvent event){
        if(event.getActionMasked()!=MotionEvent.ACTION_UP||!key.isPressed())return false;
        key.cancelLongPress();
        key.setPressed(false);
        int slop=ViewConfiguration.get(key.getContext()).getScaledTouchSlop();
        float x=event.getX(),y=event.getY();
        if(x>=-slop&&x<key.getWidth()+slop&&y>=-slop&&y<key.getHeight()+slop)
            key.performClick();
        return true;
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec);
        int count=getChildCount();
        int inner=width-2*gutter;
        // On both nine-cell English rows the internal boundaries are at 1.5, 2.5, ... 8.5.
        // Round absolute positions so that independent width rounding cannot drift across a row.
        boolean even=pattern==Pattern.EVEN;
        int start=0;
        for(int i=0;i<count;i++){
            int end=i==count-1?width:gutter+Math.round(even?inner*(i+1f)/count:inner*(i+1.5f)/10);
            LayoutParams cell=(LayoutParams)getChildAt(i).getLayoutParams();
            cell.width=end-start;
            cell.weight=0;
            start=end;
        }
        // One actual clickable View per key. Only the face and label are inset.
        int inset=gutter+(pattern==Pattern.HOME?Math.round(inner/20f):0);
        if(inset!=edgeInset){
            edgeInset=inset;
            extend(getChildAt(0),inset,0);
            extend(getChildAt(count-1),0,inset);
        }
        super.onMeasure(widthSpec,heightSpec);
    }

    private void extend(View key,int left,int right){
        KeyFace face=key instanceof Glyph?KeyFace.MODIFIER:KeyFace.LETTER;
        face.apply(key,dark,borders,blue,geometry,style,left,right);
    }
}
