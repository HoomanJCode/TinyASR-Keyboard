package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

/** One action in the same slot as the idle microphone. No animations or timer ticks generate signal samples. */
final class RecordingBar extends LinearLayout {
    private final int accent;
    private final boolean blue;
    private final TextView draft;
    private final Trace trace;
    private final LinearLayout center;
    private final View wait;
    private final View stop, finishingMic;
    private final String language;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}

    RecordingBar(Context context,int ink,int accent,boolean blue,String language,
                 Runnable stopAction,Runnable discard) {
        super(context);
        this.accent=accent;this.blue=blue;this.language=language;
        setGravity(Gravity.CENTER_VERTICAL);
        center=new LinearLayout(context);
        center.setOrientation(VERTICAL);
        center.setGravity(Gravity.CENTER);
        addView(center,new LayoutParams(0,-1,1));
        wait=new ProgressBar(context);
        wait.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout signal=new FrameLayout(context);
        signal.addView(wait,new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        trace=new Trace(context,blue?accent:ink);
        signal.addView(trace,new FrameLayout.LayoutParams(-1,-1));
        center.addView(signal,new LayoutParams(-1,0,1));
        draft=new TextView(context);
        draft.setSingleLine();
        draft.setEllipsize(TextUtils.TruncateAt.START);
        draft.setGravity(Gravity.CENTER);
        draft.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
        draft.setTextColor(ink);
        draft.setTextSize(13);
        draft.setIncludeFontPadding(false);
        center.addView(draft,new LayoutParams(-1,dp(21)));
        FrameLayout toggle=new FrameLayout(context);
        addView(toggle,new LayoutParams(dp(48),dp(48)));
        stop=button(toggle,"stop","Stop dictation",stopAction);
        if(discard!=null){
            stop.setContentDescription("Stop dictation • hold to discard");
            stop.setOnLongClickListener(v->{if(v.isShown()&&v.isEnabled())discard.run();return true;});
        }
        finishingMic=button(toggle,"mic","Finishing dictation",null);
        finishingMic.setEnabled(false);
        finishingMic.setAlpha(.4f);
        show(DictationState.Phase.LISTENING,true);
    }

    void addShortcuts(Runnable tools,Runnable speech,String speechLabel){
        LinearLayout controls=new LinearLayout(getContext());
        addView(controls,1,new LayoutParams(dp(96),dp(48)));
        button(controls,"tools","Open tools",tools);
        View speechKey=button(controls,"globe","Switch speech language, "+language,speech);
        if(speechLabel!=null){
            TextView code=new TextView(getContext());
            code.setText(speechLabel);
            code.setTextSize(8);
            code.setTextColor(BlueKeyboardTheme.INK);
            code.setGravity(Gravity.CENTER);
            code.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,dp(14),Gravity.BOTTOM);
            ((FrameLayout)speechKey).addView(code,p);
        }
    }

    private View button(ViewGroup parent,String icon,String name,Runnable action){
        FrameLayout target=new FrameLayout(getContext());
        target.setContentDescription(name);
        target.setFocusable(true);
        target.setOnClickListener(v->{if(action!=null&&v.isAttachedToWindow()&&v.isShown()&&v.isEnabled())action.run();});
        Glyph glyph=new Glyph(getContext(),icon,icon.equals("stop")||blue&&icon.equals("mic")?Color.WHITE:0xff163348,22);
        GradientDrawable circle=new GradientDrawable();
        boolean auxiliary=icon.equals("tools")||icon.equals("globe");
        if(blue&&auxiliary)circle.setCornerRadius(dp(BlueKeyboardTheme.RADIUS));
        else circle.setShape(GradientDrawable.OVAL);
        glyph.setDuplicateParentStateEnabled(true);
        circle.setColor(KeyboardService.pressColors(blue?(auxiliary?BlueKeyboardTheme.KEY:accent)
                :icon.equals("stop")?0xffbd2638:accent));
        glyph.setBackground(circle);
        target.addView(glyph,new FrameLayout.LayoutParams(dp(34),dp(34),Gravity.CENTER));
        parent.addView(target,dp(48),dp(48));
        return target;
    }
    void preview(String text) {
        draft.setText(text);
        draft.setVisibility(text.isEmpty()?GONE:VISIBLE);
    }
    void sample(double db) {
        if(wait.getVisibility()==VISIBLE)show(DictationState.Phase.LISTENING,false);
        trace.sample(db);
    }
    void show(DictationState.Phase phase,boolean opening) {
        boolean finishing=phase==DictationState.Phase.FINISHING;
        stop.setVisibility(finishing?INVISIBLE:VISIBLE);
        finishingMic.setVisibility(finishing?VISIBLE:INVISIBLE);
        wait.setVisibility(opening||finishing?VISIBLE:INVISIBLE);
        trace.setVisibility(opening||finishing?INVISIBLE:VISIBLE);
        draft.setVisibility(draft.length()==0?GONE:VISIBLE);
        String state=finishing?"Finishing":opening?"Opening microphone":"Listening";
        center.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        center.setContentDescription(state+", "+language);
    }

    private static final class Trace extends View {
        private final float[] levels=new float[192];
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private int index;
        private float smoothed;
        Trace(Context context,int ink){
            super(context);
            density=getResources().getDisplayMetrics().density;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(2*density);
            paint.setColor(ink);
        }
        void sample(double db) {
            float level=Math.min(1,Math.max(0,(float)(db+53)/43));
            level*=level;
            smoothed+=(level-smoothed)*(level>smoothed?.75f:.32f);
            levels[index]=smoothed;
            index=(index+1)%levels.length;
            postInvalidateOnAnimation();
        }
        @Override protected void onDraw(Canvas canvas) {
            float mid=getHeight()*.5f;
            float extent=Math.min(mid-4*density,14*density);
            float x=getWidth()-6*density;
            for(int i=1;x>=6*density&&i<=levels.length;i++,x-=4*density){
                float h=.3f*density+extent*levels[(index+levels.length-i)%levels.length];
                canvas.drawLine(x,mid-h,x,mid+h,paint);
            }
        }
    }
}
