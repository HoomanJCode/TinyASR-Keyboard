package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One visible editor, one session, one owned composing region. Never record in the background. */
public final class KeyboardService extends InputMethodService {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private ModelStore store;
    private LinearLayout surface;
    private TextView hint;
    private View microphone;
    private boolean showing, fa, shift, caps, tools, working, recording;
    private int mode,generation;private String typing="en";private boolean chooseLayout;private String altLetters="";
    private long lastShift;
    private String note="", lastPreview="";
    private LiveDictation live;
    private VoiceComposition composition;
    private InputConnection owner;
    private EditorInfo editorAtStart;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private boolean dark(){int t=store==null?0:store.prefs.getInt("theme",0);return t==2||(t==0&&(getResources().getConfiguration().uiMode&48)==32);}
    private int board(){return dark()?0xff272931:0xffdce3eb;}private int normal(){return dark()?0xff42454f:0xffffffff;}
    private int mod(){return dark()?0xff454e61:0xffc7d7e8;}private int fg(){return dark()?0xfff0f2f7:0xff26303b;}
    private int primary(){return dark()?0xffb0c9e8:0xff285f7a;}private int onPrimary(){return dark()?0xff163348:0xffffffff;}
    private boolean voiceOnly(){return store!=null&&store.prefs.getBoolean("voiceOnly",false);}
    private GradientDrawable shape(int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    @Override public void onCreate(){super.onCreate();try{store=new ModelStore(this);}catch(Exception e){note="Offline catalog unavailable";}}
    @Override public View onCreateInputView(){surface=new LinearLayout(this);surface.setOrientation(1);surface.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);render();return surface;}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public void onStartInput(EditorInfo e,boolean restart){
        super.onStartInput(e,restart);
        boolean same=restart&&live!=null&&owner==getCurrentInputConnection()&&editorAtStart!=null&&e!=null&&
            TextUtils.equals(editorAtStart.packageName,e.packageName)&&editorAtStart.fieldId==e.fieldId&&!KeyboardLogic.password(e.inputType);
        if(!same){cancel(false,false);shift=false;caps=false;mode=0;tools=false;}
    }
    @Override public void onStartInputView(EditorInfo e,boolean restart){super.onStartInputView(e,restart);showing=true;if(live==null){note="";syncLayout();}render();}
    @Override public void onFinishInputView(boolean finishing){cancel(false,true);showing=false;super.onFinishInputView(finishing);}
    @Override public void onWindowHidden(){cancel(false,true);showing=false;super.onWindowHidden();}
    @Override public void onFinishInput(){cancel(false,false);super.onFinishInput();}
    @Override public void onDestroy(){cancel(false,false);worker.shutdownNow();super.onDestroy();}
    @Override public void onUpdateSelection(int os,int oe,int ns,int ne,int start,int end){
        super.onUpdateSelection(os,oe,ns,ne,start,end);
        if(live!=null&&composition!=null&&composition.ownsSpan()&&start>=0&&end>=0&&(ns!=end||ne!=end)){
            cancel(false,true);note="Dictation stopped: cursor moved";render();
        }
    }
    private boolean protectedField(){EditorInfo e=getCurrentInputEditorInfo();return e==null||KeyboardLogic.password(e.inputType)||(e.inputType&15)==0;}
    private boolean owns(int id){return live!=null&&VoiceComposition.mayWrite(generation,id,owner,getCurrentInputConnection(),showing,protectedField());}
    private void cancel(boolean discard,boolean touchEditor){
        generation++;
        if(live!=null)live.cancel();
        if(composition!=null&&touchEditor&&owner!=null&&owner==getCurrentInputConnection())composition.cancel(discard);
        live=null;composition=null;owner=null;editorAtStart=null;recording=false;lastPreview="";note="";
    }
    private void settings(){cancel(false,true);Intent i=new Intent(this,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{startActivity(i);}catch(RuntimeException e){note="Open TinyASR Keyboard from your apps";render();}}
    private void picker(){cancel(false,true);((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();render();}
    private java.util.List<String> layouts(){return TypingLayouts.sanitize(store==null?"en":store.prefs.getString("typingLayouts","en,fa"));}
    private void syncLayout(){java.util.List<String> l=layouts();typing=store==null?"en":store.prefs.getString("typingActive",store.prefs.getBoolean("persianText",false)?"fa":"en");if(!l.contains(typing))typing=l.get(0);fa=TypingLayouts.by(typing).rtl;}
    private void useLayout(String id){cancel(false,true);mode=0;caps=shift=chooseLayout=tools=false;altLetters="";typing=id;fa=TypingLayouts.by(id).rtl;if(store!=null)store.prefs.edit().putString("typingActive",id).apply();render();}
    private void changeLayout(){java.util.List<String> l=layouts();useLayout(l.get((l.indexOf(typing)+1)%l.size()));}
    private void layoutPicker(){cancel(false,true);chooseLayout=true;altLetters="";render();}
    private void cursor(int key){cancel(false,true);sendDownUpKeyEvents(key);render();}
    private void changeMode(){cancel(false,true);tools=chooseLayout=false;altLetters="";if(store!=null)store.prefs.edit().putBoolean("voiceOnly",!voiceOnly()).apply();render();}
    private void text(String s){if(live!=null)cancel(false,true);InputConnection c=getCurrentInputConnection();if(c!=null)c.commitText(s,1);if(shift&&!caps)shift=false;note="";render();}
    private void erase(){
        if(live!=null){cancel(false,true);render();}
        InputConnection c=getCurrentInputConnection();if(c==null)return;
        CharSequence selected=c.getSelectedText(0);if(selected!=null&&selected.length()>0)c.commitText("",1);else if(protectedField())c.deleteSurroundingTextInCodePoints(1,0);else{CharSequence before=c.getTextBeforeCursor(192,0);if(before==null||before.length()==0){c.deleteSurroundingTextInCodePoints(1,0);return;}String str=before.toString();android.icu.text.BreakIterator bi=android.icu.text.BreakIterator.getCharacterInstance();bi.setText(str);int end=bi.last(),start=bi.previous();if(start==android.icu.text.BreakIterator.DONE)c.deleteSurroundingTextInCodePoints(1,0);else c.deleteSurroundingText(end-start,0);}
    }
    private void enter(){
        if(live!=null){cancel(false,true);render();}InputConnection c=getCurrentInputConnection();EditorInfo e=getCurrentInputEditorInfo();if(c==null||e==null)return;
        if(!sendDefaultEditorAction(true))c.commitText("\n",1);
    }
    private void mic(){
        if(live!=null){if(!live.stopping()){live.stop();note="Finishing…";updateHint();}return;}
        if(working){note="Finishing previous session…";updateHint();return;}
        if(!showing||protectedField())return;
        if(store==null||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){settings();return;}
        SpeechMode active=store.speechMode();
        ModelStore.Plan plan=store.plan(active.routes());
        if(!store.ready(plan)){settings();return;}
        InputConnection c=getCurrentInputConnection();if(c==null)return;
        CharSequence selected=c.getSelectedText(0);if(selected!=null&&selected.length()>0){note="Place the cursor before dictating";updateHint();return;}
        final int id=++generation;owner=c;editorAtStart=getCurrentInputEditorInfo();
        CharSequence left=c.getTextBeforeCursor(1,0);boolean space=left!=null&&left.length()>0&&!Character.isWhitespace(left.charAt(left.length()-1));
        String language=active.routes().get(0);String listening=active.label();if(language.startsWith("zh")||language.startsWith("ja")||language.startsWith("yue"))space=false;
        composition=new VoiceComposition(new VoiceComposition.Editor(){
            public boolean compose(String s){return c.setComposingText(s,1);}
            public boolean commit(String s){return c.commitText(s,1);}
            public boolean finish(){return c.finishComposingText();}
        },space);
        live=new LiveDictation(store,plan,new LiveDictation.Listener(){
            public void level(int rate,double db){main.post(()->{if(!owns(id)||live.stopping())return;recording=true;note=db < -62?"Listening · low signal":"Listening · "+listening;updateHint();});}
            public void partial(String s){main.post(()->{if(!owns(id))return;lastPreview=s;boolean supported=composition.preview(s);if(!supported)note="Preview: "+s;updateHint();});}
            public void done(String s,String error,String diagnostics){main.post(()->{
                working=false;
                if(!owns(id)){if(generation==id)cancel(false,false);if(showing)render();return;}
                boolean inserted=composition.finish(s);if(store.prefs.getBoolean("developerMode",false))store.prefs.edit().putString("lastCaptureSummary",diagnostics).apply();
                note=error!=null?error:!inserted?"Editor did not accept dictation. Try the test field in Settings.":"";
                live=null;owner=null;composition=null;editorAtStart=null;lastPreview="";recording=false;render();
                if(error!=null)Toast.makeText(KeyboardService.this,error,Toast.LENGTH_LONG).show();
            });}
        });
        LiveDictation run=live;working=true;note="Preparing microphone…";render();worker.execute(run::run);
    }
    private String info(){return !note.isEmpty()?note:protectedField()?"Private field · voice off":store==null?"Catalog unavailable":store.ready(store.plan())?String.join(" / ",store.speech())+"  ·  Offline":"Download a voice language";}
    private void updateHint(){if(hint!=null){hint.setText(info());hint.setContentDescription(info());}}
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);r.setOrientation(0);surface.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private void add(LinearLayout r,View v,float weight,int h,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),weight);p.setMargins(dp(margin),dp(2),dp(margin),dp(2));r.addView(v,p);}
    private void pad(LinearLayout r,float w){add(r,new View(this),w,1,0);}
    private void action(View v,String desc,int color,int radius,Runnable fn){
        v.setContentDescription(desc);v.setFocusable(true);v.setClickable(true);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(dark()?0x44ffffff:0x23000000),shape(color,radius),null));
        v.setOnClickListener(x->{if(store==null||store.prefs.getBoolean("haptic",true))x.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);fn.run();});
    }
    private View glyph(LinearLayout r,String icon,String desc,float weight,int h,int color,int ink,int size,Runnable fn){
        Glyph v=new Glyph(this,icon,ink,size);action(v,desc,color,icon.equals("enter")?22:14,fn);add(r,v,weight,h,2);return v;
    }
    private TextView key(LinearLayout r,String txt,String desc,float w,int h,int color,float size,Runnable fn){
        TextView v=new TextView(this);v.setGravity(Gravity.CENTER);v.setSingleLine(true);v.setTextSize(size);v.setTextColor(fg());v.setText(txt);v.setIncludeFontPadding(false);action(v,desc,color,7,fn);v.setElevation(dp(.8f));add(r,v,w,h,2);return v;
    }
    private void render(){
        if(surface==null)return;surface.removeAllViews();hint=null;microphone=null;surface.setPadding(dp(3),dp(3),dp(3),dp(4));surface.setBackgroundColor(board());
        int normalH=store==null?48:store.prefs.getInt("height",48);
        int h=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE?Math.min(37,normalH):normalH;
        boolean pad=voiceOnly();
        LinearLayout bar=row();
        glyph(bar,pad?"keyboard":"tools",pad?"Show typing keyboard":"Tools",1.3f,40,board(),fg(),22,pad?this::changeMode:()->{tools=!tools;render();});
        hint=new TextView(this);hint.setGravity(Gravity.CENTER);hint.setTextColor(fg());hint.setTextSize(13);hint.setMaxLines(2);hint.setEllipsize(TextUtils.TruncateAt.END);hint.setOnClickListener(v->settings());add(bar,hint,6.6f,40,0);updateHint();
        if(live!=null)glyph(bar,"close","Cancel dictation",1.2f,40,board(),fg(),19,()->{cancel(true,true);render();});
        if(pad)glyph(bar,"settings","Settings",1.3f,40,board(),fg(),20,this::settings);
        else microphone=glyph(bar,live==null?"mic":"stop",live==null?"Start offline dictation":"Finish dictation",1.3f,40,live==null?mod():primary(),live==null?fg():onPrimary(),21,this::mic);
        if(chooseLayout){
            LinearLayout list=null;int idx=0;for(String code:layouts()){if(idx++%3==0)list=row();String label=TypingLayouts.by(code).label;key(list,label,"Use "+label,1,44,mod(),13,()->useLayout(code));}
            LinearLayout r=row();key(r,"System keyboards","Choose system keyboard",1,44,normal(),13,this::picker);key(r,"Back","Close layout selector",1,44,normal(),13,()->{chooseLayout=false;render();});
        }else if(!altLetters.isEmpty()&&!pad){LinearLayout r=row();altLetters.codePoints().forEach(cp->{String a=new String(Character.toChars(cp));key(r,a,a,1,48,normal(),21,()->{altLetters="";text(TypingLayouts.key(a,shift,typing));});});key(r,"×","Cancel alternates",1,48,mod(),16,()->{altLetters="";render();});
        }else if(pad){
            LinearLayout center=row();center.setGravity(Gravity.CENTER);
            Glyph voiceButton=new Glyph(this,live==null?"mic":"stop",onPrimary(),37);action(voiceButton,live==null?"Start offline dictation":"Finish dictation",primary(),40,this::mic);center.addView(voiceButton,new LinearLayout.LayoutParams(dp(80),dp(80)));microphone=voiceButton;
            LinearLayout edits=row();View del=glyph(edits,"back","Delete",1,46,mod(),fg(),20,this::erase);repeat(del);key(edits,"Space","Insert space",1.5f,46,normal(),14,()->text(" "));key(edits,fa?"،":",","Comma",1,46,normal(),18,()->text(fa?"،":","));key(edits,".","Full stop",1,46,normal(),18,()->text("."));glyph(edits,"enter","Enter or editor action",1,46,mod(),fg(),20,this::enter);
            LinearLayout foot=row();key(foot,"←","Move cursor left",.7f,44,board(),16,()->cursor(21));key(foot,"→","Move cursor right",.7f,44,board(),16,()->cursor(22));
            key(foot,"🌐","Choose system keyboard",1,38,board(),16,this::picker);
            key(foot,live==null?"Tap to dictate":live.stopping()?"Finishing…":"Tap to finish","Dictation control",3,38,board(),15,this::mic);
            key(foot,"Language","Choose voice language",1.3f,38,board(),12,this::settings);
        } else if(tools){
            LinearLayout opts=row();key(opts,"Settings","Settings",1,44,mod(),14,this::settings);key(opts,"Voice only","Use voice pad",1,44,mod(),14,this::changeMode);key(opts,"Layouts","Choose a typing layout",1,44,mod(),15,this::layoutPicker);
            LinearLayout arrows=row();for(int j=0;j<4;j++){final int code=new int[]{21,19,20,22}[j];key(arrows,new String[]{"←","↑","↓","→"}[j],"Move cursor",1,42,normal(),19,()->{cancel(false,true);sendDownUpKeyEvents(code);});}
            LinearLayout actions=row();for(int j=0;j<4;j++){final int id=new int[]{android.R.id.selectAll,android.R.id.cut,android.R.id.copy,android.R.id.paste}[j];String name=new String[]{"Select all","Cut","Copy","Paste"}[j];key(actions,name,name,1,42,normal(),14,()->editorAction(id));}
            LinearLayout bottom=row();key(bottom,"Undo","Undo",1,42,mod(),14,()->editorAction(android.R.id.undo));key(bottom,"Redo","Redo",1,42,mod(),14,()->editorAction(android.R.id.redo));key(bottom,"ABC","Return to typing",1,42,mod(),14,()->{tools=false;render();});
        } else {
            if(mode==0&&store!=null&&store.prefs.getBoolean("numberRow",false)){LinearLayout nums=row();String seq=fa?"۱۲۳۴۵۶۷۸۹۰":"1234567890";for(char ch:seq.toCharArray())key(nums,""+ch,""+ch,1,h-8,normal(),17,()->text(""+ch));}
            String[][] letters=mode==0?TypingLayouts.by(typing).rows:KeyboardLogic.rows(fa,mode);
            for(int i=0;i<letters.length;i++){
                LinearLayout r=row();
                if(i==1&&mode==0)pad(r,.5f);
                if(i==2&&mode==0)glyph(r,caps?"caps":"shift","Shift",1.5f,h,mod(),fg(),23,this::shift);
                for(String raw:letters[i]){String s=mode==0?TypingLayouts.key(raw,shift,typing):raw;TextView v=key(r,s,s,1,h,normal(),mode==0?21:18,()->text(s));String variants=mode==0?TypingLayouts.accents(raw):"";if(!variants.isEmpty())v.setOnLongClickListener(held->{altLetters=variants;render();return true;});}
                if(i==1&&mode==0)pad(r,.5f);
                if(i==2){View del=glyph(r,"back","Delete",1.5f,h,mod(),fg(),21,this::erase);repeat(del);}
            }
            LinearLayout bot=row();
            key(bot,mode==0?"?123":mode==1?"=\\<":"ABC","Symbols and letters",1.4f,h,mod(),14,()->{cancel(false,true);mode=mode==0?1:mode==1?2:0;render();});
            TextView comma=key(bot,fa?"،":",","Comma • hold for emoji",.83f,h,mod(),20,()->text(fa?"،":","));comma.setOnLongClickListener(v->{cancel(false,true);mode=3;render();return true;});
            View globe=glyph(bot,"globe","Switch typing language • hold for system keyboards",.93f,h,mod(),fg(),20,this::changeLayout);globe.setOnLongClickListener(v->{picker();return true;});
            TextView space=key(bot,TypingLayouts.by(typing).label.split(" · ")[0],"Space • hold to choose typing layout",4.35f,h,normal(),15,()->text(" "));space.setOnLongClickListener(v->{layoutPicker();return true;});
            TextView period=key(bot,".","Period • hold for Persian half space",.83f,h,mod(),20,()->text("."));period.setOnLongClickListener(v->{text(fa?"\u200c":"?");return true;});
            glyph(bot,"enter","Enter or editor action",1.45f,h,mod(),fg(),22,this::enter);
        }
        if(microphone!=null){microphone.setEnabled(!protectedField());microphone.setAlpha(protectedField()?.4f:1f);}
    }
    private void shift(){if(fa){text("ٔ");return;}long now=SystemClock.elapsedRealtime();if(now-lastShift<360){caps=!caps;shift=caps;}else{caps=false;shift=!shift;}lastShift=now;render();}
    private void editorAction(int action){cancel(false,true);InputConnection c=getCurrentInputConnection();if(c!=null&&!(protectedField()&&(action==android.R.id.cut||action==android.R.id.copy)))c.performContextMenuAction(action);}
    private void repeat(View b){
        final Runnable[] r=new Runnable[1];r[0]=()->{if(b.isPressed()&&b.isAttachedToWindow()){erase();main.postDelayed(r[0],65);}};
        b.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)main.postDelayed(r[0],430);else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)main.removeCallbacks(r[0]);return false;});
    }
}
