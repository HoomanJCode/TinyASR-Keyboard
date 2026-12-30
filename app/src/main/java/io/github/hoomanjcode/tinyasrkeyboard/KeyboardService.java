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
import java.util.Locale;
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
    private SpeechMode speech, currentTake;
    private boolean filesReady;
    private String layoutWarning="";
    private boolean showing, fa, shift, caps, tools, working;
    private int mode,generation;private String typing="en";private boolean chooseLayout;private String altLetters="";
    private long lastShift;
    private String note="";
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
    @Override public void onCreate(){super.onCreate();try{store=new ModelStore(this);}catch(Exception e){note="Catalog unavailable";}}
    @Override public View onCreateInputView(){surface=new LinearLayout(this);surface.setOrientation(1);surface.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);render();return surface;}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public void onStartInput(EditorInfo e,boolean restart){
        super.onStartInput(e,restart);
        boolean same=restart&&live!=null&&owner==getCurrentInputConnection()&&editorAtStart!=null&&e!=null&&
            TextUtils.equals(editorAtStart.packageName,e.packageName)&&editorAtStart.fieldId==e.fieldId&&!KeyboardLogic.password(e.inputType);
        if(!same){cancel(false,false);shift=false;caps=false;mode=0;tools=chooseLayout=false;altLetters="";}
    }
    @Override public void onStartInputView(EditorInfo e,boolean restart){super.onStartInputView(e,restart);showing=true;if(live==null){note=layoutWarning="";refreshSpeech();syncLayout();}render();}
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
        live=null;currentTake=null;composition=null;owner=null;editorAtStart=null;note="";
    }
    private void settings(){openSettings(false);}
    private void manageSpeech(){openSettings(true);}
    private void openSettings(boolean languages){
        if(live!=null){Toast.makeText(this,"Finish dictation before opening settings",Toast.LENGTH_SHORT).show();return;}
        Intent i=new Intent(this,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if(languages)i.putExtra("page","voice-language");
        try{startActivity(i);}catch(RuntimeException e){note="Open TinyASR Keyboard from your apps";render();}}
    private void picker(){
        if(live!=null){Toast.makeText(this,"Finish dictation before switching keyboards",Toast.LENGTH_SHORT).show();return;}
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
    }
    private java.util.List<String> layouts(){return TypingLayouts.sanitize(store==null?"en":store.prefs.getString("typingLayouts","en,fa"));}
    private void refreshSpeech(){
        if(store==null)return;
        speech=store.speechMode();
        filesReady=store.ready(store.plan(speech.routes()));
    }
    private void selectMode(SpeechMode choice){
        store.setMode(choice);
        refreshSpeech();
        if(live==null)note="";
        layoutWarning="";
    }
    private void cycleSpeech(){
        if(speech==null||speech.selected.size()==1){manageSpeech();return;}
        selectMode(speech.next());
        render();
        surface.announceForAccessibility((live==null?"Speech ":"Next dictation ")+speechName(speech)
                +(filesReady?"":", download required"));
    }
    private void syncLayout(){
        java.util.List<String> list=layouts();
        typing=store==null?"en":store.prefs.getString("typingActive",store.prefs.getBoolean("persianText",false)?"fa":"en");
        if(!list.contains(typing))setLayout(list.get(0));
        fa=TypingLayouts.by(typing).rtl;
    }
    private void setLayout(String id){
        boolean changed=!typing.equals(id);
        typing=id;
        fa=TypingLayouts.by(id).rtl;
        if(store==null)return;
        store.prefs.edit().putString("typingActive",id).apply();
        if(!changed||speech==null||speech.automatic())return;
        SpeechMode match=speech.follow(id,code->store.ready(store.plan(java.util.Collections.singletonList(code))));
        if(match!=speech){selectMode(match);return;}
        String reason=speech.match(id)==null?" voice unavailable":" needs download";
        if(live==null)note="";
        layoutWarning=id.toUpperCase(Locale.ROOT)+reason;
        Toast.makeText(this,layoutWarning+" · Keeping "+speech.label(),Toast.LENGTH_SHORT).show();
    }
    private void useLayout(String id){
        mode=0;caps=shift=chooseLayout=tools=false;altLetters="";
        setLayout(id);
        render();
    }
    private void changeLayout(){java.util.List<String> l=layouts();if(l.size()==1){layoutPicker();return;}useLayout(l.get((l.indexOf(typing)+1)%l.size()));}
    private void layoutPicker(){chooseLayout=true;altLetters="";render();}
    private void cursor(int key){cancel(false,true);sendDownUpKeyEvents(key);render();}
    private void changeMode(){tools=chooseLayout=false;altLetters="";if(store!=null)store.prefs.edit().putBoolean("voiceOnly",!voiceOnly()).apply();render();}
    private void text(String s){if(live!=null)cancel(false,true);InputConnection c=getCurrentInputConnection();if(c!=null)c.commitText(s,1);if(shift&&!caps)shift=false;note=layoutWarning="";render();}
    private void erase(){
        if(live!=null){cancel(false,true);render();}
        InputConnection c=getCurrentInputConnection();if(c==null)return;
        if(protectedField()){sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);return;}
        CharSequence selected=c.getSelectedText(0);if(selected!=null&&selected.length()>0)c.commitText("",1);else{CharSequence before=c.getTextBeforeCursor(192,0);if(before==null||before.length()==0){c.deleteSurroundingTextInCodePoints(1,0);return;}String str=before.toString();android.icu.text.BreakIterator bi=android.icu.text.BreakIterator.getCharacterInstance();bi.setText(str);int end=bi.last(),start=bi.previous();if(start==android.icu.text.BreakIterator.DONE)c.deleteSurroundingTextInCodePoints(1,0);else c.deleteSurroundingText(end-start,0);}
    }
    private void enter(){
        if(live!=null){cancel(false,true);render();}InputConnection c=getCurrentInputConnection();EditorInfo e=getCurrentInputEditorInfo();if(c==null||e==null)return;
        if(!sendDefaultEditorAction(true))c.commitText("\n",1);
    }
    private void mic(){
        if(live!=null){if(!live.stopping()){live.stop();note="Finishing · "+currentTake.label();render();}return;}
        if(working){note="Finishing previous session…";updateHint();return;}
        if(!showing||protectedField())return;
        if(store==null||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){settings();return;}
        SpeechMode active=store.speechMode();
        ModelStore.Plan plan=store.plan(active.routes());
        if(!store.ready(plan)){settings();return;}
        InputConnection c=getCurrentInputConnection();if(c==null)return;
        CharSequence selected=c.getSelectedText(0);if(selected!=null&&selected.length()>0){note="Place the cursor before dictating";render();return;}
        currentTake=active;layoutWarning="";
        final int id=++generation;owner=c;editorAtStart=getCurrentInputEditorInfo();
        CharSequence left=c.getTextBeforeCursor(1,0);boolean space=left!=null&&left.length()>0&&!Character.isWhitespace(left.charAt(left.length()-1));
        String language=active.routes().get(0);String listening=active.label();if(language.startsWith("zh")||language.startsWith("ja")||language.startsWith("yue"))space=false;
        composition=new VoiceComposition(new VoiceComposition.Editor(){
            public boolean compose(String s){return c.setComposingText(s,1);}
            public boolean commit(String s){return c.commitText(s,1);}
            public boolean finish(){return c.finishComposingText();}
        },space);
        live=new LiveDictation(store,plan,new LiveDictation.Listener(){
            public void level(int rate,double db){main.post(()->{if(!owns(id)||live.stopping())return;note="Listening · "+listening+(db < -62?" · low signal":"");updateHint();});}
            public void partial(String s){main.post(()->{if(!owns(id))return;boolean supported=composition.preview(s);if(!supported&&!live.stopping())note="Preview: "+s;updateHint();});}
            public void done(String s,String error,String diagnostics){main.post(()->{
                working=false;
                if(!owns(id)){if(generation==id)cancel(false,false);if(showing)render();return;}
                boolean inserted=composition.finish(s);if(store.prefs.getBoolean("developerMode",false))store.prefs.edit().putString("lastCaptureSummary",diagnostics).apply();
                note=error!=null?error:!inserted?"Editor did not accept dictation. Try the test field in Settings.":"";
                live=null;currentTake=null;owner=null;composition=null;editorAtStart=null;render();
                if(error!=null)Toast.makeText(KeyboardService.this,error,Toast.LENGTH_LONG).show();
            });}
        });
        LiveDictation run=live;working=true;note="Preparing microphone…";render();worker.execute(run::run);
    }
    private boolean needsPermission(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED;}
    private String info(){
        if(protectedField())return "Private · mic off";
        if(!layoutWarning.isEmpty()&&live==null&&note.isEmpty())return layoutWarning;
        if(!note.isEmpty())return note;
        if(speech==null)return "Catalog unavailable";
        if(!filesReady)return "Download files";
        return needsPermission()?"Allow mic":"Ready";
    }
    private void updateHint(){
        if(hint==null)return;
        String status=info();
        if(!TextUtils.equals(hint.getText(),status))hint.setText(status);
    }
    private String speechName(SpeechMode mode){
        if(!mode.automatic())return ModelStore.display(mode.id);
        StringBuilder label=new StringBuilder("Auto");
        for(String code:mode.selected)label.append(", ").append(ModelStore.display(code));
        return label.toString();
    }
    private String micLabel(){
        if(protectedField())return "Microphone disabled in private fields";
        if(live!=null)return (live.stopping()?"Finishing, ":"Finish dictation, ")+speechName(currentTake);
        if(speech==null||!filesReady)return "Open speech downloads in settings";
        if(needsPermission())return "Open settings to allow microphone";
        return "Start dictation, "+speechName(speech);
    }
    private View toolbarButton(LinearLayout bar,String icon,String label,boolean accent,Runnable fn){
        Glyph v=new Glyph(this,icon,accent?onPrimary():fg(),22);
        action(v,label,accent?primary():board(),24,fn);
        bar.addView(v,new LinearLayout.LayoutParams(dp(48),dp(48)));
        return v;
    }
    private void fit(TextView text,int minimum,float preferred){
        int min=dp(minimum);
        int max=dp(preferred*Math.min(1.5f,getResources().getConfiguration().fontScale));
        text.setAutoSizeTextTypeUniformWithConfiguration(min,Math.max(min+1,max),1,android.util.TypedValue.COMPLEX_UNIT_PX);
    }
    private void speechChip(LinearLayout bar){
        if(speech==null)return;
        boolean pending=currentTake!=null&&!currentTake.id.equals(speech.id);
        boolean multiple=speech.selected.size()>1;
        String description=(pending?"Next dictation, ":"Speech, ")+speechName(speech)
                +(filesReady?"":", download required")
                +(multiple?", tap for "+speechName(speech.next()):"")
                +(live!=null?", finish before managing languages":multiple?", hold to manage languages":", manage speech languages");
        LinearLayout chip=new LinearLayout(this);
        chip.setGravity(Gravity.CENTER);
        action(chip,description,mod(),24,this::cycleSpeech);
        if(live==null)chip.setOnLongClickListener(v->{manageSpeech();return true;});
        else if(!multiple)chip.setEnabled(false);
        TextView label=new TextView(this);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        label.setTextDirection(View.TEXT_DIRECTION_LTR);
        label.setTextColor(fg());label.setGravity(Gravity.CENTER);label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setMaxLines(2);label.setText((pending?"Next ":"")+speech.label());
        fit(label,10,14);
        chip.setPadding(dp(6),0,dp(6),0);
        chip.addView(label,new LinearLayout.LayoutParams(0,-1,1));
        chip.addView(new Glyph(this,multiple?"cycle":"settings",fg(),17),new LinearLayout.LayoutParams(dp(24),dp(32)));
        int available=getResources().getConfiguration().screenWidthDp-(voiceOnly()&&!chooseLayout?110:158);
        int desired=pending||speech.label().length()>5?136:86;
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(Math.max(64,Math.min(available,desired))),dp(48));
        params.setMargins(dp(3),0,dp(4),0);
        bar.addView(chip,params);
    }
    private void toolbar(boolean pad){
        if(speech==null)refreshSpeech();
        LinearLayout bar=row();
        boolean back=tools||chooseLayout||!altLetters.isEmpty();
        toolbarButton(bar,pad||back?"keyboard":"tools",back?"Close panel":pad?"Show typing keyboard":"Expand tools",false,()->{
            if(back){tools=chooseLayout=false;altLetters="";render();}
            else if(pad)changeMode();
            else{tools=true;render();}
        });
        if(live==null)toolbarButton(bar,"settings","Keyboard settings",false,this::settings);
        else toolbarButton(bar,"close","Discard dictation",false,()->{cancel(true,true);render();});
        Configuration config=getResources().getConfiguration();
        boolean separate=config.screenWidthDp<360||config.fontScale>1.25f||live!=null||!layoutWarning.isEmpty()||note.length()>18;
        hint=new TextView(this);
        hint.setGravity(Gravity.CENTER);hint.setTextColor(fg());hint.setTextSize(12);
        hint.setMaxLines(2);hint.setEllipsize(TextUtils.TruncateAt.END);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if(separate)pad(bar,1);else add(bar,hint,1,48,0);
        updateHint();
        speechChip(bar);
        if(!pad)microphone=toolbarButton(bar,live==null?"mic":"stop",micLabel(),true,this::mic);
        if(separate){
            surface.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);r.setOrientation(0);surface.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private void add(LinearLayout r,View v,float weight,int h,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),weight);p.setMargins(dp(margin),dp(2),dp(margin),dp(2));r.addView(v,p);}
    private void pad(LinearLayout r,float w){add(r,new View(this),w,1,0);}
    private void action(View v,String desc,int color,int radius,Runnable fn){
        v.setContentDescription(desc);v.setFocusable(true);v.setClickable(true);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo node){
                super.onInitializeAccessibilityNodeInfo(host,node);
                node.setClassName(Button.class.getName());
            }
        });
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(dark()?0x44ffffff:0x23000000),shape(color,radius),null));
        v.setOnClickListener(x->{if(store==null||store.prefs.getBoolean("haptic",true))x.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);fn.run();});
    }
    private View glyph(LinearLayout r,String icon,String desc,float weight,int h,int color,int ink,int size,Runnable fn){
        Glyph v=new Glyph(this,icon,ink,size);action(v,desc,color,icon.equals("enter")?22:14,fn);add(r,v,weight,h,2);return v;
    }
    private TextView key(LinearLayout r,String txt,String desc,float w,int h,int color,float size,Runnable fn){
        TextView v=new TextView(this);v.setGravity(Gravity.CENTER);v.setMaxLines(1);v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        fit(v,9,size);
        v.setTextColor(fg());v.setText(txt);v.setIncludeFontPadding(false);action(v,desc,color,7,fn);v.setElevation(dp(.8f));add(r,v,w,h,2);return v;
    }
    private void tool(LinearLayout row,String name,String description,int height,int color,boolean enabled,Runnable fn){
        TextView cell=new TextView(this);
        cell.setGravity(Gravity.CENTER);
        cell.setText(name);
        cell.setMaxLines(2);
        cell.setTextColor(fg());
        cell.setIncludeFontPadding(false);
        int size=name.length()==1?22:14;
        fit(cell,10,size);
        action(cell,description,color,13,fn);
        cell.setEnabled(enabled);
        cell.setAlpha(enabled?1:.42f);
        add(row,cell,1,height,2);
    }
    private void expandedTools(int height){
        int h=Math.min(54,height);
        boolean idle=live==null;
        LinearLayout shortcuts=row();
        tool(shortcuts,"Voice only","Show Voice Only pad",h,mod(),store!=null,this::changeMode);
        tool(shortcuts,"Layouts","Choose a typing layout",h,mod(),true,this::layoutPicker);
        tool(shortcuts,"Speech","Manage speech languages",h,mod(),idle,this::manageSpeech);
        tool(shortcuts,"Emoji","Show emoji keys",h,mod(),true,()->{mode=3;tools=false;render();});

        LinearLayout arrows=row();
        int[] codes={KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT};
        String[] directions={"left","up","down","right"};
        for(int i=0;i<codes.length;i++){
            int code=codes[i];
            tool(arrows,"←↑↓→".substring(i,i+1),"Move cursor "+directions[i],h,normal(),idle,()->cursor(code));
        }
        LinearLayout edits=row();
        boolean export=idle&&!protectedField();
        tool(edits,"Select all","Select all",h,normal(),idle,()->editorAction(android.R.id.selectAll));
        tool(edits,"Cut","Cut selection",h,normal(),export,()->editorAction(android.R.id.cut));
        tool(edits,"Copy","Copy selection",h,normal(),export,()->editorAction(android.R.id.copy));
        tool(edits,"Paste","Paste",h,normal(),idle,()->editorAction(android.R.id.paste));

        LinearLayout bottom=row();
        tool(bottom,"Undo","Undo",h,mod(),idle,()->editorAction(android.R.id.undo));
        tool(bottom,"Redo","Redo",h,mod(),idle,()->editorAction(android.R.id.redo));
        tool(bottom,"System","Choose system keyboard",h,mod(),idle,this::picker);
        tool(bottom,"ABC","Return to letters",h,mod(),true,()->{mode=0;tools=false;render();});
    }
    private void render(){
        if(surface==null)return;surface.removeAllViews();hint=null;microphone=null;surface.setPadding(dp(3),dp(3),dp(3),dp(4));surface.setBackgroundColor(board());
        int normalH=store==null?48:store.prefs.getInt("height",48);
        int h=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE?Math.min(37,normalH):normalH;
        boolean pad=voiceOnly();
        toolbar(pad&&!chooseLayout);
        if(chooseLayout){
            LinearLayout list=null;int idx=0;for(String code:layouts()){if(idx++%(h<40?4:3)==0)list=row();String label=TypingLayouts.by(code).label;
                tool(list,label.split(" · ")[0],"Use "+label,Math.min(h,48),code.equals(typing)?normal():mod(),true,()->useLayout(code));}
            LinearLayout r=row();
            tool(r,"System","Choose system keyboard",Math.min(h,48),normal(),live==null,this::picker);
            tool(r,"Back","Close layout selector",Math.min(h,48),normal(),true,()->{chooseLayout=false;render();});
        }else if(!altLetters.isEmpty()&&!pad){LinearLayout r=row();altLetters.codePoints().forEach(cp->{String a=new String(Character.toChars(cp));key(r,a,a,1,48,normal(),21,()->{altLetters="";text(TypingLayouts.key(a,shift,typing));});});key(r,"×","Cancel alternates",1,48,mod(),16,()->{altLetters="";render();});
        }else if(pad){
            LinearLayout center=row();center.setGravity(Gravity.CENTER);
            Glyph voiceButton=new Glyph(this,live==null?"mic":"stop",onPrimary(),37);action(voiceButton,micLabel(),primary(),40,this::mic);center.addView(voiceButton,new LinearLayout.LayoutParams(dp(80),dp(80)));microphone=voiceButton;
            LinearLayout edits=row();View del=glyph(edits,"back","Delete",1,46,mod(),fg(),20,this::erase);repeat(del);key(edits,"Space","Insert space",1.5f,46,normal(),14,()->text(" "));key(edits,fa?"،":",","Comma",1,46,normal(),18,()->text(fa?"،":","));key(edits,".","Full stop",1,46,normal(),18,()->text("."));glyph(edits,"enter","Enter or editor action",1,46,mod(),fg(),20,this::enter);
            LinearLayout foot=row();key(foot,"←","Move cursor left",.7f,44,board(),16,()->cursor(21));key(foot,"→","Move cursor right",.7f,44,board(),16,()->cursor(22));
            TextView system=key(foot,"System","Choose system keyboard",1.2f,48,board(),14,this::picker);
            system.setEnabled(live==null);system.setAlpha(live==null?1:.42f);
            key(foot,"Layouts","Choose typing layout",1.2f,48,board(),14,this::layoutPicker);
        } else if(tools){
            expandedTools(h);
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
            key(bot,mode==0?"?123":mode==1?"=\\<":"ABC","Symbols and letters",1.4f,h,mod(),14,()->{mode=mode==0?1:mode==1?2:0;render();});
            TextView comma=key(bot,fa?"،":",","Comma • hold for emoji",.83f,h,mod(),20,()->text(fa?"،":","));comma.setOnLongClickListener(v->{mode=3;render();return true;});
            View globe=glyph(bot,"globe","Switch typing language • hold for system keyboards",.93f,h,mod(),fg(),20,this::changeLayout);globe.setOnLongClickListener(v->{picker();return true;});
            TextView space=key(bot,TypingLayouts.by(typing).label.split(" · ")[0],"Space • hold to choose typing layout",4.35f,h,normal(),15,()->text(" "));space.setOnLongClickListener(v->{layoutPicker();return true;});
            TextView period=key(bot,".","Period • hold for Persian half space",.83f,h,mod(),20,()->text("."));period.setOnLongClickListener(v->{text(fa?"\u200c":"?");return true;});
            glyph(bot,"enter","Enter or editor action",1.45f,h,mod(),fg(),22,this::enter);
        }
        if(microphone!=null){
            boolean available=!protectedField()&&(live==null||!live.stopping());
            microphone.setEnabled(available);
            microphone.setAlpha(available?1f:.4f);
        }
    }
    private void shift(){if(fa){text("ٔ");return;}long now=SystemClock.elapsedRealtime();if(now-lastShift<360){caps=!caps;shift=caps;}else{caps=false;shift=!shift;}lastShift=now;render();}
    private void editorAction(int action){
        if(live!=null||protectedField()&&(action==android.R.id.cut||action==android.R.id.copy))return;
        InputConnection c=getCurrentInputConnection();
        note=c!=null&&c.performContextMenuAction(action)?"":"Action unavailable";
        updateHint();
    }
    private void repeat(View b){
        final Runnable[] r=new Runnable[1];r[0]=()->{if(b.isPressed()&&b.isAttachedToWindow()){erase();main.postDelayed(r[0],65);}};
        b.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)main.postDelayed(r[0],430);else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)main.removeCallbacks(r[0]);return false;});
    }
}
