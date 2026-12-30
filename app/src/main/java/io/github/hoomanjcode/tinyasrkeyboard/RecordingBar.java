package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

/** Persistent across pause/resume. No animations or timer ticks generate signal samples. */
final class RecordingBar extends LinearLayout {
    private final int ink, secondary, accent;
    private final TextView draft;
    private final Trace trace;
    private final LinearLayout center;
    private final View wait;
    private final View pause, play, done;
    private final String language;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}

    RecordingBar(Context context,int ink,int secondary,int accent,String language,
                 Runnable cancel,Runnable pauseAction,Runnable resume,Runnable accept) {
        super(context);
        this.ink=ink;this.secondary=secondary;this.accent=accent;this.language=language;
        setGravity(Gravity.CENTER_VERTICAL);
        if(cancel!=null)button(this,"close","Cancel dictation",false,cancel);
        center=new LinearLayout(context);
        center.setOrientation(VERTICAL);
        center.setGravity(Gravity.CENTER);
        addView(center,new LayoutParams(0,-1,1));
        wait=new ProgressBar(context);
        wait.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout signal=new FrameLayout(context);
        signal.addView(wait,new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        trace=new Trace(context,ink);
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
        // Shared slots keep pause/resume and the signal from remeasuring every key row.
        FrameLayout toggle=new FrameLayout(context);
        addView(toggle,new LayoutParams(dp(48),dp(48)));
        pause=button(toggle,"pause","Pause dictation",false,pauseAction);
        play=button(toggle,"play","Resume dictation",false,resume);
        done=button(this,"check","Accept dictation",true,accept);
        show(DictationState.Phase.LISTENING,true);
    }

    private View button(ViewGroup parent,String icon,String name,boolean primary,Runnable action){
        FrameLayout target=new FrameLayout(getContext());
        target.setContentDescription(name);
        target.setFocusable(true);
        target.setOnClickListener(v->{if(v.isAttachedToWindow()&&v.isShown()&&v.isEnabled())action.run();});
        Glyph glyph=new Glyph(getContext(),icon,primary?0xff163348:ink,22);
        GradientDrawable circle=new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        glyph.setDuplicateParentStateEnabled(true);
        circle.setColor(KeyboardService.pressColors(primary?accent:secondary));
        glyph.setBackground(circle);
        target.addView(glyph,new FrameLayout.LayoutParams(dp(34),dp(34),Gravity.CENTER));
        parent.addView(target,dp(48),dp(48));
        return target;
    }
    void forTermux(){
        done.setContentDescription("Finish and review Termux text");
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
        boolean paused=phase==DictationState.Phase.PAUSED;
        boolean finishing=phase==DictationState.Phase.FINISHING;
        play.setVisibility(paused?VISIBLE:INVISIBLE);
        pause.setVisibility(paused?INVISIBLE:VISIBLE);
        pause.setEnabled(!finishing);
        done.setEnabled(!finishing);
        pause.setAlpha(finishing?.35f:1f);
        done.setAlpha(finishing?.35f:1f);
        wait.setVisibility(opening||finishing?VISIBLE:INVISIBLE);
        trace.setVisibility(opening||finishing?INVISIBLE:VISIBLE);
        trace.setAlpha(paused?.45f:1f);
        draft.setVisibility(draft.length()==0?GONE:VISIBLE);
        String state=finishing?"Finishing":paused?"Paused":opening?"Opening microphone":"Listening";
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
