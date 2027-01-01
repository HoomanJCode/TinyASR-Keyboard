package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Native settings components. Only the first and last rows get large outside corners. */
final class SettingsUi {
    private final Activity host;
    private final SharedPreferences prefs;
    final LinearLayout body;
    final boolean dark;
    final int background,ink,quiet,card,accent,highlight;
    private final boolean rtl;

    SettingsUi(Activity host,SharedPreferences prefs,boolean dark,String title,Runnable back){
        this.host=host;
        this.prefs=prefs;
        this.dark=dark;
        rtl=host.getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
        background=dark?0xff1b1e24:0xffeef2f7;
        ink=dark?0xfff0f3f9:0xff203041;
        quiet=dark?0xffbdc5d3:0xff526477;
        card=dark?0xff2b3038:0xffffffff;
        accent=dark?0xffa8d5ff:0xff305a7b;
        highlight=dark?0xffa8d5ff:0xffb4d8fa;
        host.getWindow().setStatusBarColor(background);
        host.getWindow().setNavigationBarColor(background);
        host.getWindow().getDecorView().setSystemUiVisibility(dark?0:
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout root=column();
        root.setBackgroundColor(background);
        LinearLayout header=new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(dp(back==null?18:6),dp(back==null?20:8),dp(16),dp(8));
        if(back==null){
            Glyph logo=new Glyph(host,"wave",0xff163348,29);
            logo.setBackground(shape(highlight,15));
            header.addView(logo,dp(44),dp(44));
        }else{
            Glyph arrow=icon("return",ink,24);
            arrow.setContentDescription("Back");
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            arrow.setFocusable(true);
            arrow.setOnClickListener(v->back.run());
            arrow.setBackground(ripple(shape(background,24)));
            header.addView(arrow,dp(48),dp(48));
        }
        LinearLayout titles=column();
        titles.setPaddingRelative(dp(back==null?12:8),0,0,0);
        TextView name=text(title,back==null?21:23,ink);
        name.setAccessibilityHeading(true);
        if(back==null)name.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(name);
        if(back==null)titles.addView(text("Offline voice typing",13,quiet));
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(header,-1,-2);

        ScrollView scroll=new ScrollView(host);
        body=column();
        body.setPadding(dp(16),0,dp(16),dp(28));
        scroll.addView(body,-1,-2);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        host.setContentView(root);
        host.setTitle(title);
    }

    int dp(float distance){return Math.round(distance*host.getResources().getDisplayMetrics().density);}
    LinearLayout column(){
        LinearLayout box=new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    TextView text(String value,int size,int color){
        TextView label=new TextView(host);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }
    private Glyph icon(String symbol,int color,int size){
        Glyph view=new Glyph(host,symbol,color,size);
        if(rtl&&(symbol.equals("return")||symbol.equals("forward")))view.setScaleX(-1);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
    GradientDrawable shape(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    private RippleDrawable ripple(GradientDrawable bg){
        return new RippleDrawable(ColorStateList.valueOf(dark?0x38b4d8fa:0x23305a7b),bg,null);
    }
    Button pill(String name,boolean selected,Runnable click){
        Button b=new Button(host);
        b.setText(name);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(selected?0xff163348:ink);
        b.setMinWidth(0);
        b.setMinHeight(dp(48));
        b.setBackground(ripple(shape(selected?highlight:card,28)));
        b.setPadding(dp(6),dp(8),dp(6),dp(8));
        b.setStateListAnimator(null);
        b.setSelected(selected);
        b.setOnClickListener(v->click.run());
        return b;
    }
    void block(View view,int top){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(top);
        body.addView(view,params);
    }
    Group group(String caption){
        if(caption!=null){
            TextView label=text(caption,13,accent);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setAccessibilityHeading(true);
            label.setPaddingRelative(dp(8),0,dp(8),dp(8));
            block(label,body.getChildCount()==0?12:22);
        }
        Group group=new Group();
        block(group.container,caption==null?12:0);
        return group;
    }

    static void dependent(View view,boolean available){
        view.setVisibility(available?View.VISIBLE:View.GONE);
        view.setImportantForAccessibility(available?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        enableTree(view,available);
    }
    private static void enableTree(View view,boolean enabled){
        view.setEnabled(enabled);
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)enableTree(group.getChildAt(i),enabled);
        }
    }
    final class Group {
        final LinearLayout container=column();
        private void corners(View row,boolean first,boolean last){
            float top=dp(first?20:5),bottom=dp(last?20:5);
            GradientDrawable face=shape(card,0);
            face.setCornerRadii(new float[]{top,top,top,top,bottom,bottom,bottom,bottom});
            row.setBackground(row.isClickable()?ripple(face):face);
        }
        void add(View view){
            int n=container.getChildCount();
            if(n>0)corners(container.getChildAt(n-1),n==1,false);
            corners(view,n==0,true);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
            if(n>0)params.topMargin=dp(2);
            container.addView(view,params);
        }
        private LinearLayout item(String symbol,String title){
            LinearLayout row=new LinearLayout(host);
            row.setTag(title);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(64));
            row.setPaddingRelative(dp(15),dp(10),dp(12),dp(10));
            row.addView(icon(symbol,accent,22),dp(24),dp(28));
            return row;
        }
        private LinearLayout labels(LinearLayout row){
            LinearLayout labels=column();
            labels.setPaddingRelative(dp(13),0,dp(6),0);
            row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            return labels;
        }
        TextView entry(String symbol,String title,String detail,Runnable click){
            LinearLayout row=item(symbol,title);
            LinearLayout labels=labels(row);
            labels.addView(text(title,16,ink));
            TextView summary=text(detail,13,quiet);
            labels.addView(summary);
            row.setScreenReaderFocusable(true);
            if(click!=null){
                row.setFocusable(true);
                row.setOnClickListener(v->{if(v.isEnabled())click.run();});
                row.addView(icon("forward",quiet,19),dp(22),dp(28));
            }
            add(row);
            return summary;
        }
        void conditionalToggle(String symbol,String title,String detail,String key,boolean fallback,
                               java.util.function.Consumer<Group> children){
            Switch parent=toggle(symbol,title,detail,key,fallback);
            Group nested=new Group();
            nested.container.setTag(title+" options");
            nested.container.setPaddingRelative(dp(22),dp(2),dp(8),dp(5));
            children.accept(nested);
            add(nested.container);
            dependent(nested.container,parent.isChecked());
            parent.setOnCheckedChangeListener((control,checked)->{
                prefs.edit().putBoolean(key,checked).apply();
                dependent(nested.container,checked);
            });
        }
        void touchStrictness(){
            LinearLayout row=column();
            row.setTag("Adjacent key strictness");
            row.setPaddingRelative(dp(16),dp(12),dp(16),dp(12));
            TextView title=text("Strictness",16,ink);
            row.addView(title);
            SeekBar slider=new SeekBar(host);
            slider.setTag("Adjacent key strictness slider");
            slider.setContentDescription("Adjacent key correction strictness");
            slider.setMax(2);
            slider.setMinimumHeight(dp(48));
            slider.setProgressTintList(ColorStateList.valueOf(accent));
            slider.setThumbTintList(ColorStateList.valueOf(accent));
            TouchStrictness initial;
            try{initial=TouchStrictness.from(prefs.getInt(LanguageSettings.TOUCH_STRICTNESS,1));}
            catch(ClassCastException invalid){initial=TouchStrictness.BALANCED;}
            slider.setProgress(initial.ordinal());
            row.addView(slider,-1,-2);
            TextView state=text("",13,quiet);
            row.addView(state);
            java.util.function.Consumer<TouchStrictness> describe=level->{
                state.setText(level.label+" · "+level.description);
                if(android.os.Build.VERSION.SDK_INT>=30)slider.setStateDescription(level.label);
            };
            describe.accept(initial);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                @Override public void onProgressChanged(SeekBar bar,int value,boolean user){
                    TouchStrictness level=TouchStrictness.from(value);
                    describe.accept(level);
                    if(user&&bar.isEnabled())prefs.edit().putInt(LanguageSettings.TOUCH_STRICTNESS,level.ordinal()).apply();
                }
                @Override public void onStartTrackingTouch(SeekBar bar){}
                @Override public void onStopTrackingTouch(SeekBar bar){}
            });
            add(row);
        }
        Switch toggle(String symbol,String title,String detail,String key,boolean fallback){
            LinearLayout row=item(symbol,title);
            // Keep the glyph beside the switch even when its warning spans several lines.
            LinearLayout.LayoutParams leading=(LinearLayout.LayoutParams)row.getChildAt(0).getLayoutParams();
            leading.gravity=Gravity.TOP;
            leading.topMargin=dp(10);
            LinearLayout labels=labels(row);
            Switch control=new Switch(host);
            control.setText(title);
            control.setTextSize(16);
            control.setTextColor(ink);
            control.setSwitchPadding(dp(10));
            control.setMinHeight(dp(48));
            control.setContentDescription(title+". "+detail);
            control.setChecked(prefs.getBoolean(key,fallback));
            int[][] states={{android.R.attr.state_checked},{}};
            control.setThumbTintList(new ColorStateList(states,new int[]{accent,dark?0xffbdc5d3:0xff657387}));
            control.setTrackTintList(new ColorStateList(states,new int[]{
                    dark?0xff486986:0xffa9cce8,dark?0xff505863:0xffd7dde5}));
            control.setOnCheckedChangeListener((v,checked)->{
                if(v.isEnabled()&&checked!=prefs.getBoolean(key,fallback))prefs.edit().putBoolean(key,checked).apply();
            });
            labels.addView(control,-1,-2);
            TextView description=text(detail,13,quiet);
            description.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            labels.addView(description);
            row.setOnClickListener(v->{if(control.isEnabled())control.performClick();});
            row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.setFocusable(false);
            add(row);
            return control;
        }
    }
}
