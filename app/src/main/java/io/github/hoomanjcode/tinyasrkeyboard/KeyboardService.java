package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import android.text.InputType;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One visible editor, one session, one owned composing region. Never record in the background. */
public final class KeyboardService extends InputMethodService {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private ModelStore store;
    private LinearLayout surface;
    // A page belongs to the visible editor. It is independent of speech mode and capture.
    private enum Page { VOICE, TYPING, NUMBERS }
    private Page page=Page.VOICE;
    private int routedType,routedField;
    private boolean routedPrivate;
    private String routedPackage;
    private boolean pref(String key,boolean fallback){
        return store==null?fallback:store.prefs.getBoolean(key,fallback);
    }
    private boolean sameField(EditorInfo e){
        return e!=null&&showing&&routedField==e.fieldId&&routedType==e.inputType&&
                routedPrivate==protectedField()&&java.util.Objects.equals(routedPackage,e.packageName);
    }
    private int symbolPage(){
        if(!pref("keepSymbols",true))return 0;
        if(mode==1||mode==2)return mode;
        return panelOpen()?returnSymbols:0;
    }
    private int inputType(){
        EditorInfo info=getCurrentInputEditorInfo();
        return info==null?0:info.inputType;
    }
    private Page initialPage(){
        int type=inputType();
        if(NumberPad.requested(type))return Page.NUMBERS;
        return KeyboardLogic.password(type)||pref("openTyping",false)||
                (getCurrentInputEditorInfo()!=null&&protectedField()&&!TermuxInput.terminal(getCurrentInputEditorInfo()))?Page.TYPING:Page.VOICE;
    }
    private boolean padShortcut(){
        return NumberPad.requested(inputType())||store==null||store.prefs.getBoolean(NumberPad.SHORTCUT,true);
    }
    private boolean editing,resizing,theming,clipboard;
    private int pinCount;
    private TextView speechChip,clipLabel;
    private ClipboardManager clipboardManager;
    private RecentClip suggestion;
    private long dismissed,clipRevision;
    private boolean collectNext;
    private final ClipHistory history=new ClipHistory();
    private final Runnable expireHistory=this::expireHistory;
    private final ArrayList<TextView> historyLabels=new ArrayList<>();
    private boolean watching;
    private final Runnable expireClip=this::expireCurrent;
    private void expireCurrent(){
        if(pressed(surface)){main.postDelayed(expireClip,60);return;}
        hideClip();
    }
    private final Runnable pendingClipRefresh=this::refreshClip;
    private final ClipboardManager.OnPrimaryClipChangedListener onClip=()->{
        clipRevision++;
        dismissed=0;
        collectNext=watching&&canSuggest()&&historyEnabled();
        refreshClip();
    };
    private View microphone;
    // Reuse static key and tool rows only within the same editor. No cache contains user text.
    private final android.util.LruCache<String,LinearLayout[]> rows=new android.util.LruCache<>(2);
    private final android.util.LruCache<String,LinearLayout[]> grid=new android.util.LruCache<>(1);
    private final android.util.LruCache<java.util.List<String>,ModelStore.Plan> plans=new android.util.LruCache<>(4);
    private void clearCaches(){rows.evictAll();grid.evictAll();plans.evictAll();}
    private SpeechMode speech;
    private EditorDraft draft;
    private TermuxInput terminal;
    private TermuxReview review;
    private boolean inline;
    private boolean filesReady;
    private boolean showing, fa, shift, caps, tools;
    private int mode,generation;private String typing="en";private boolean chooseLayout;private String altLetters="";
    private long lastShift=-1000;
    private LiveDictation live,nextTake,enterAfter;
    private static final Object ENTER=new Object();
    private int originalAction,originalType,originalField;
    private final Object microphoneGate=new Object();
    private final NativeSpeech.Model weights=new NativeSpeech.Model();
    private final Runnable expire=()->worker.execute(weights::close);
    private void releaseWeights(){
        main.removeCallbacks(expire);
        if(!worker.isShutdown())worker.execute(weights::close);
    }
    private LiveDictation capturing(){return nextTake==null?live:nextTake;}
    private RecordingBar recording;
    private InputConnection owner;
    private EditorInfo editorAtStart;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private boolean dark(){int t=store==null?0:store.prefs.getInt("theme",0);return t==2||(t==0&&(getResources().getConfiguration().uiMode&48)==32);}
    private int board(){return dark()?0xff232832:0xffe8eef5;}private int normal(){return dark()?0xff353d4a:0xffffffff;}
    private int mod(){return dark()?0xff414f65:0xffd2dfed;}private int fg(){return dark()?0xffedf2fa:0xff21313e;}
    private int primary(){return dark()?0xffa8d5ff:0xffb4d8fa;}
    private GradientDrawable shape(int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){if(writing!=null)dismissWriting();releaseLanguage();stopClips();clearHistory();abort();}
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if(key!=null&&(key.startsWith("ai.checked.")||key.startsWith("ai.damaged.")))return;
        if(key==null||key.startsWith("ai.")){
            releaseLanguage();
            grid.evictAll();
            if(live==null&&showing&&surface!=null)render();
        }
        if(TermuxInput.PREFERENCE.equals(key)){
            if(terminal!=null)abort();
            else if(live==null&&showing&&TermuxInput.terminal(getCurrentInputEditorInfo()))render();
        }
        if(NumberPad.SHORTCUT.equals(key)||"mirrorVoice".equals(key)){
            rows.evictAll();
            if(page==Page.NUMBERS&&!padShortcut())page=initialPage();
            if(showing&&surface!=null)render();
        }
        if("clipboardActions".equals(key)||ClipHistory.KEY.equals(key)){
            if(!clipboardEnabled()||!pref(ClipHistory.KEY,false))clearHistory();
            if(!clipboardEnabled())clipboard=false;
            stopClips();
            watchClips();
        }
        if(("keyBorders".equals(key)||"clipboardActions".equals(key)||ClipHistory.KEY.equals(key))&&live==null&&showing&&surface!=null)render();
        if(key==null||key.startsWith("pack:")||key.startsWith("speech")||
                key.equals("liveTyping")||key.equals("voiceLanguage")||key.equals("recognitionMic"))abort();
    };
    @Override public void onCreate(){
        super.onCreate();
        clipboardManager=getSystemService(ClipboardManager.class);
        try{
            store=new ModelStore(this);
            language=new LanguageSettings(this,store.prefs);
            runner=new LanguageRunner(this,main,worker,language);
            store.prefs.registerOnSharedPreferenceChangeListener(changed);
        }
        catch(Exception e){store=null;}
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff,filter);
    }
    @Override public View onCreateInputView(){
        stopClips();
        clearTake();
        clearCaches();
        page=initialPage();
        closePanels();
        surface=new LinearLayout(this){
            @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                super.onSizeChanged(w,h,oldW,oldH);
                if(w!=oldW&&w>0&&(oldW>0||Math.abs(w-dp(getResources().getConfiguration().screenWidthDp))>2))
                    post(()->{if(surface==this&&isAttachedToWindow())render();});
            }
            @Override protected void onDetachedFromWindow(){
                if(surface==this){releaseLanguage();stopClips();clearTake();}
                super.onDetachedFromWindow();
            }
            @Override public void onVisibilityAggregated(boolean visible){
                super.onVisibilityAggregated(visible);
                if(visible&&surface==this&&showing)post(KeyboardService.this::watchClips);
                if(!visible&&surface==this&&showing){
                    boolean hadClip=suggestion!=null||writing!=null;
                    releaseLanguage();
                    stopClips();
                    boolean changed=hadClip||page!=initialPage()||panelOpen()||mode!=0;
                    page=initialPage();
                    closePanels();
                    boolean wasActive=live!=null;
                    abort();
                    if(!wasActive&&changed)post(()->{if(surface==this&&showing&&isAttachedToWindow())render();});
                }
            }
        };
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        surface.setMotionEventSplittingEnabled(true);
        render();
        return surface;
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public void onStartInput(EditorInfo e,boolean restart){
        releaseLanguage();stopClips();if(!restart||!sameField(e))dismissed=0;
        clearTake();
        clearCaches();
        super.onStartInput(e,restart);
        boolean same=restart&&sameField(e);
        int symbols=same?symbolPage():0;
        if(!same)page=initialPage();
        routedType=inputType();
        routedField=e==null?0:e.fieldId;
        routedPackage=e==null?null:e.packageName;
        routedPrivate=protectedField();
        shift=caps=false;
        lastShift=-1000;
        closePanels();
        mode=symbols;
        // onStartInputView follows for the visible keyboard and performs the layout once.
    }
    @Override public void onStartInputView(EditorInfo e,boolean restart){
        stopClips();
        clearTake();
        super.onStartInputView(e,restart);
        boolean same=restart&&sameField(e);
        int symbols=same?symbolPage():0;
        if(!same)page=initialPage();
        showing=true;
        closePanels();
        mode=symbols;
        refreshSpeech();
        syncLayout();
        render();
        watchClips();
    }
    private void hidden(){showing=false;releaseLanguage();stopClips();page=Page.VOICE;closePanels();clearTake();clearCaches();}
    // InputMethodService defaults can call finishComposingText. Termux flushes that to the PTY.
    private boolean terminalConnection(){
        return terminal!=null||TermuxInput.terminal(getCurrentInputEditorInfo());
    }
    @Override public void onFinishInputView(boolean finishing){
        boolean skipFlush=terminalConnection();
        hidden();
        if(!skipFlush)super.onFinishInputView(finishing);
    }
    @Override public void onFinishCandidatesView(boolean finishing){
        if(!terminalConnection())super.onFinishCandidatesView(finishing);
    }
    @Override public void onWindowHidden(){hidden();super.onWindowHidden();}
    @Override public void onFinishInput(){
        boolean skipFlush=terminalConnection();
        hidden();
        if(!skipFlush)super.onFinishInput();
    }
    @Override public void onUnbindInput(){hidden();super.onUnbindInput();}
    @Override public void onConfigurationChanged(Configuration config){hidden();super.onConfigurationChanged(config);}
    @Override public void onLowMemory(){if(writing!=null)dismissWriting();releaseLanguage();dropTypingData();abort();clearCaches();super.onLowMemory();}
    @Override public void onTrimMemory(int level){
        if(writing!=null)dismissWriting();
        releaseLanguage();
        if(level>=TRIM_MEMORY_RUNNING_LOW){dropTypingData();abort();clearCaches();}
        super.onTrimMemory(level);
    }
    @Override public void onDestroy(){
        hidden();clearHistory();
        unregisterReceiver(screenOff);
        if(store!=null)store.prefs.unregisterOnSharedPreferenceChangeListener(changed);
        lexiconWorker.shutdownNow();
        worker.shutdown(); // drain cancellation and the final native release on the owning thread
        super.onDestroy();
    }
    @Override public void onUpdateSelection(int os,int oe,int ns,int ne,int start,int end){
        super.onUpdateSelection(os,oe,ns,ne,start,end);
        if(live==null){
            if(writing!=null&&(start>=0||end>=0||!writing.valid()))dismissWriting();
            if(start>=0||end>=0)clearWords();
            else if(os!=ns||oe!=ne)queueWords();
        }
        if(terminal!=null&&(ns!=os||ne!=oe||start>=0||end>=0))abort();
        else if(draft!=null&&!draft.selection(ns,ne,start,end))abort();
    }
    private boolean protectedField(){
        EditorInfo e=getCurrentInputEditorInfo();
        return e==null||RecentClip.maskedField(e)||(e.inputType&15)==0||
                (e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
    }
    // This exception is for dictation only. Clipboard, editing and password checks stay intact.
    private boolean termuxEnabled(){
        return store!=null&&store.prefs.getBoolean(TermuxInput.PREFERENCE,false);
    }
    private boolean voiceBlocked(){
        return NumberPad.requested(inputType())||protectedField()&&!(termuxEnabled()&&TermuxInput.eligible(getCurrentInputEditorInfo()));
    }
    private boolean visible(){
        return showing&&surface!=null&&surface.isAttachedToWindow()&&surface.isShown()&&
                surface.getWindowVisibility()==View.VISIBLE&&getSystemService(PowerManager.class).isInteractive()&&
                !getSystemService(android.app.KeyguardManager.class).isKeyguardLocked();
    }
    private boolean owns(int id){
        EditorInfo e=getCurrentInputEditorInfo();
        if(live==null||e==null||e!=editorAtStart||needsPermission()||
                e.imeOptions!=originalAction||e.inputType!=originalType||e.fieldId!=originalField)return false;
        boolean blocked=terminal==null?protectedField():!termuxEnabled()||!terminal.matches(e);
        return VoiceComposition.mayWrite(generation,id,owner,getCurrentInputConnection(),visible(),blocked);
    }
    private final Runnable guard=new Runnable(){
        @Override public void run(){
            if(live==null)return;
            if(!owns(generation)){abort();return;}
            main.postDelayed(this,200);
        }
    };
    private void clearTake(){clearTake(false);}
    private void clearTake(boolean warm){
        enterAfter=null;
        if(nextTake!=null){nextTake.cancel();nextTake=null;}
        EditorDraft previous=draft;
        draft=null;
        boolean same=owner!=null&&owner==getCurrentInputConnection()&&editorAtStart==getCurrentInputEditorInfo()
                &&!protectedField();
        generation++;
        main.removeCallbacks(guard);
        if(surface!=null)surface.setKeepScreenOn(false);
        if(live!=null){
            live.cancel();
            // Never return a frozen editing key or private tile to an idle keyboard.
            rows.evictAll();
            grid.evictAll();
        }
        if(recording!=null)recording.preview("");
        if(review!=null)review.clear();
        review=null;
        terminal=null;
        live=null;recording=null;owner=null;editorAtStart=null;
        if(warm&&same&&visible()&&!needsPermission())main.postDelayed(expire,30000);
        else releaseWeights();
        if(same&&previous!=null)previous.release();
    }
    private void abort(){
        if(live==null){releaseWeights();return;}
        clearTake();
        if(showing){render();watchClips();}
    }
    private void message(String text){
        Toast.makeText(this,text,Toast.LENGTH_SHORT).show();
    }
    private boolean editingAllowed(){
        if(live==null)return true;
        message("Finish dictation first");
        return false;
    }
    private void settings(){openSettings(null);}
    private void manageSpeech(){openSettings("voice-language");}
    private void openSettings(String destination){
        if(live!=null){Toast.makeText(this,"Finish dictation before opening settings",Toast.LENGTH_SHORT).show();return;}
        Intent i=new Intent(this,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if(destination!=null)i.putExtra("page",destination);
        try{startActivity(i);}catch(RuntimeException e){message("Open TinyASR Keyboard from your apps");}}
    private void picker(){
        if(live!=null){Toast.makeText(this,"Finish dictation before switching keyboards",Toast.LENGTH_SHORT).show();return;}
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
    }
    private java.util.List<String> layouts(){return TypingLayouts.sanitize(store==null?"en":store.prefs.getString("typingLayouts","en,fa"));}
    private ModelStore.Plan plan(java.util.List<String> routes){
        ModelStore.Plan selected=plans.get(routes);
        if(selected==null||!store.ready(selected)){
            selected=store.plan(routes);
            plans.put(routes,selected);
        }
        return selected;
    }
    private void refreshSpeech(){
        if(store==null)return;
        plans.evictAll();
        speech=store.speechMode();
        filesReady=store.ready(plan(speech.routes()));
    }
    private void selectMode(SpeechMode choice){
        store.setMode(choice);
        speech=choice;
        filesReady=store.ready(plan(choice.routes()));
    }
    private void cycleSpeech(){
        if(speech==null||speech.selected.size()==1){manageSpeech();return;}
        selectMode(speech.next());
        updateSpeechChip();
        microphone.setContentDescription(micLabel());
        surface.announceForAccessibility("Speech "+speechName(speech)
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
        SpeechMode match=speech.follow(id,code->store.ready(plan(java.util.Collections.singletonList(code))));
        if(match!=speech){selectMode(match);return;}
        String reason=speech.match(id)==null?" voice unavailable":" needs download";
        String layoutWarning=id.toUpperCase(Locale.ROOT)+reason;
        Toast.makeText(this,layoutWarning+" · Keeping "+speech.label(),Toast.LENGTH_SHORT).show();
    }
    private void useLayout(String id){
        mode=symbolPage();caps=shift=chooseLayout=tools=false;altLetters="";
        setLayout(id);
        render();
    }
    private void changeLayout(){java.util.List<String> l=layouts();if(l.size()==1){layoutPicker();return;}useLayout(l.get((l.indexOf(typing)+1)%l.size()));}
    private void layoutPicker(){chooseLayout=true;altLetters="";render();}
    private void cursor(int key){if(!editingAllowed())return;undoKey=null;clearWords();sendDownUpKeyEvents(key);}
    private void text(String s){
        if(!editingAllowed())return;
        InputConnection c=getCurrentInputConnection();
        undoKey=null;
        if(c!=null){
            if(!" ".equals(s)||!correctWordOnSpace())c.commitText(s,1);
            if(suggestion!=null&&page==Page.TYPING&&!protectedField())hideClip();
            edited();
        }
        if((mode==1||mode==2)&&!pref("keepSymbols",true)&&" ".equals(s)){typingKeyboard();return;}
        if(page==Page.TYPING&&shift&&!caps){shift=false;lastShift=-1000;refreshCase();}
    }
    private void erase(){
        clearWords();
        if(!editingAllowed())return;
        InputConnection c=getCurrentInputConnection();if(c==null)return;
        if(undoLastCorrection()){edited();return;}
        if(protectedField()){sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);return;}
        CharSequence selected=c.getSelectedText(0);if(selected!=null&&selected.length()>0)c.commitText("",1);else{CharSequence before=c.getTextBeforeCursor(192,0);if(before==null||before.length()==0){c.deleteSurroundingTextInCodePoints(1,0);return;}String str=before.toString();android.icu.text.BreakIterator bi=android.icu.text.BreakIterator.getCharacterInstance();bi.setText(str);int end=bi.last(),start=bi.previous();if(start==android.icu.text.BreakIterator.DONE)c.deleteSurroundingTextInCodePoints(1,0);else c.deleteSurroundingText(end-start,0);}
    }
    private void enter(){
        if(live==null)dispatchEnter(getCurrentInputConnection());
        else finishTake(generation+(nextTake==null?0:1),true);
    }
    private void dispatchEnter(InputConnection target){
        if(target==null||target!=getCurrentInputConnection()||getCurrentInputEditorInfo()==null)return;
        if(!sendDefaultEditorAction(true)&&target==getCurrentInputConnection())target.commitText("\n",1);
    }
    private void mic(){
        if(live!=null||!visible()||voiceBlocked())return;
        if(writing!=null)dismissWriting();
        releaseLanguage();
        if(store==null){message("Model catalog unavailable");return;}
        if(needsPermission()){message("Allow microphone access in TinyASR Keyboard");openSettings("voice");return;}
        SpeechMode active=store.speechMode();
        speech=active;
        ModelStore.Plan plan=plan(active.routes());
        if(!store.ready(plan)){message("Download the selected speech files first");openSettings("languages");return;}
        InputConnection c=getCurrentInputConnection();
        if(c==null)return;
        final int id=++generation;
        EditorInfo target=getCurrentInputEditorInfo();
        TermuxInput raw=TermuxInput.eligible(target)&&termuxEnabled()?new TermuxInput(target):null;
        EditorDraft initial=null;
        if(raw==null){
            if(protectedField())return;
            initial=EditorDraft.begin(c,active.routes().get(0),()->owns(id));
            if(initial==null){message("Place the cursor in a text field that supports dictation");return;}
        }
        if(id!=generation||target!=getCurrentInputEditorInfo()||c!=getCurrentInputConnection()
                ||!visible()||needsPermission()||
                (raw==null?protectedField():!termuxEnabled()||!raw.matches(target)))return;
        stopClips();
        owner=c;editorAtStart=target;
        originalAction=target.imeOptions;originalType=target.inputType;originalField=target.fieldId;
        terminal=raw;
        inline=raw==null&&store.prefs.getBoolean("liveTyping",true);
        draft=initial;
        main.removeCallbacks(expire);
        live=createTake(plan,id);
        live.start(microphoneGate);
        displayTake(id,active);
        decode(live);
    }
    private void decode(LiveDictation take){worker.execute(()->take.run(weights));}
    private LiveDictation createTake(ModelStore.Plan plan,int id){
        return new LiveDictation(store,plan,new LiveDictation.Listener(){
            // Only the most recent complete utterance is useful if the UI is busy.
            private final java.util.concurrent.atomic.AtomicReference<String> latest=
                    new java.util.concurrent.atomic.AtomicReference<>();
            public void level(int ticket,double db){
                main.post(()->{
                    if(currentBar(id)&&capturing().state.recording(ticket)){
                        if(owns(generation))recording.sample(db);else abort();
                    }
                });
            }
            public void partial(String words){
                if(latest.getAndSet(words)!=null)return;
                main.post(()->{
                    String s=latest.getAndSet(null);
                    if(id!=generation||live==null||review!=null||live.state.finishing()||live.state.idle())return;
                    if(!owns(id)){abort();return;}
                    if(!inline)recording.preview(terminal==null?s:TermuxInput.oneLine(s));
                    else if(!draft.update(s,false)&&id==generation){
                        abort();
                        message("Editor changed or cannot revise text. Try turning off Live typing.");
                    }
                });
            }
            public void limit(){
                main.post(()->{
                    if(currentBar(id)&&owns(generation)){
                        showPhase(false);
                        freezeKeys();
                        message("Two-minute limit reached");
                    }
                });
            }
            public void done(String s,String error,String diagnostics){
                main.post(()->result(id,s,error,diagnostics));
            }
        });
    }
    private boolean currentBar(int id){
        return live!=null&&review==null&&id==generation+(nextTake==null?0:1);
    }
    private void displayTake(int id,SpeechMode active){
        recording=new RecordingBar(this,fg(),primary(),speechName(active),
            ()->finishTake(id,false),terminal==null?()->restart(id):null,
            inline?null:()->{if(currentBar(id))abort();});
        if(nextTake!=null)recording.allowRestart(false);
        if(panelOpen()){
            // A tools panel would otherwise freeze without a way to navigate.
            closePanels();
            render();
        }else{
            surface.removeViewAt(0);
            surface.addView(recording,0,new LinearLayout.LayoutParams(-1,dp(48)));
            freezeKeys();
        }
        showPhase(true);
        if(nextTake==null){main.removeCallbacks(guard);main.post(guard);}
    }
    // Stop and Enter share the exact same drain, final decoding and editor commit.
    // Only the first request can claim the take. An Enter racing Stop cannot turn it into Send.
    private void finishTake(int id,boolean enter){
        if(!currentBar(id)||(enter&&terminal!=null))return;
        if(!owns(generation)){abort();return;}
        LiveDictation take=capturing();
        if(!take.state.accept())return;
        if(enter){
            enterAfter=take;
            recording.allowRestart(false);
        }
        showPhase(false);
        freezeKeys();
    }
    private void showPhase(boolean opening){
        DictationState state=capturing().state;
        surface.setKeepScreenOn(state.keepAwake(visible()));
        recording.show(state.phase(),opening);
    }
    // Begin capture now, but create the new composing anchor only after the previous commit.
    // Bound the backlog to one take and never let Termux skip its review.
    private void restart(int id){
        if(!currentBar(id)||nextTake!=null||terminal!=null||enterAfter!=null||!live.state.finishing())return;
        if(!owns(id)){abort();return;}
        ModelStore.Plan plan=plan(speech.routes());
        if(!store.ready(plan)){message("Speech files unavailable");return;}
        nextTake=createTake(plan,id+1);
        nextTake.start(microphoneGate);
        recording.preview("");
        displayTake(id+1,speech);
    }
    private void promote(int id){
        if(!owns(id)){abort();return;}
        live.cancel();
        live=nextTake;
        nextTake=null;
        generation++;
        int nextId=generation;
        draft=EditorDraft.begin(owner,speech.routes().get(0),()->owns(nextId));
        if(draft==null||!owns(nextId)){abort();return;}
        // Do not detach a Stop button under the user's finger during promotion.
        recording.allowRestart(enterAfter==null);
        decode(live);
    }
    private void result(int id,String words,String error,String diagnostics){
        if(generation!=id||live==null||review!=null)return;
        if(!owns(id)){abort();return;}
        if(store.prefs.getBoolean("developerMode",false))
            store.prefs.edit().putString("lastCaptureSummary",diagnostics).apply();
        if(error==null&&live.state.finishing()&&!words.isEmpty()){
            if(terminal!=null){
                String line=TermuxInput.oneLine(words);
                if(!line.isEmpty()&&live.state.review()){
                    releaseWeights();
                    recording.preview("");
                    review=new TermuxReview(this,line,fg(),normal(),mod(),primary(),
                            ()->{if(id==generation)abort();},()->insertTermux(id));
                    render();
                    return;
                }
                error="No printable text to insert";
            }else if(live.state.complete()){
                if(!draft.update(words,true))error="Editor changed or could not accept dictation";
                else if(enterAfter==live&&owns(id)){
                    // Claim once before IPC. A disconnect can leave delivery uncertain.
                    enterAfter=null;
                    try{dispatchEnter(owner);}
                    catch(RuntimeException ignored){error="Check the editor before pressing Enter again";}
                }
            }
        }
        if(id==generation){
            if(nextTake!=null){
                if(error==null||words.isEmpty()){
                    if(error!=null&&draft!=null)draft.release();
                    promote(id);
                    return;
                }
                abort();
                message(error);
                return;
            }
            clearTake(error==null);
            render();
            watchClips();
            if(error!=null)message(error);
        }
    }
    private void insertTermux(int id){
        if(id!=generation||terminal==null||review==null)return;
        if(!owns(id)){abort();return;}
        // Claim before crossing the app boundary. An error cannot tell us how much was written.
        if(!live.state.insert())return;
        boolean accepted=false;
        try{
            accepted=owner.commitText(review.line(),1);
        }catch(RuntimeException ignored){ /* Connection lost or delivery uncertain. Never retry. */ }
        if(id==generation){
            abort();
            if(!accepted)message("Insertion uncertain. Check Termux before trying again.");
        }
    }
    private boolean needsPermission(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED;}
    private String speechName(SpeechMode mode){
        if(!mode.automatic())return ModelStore.display(mode.id);
        StringBuilder label=new StringBuilder("Auto");
        for(String code:mode.selected)label.append(", ").append(ModelStore.display(code));
        return label.toString();
    }
    private String micLabel(){
        if(TermuxInput.eligible(getCurrentInputEditorInfo())&&!termuxEnabled())
            return "Microphone disabled. Enable Termux voice typing under Settings, Voice typing";
        if(NumberPad.requested(inputType()))return "Microphone disabled for numeric input";
        if(voiceBlocked())return "Microphone disabled in private fields";
        if(needsPermission())return "Open settings to allow microphone";
        if(speech==null||!filesReady)return "Open speech downloads in settings";
        return "Start dictation, "+speechName(speech)+
                (TermuxInput.eligible(getCurrentInputEditorInfo())?", review before inserting into Termux":"");
    }
    private String savedPins(){return store==null?"":store.prefs.getString("pins","");}
    private void pin(int index,Shortcut shortcut){
        store.prefs.edit().putString("pins",Shortcut.replace(savedPins(),index,shortcut)).apply();
        render();
        surface.announceForAccessibility(shortcut.label+" pinned to slot "+(index+1));
    }
    private void dragSource(View source,Shortcut shortcut){
        source.setOnLongClickListener(v->v.startDragAndDrop(
            ClipData.newPlainText("Shortcut",shortcut.name()),new View.DragShadowBuilder(v),shortcut,0));
        source.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View v,android.view.accessibility.AccessibilityNodeInfo n){
                super.onInitializeAccessibilityNodeInfo(v,n);
                n.setClassName(Button.class.getName());
                for(int i=0;i<pinCount;i++)n.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    android.R.id.button1+i,"Pin to slot "+(i+1)));
            }
            @Override public boolean performAccessibilityAction(View v,int action,Bundle args){
                int i=action-android.R.id.button1;
                if(i>=0&&i<pinCount){pin(i,shortcut);return true;}
                return super.performAccessibilityAction(v,action,args);
            }
        });
    }
    private void dropTarget(View target,int index){
        target.setOnDragListener((v,event)->{
            if(!(event.getLocalState() instanceof Shortcut))return false;
            switch(event.getAction()){
                case DragEvent.ACTION_DRAG_ENTERED:v.setScaleX(.88f);v.setScaleY(.88f);break;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:v.setScaleX(1);v.setScaleY(1);break;
                case DragEvent.ACTION_DROP:
                    Shortcut item=(Shortcut)event.getLocalState();
                    v.post(()->{if(v.isAttachedToWindow()&&tools)pin(index,item);});
                    break;
            }
            return true;
        });
    }
    private String shortcutIcon(Shortcut s){
        return s==Shortcut.VOICE&&page==Page.VOICE?"keyboard":s.icon;
    }
    private String name(Shortcut s){
        switch(s){
            case VOICE:return page==Page.VOICE?"Typing keyboard":"Voice pad";
            case PASTE:return "Clipboard";
            case SYSTEM:return "Choose system keyboard";
            case SETTINGS:return "Keyboard settings";
            case SPEECH:return "Manage speech languages";
            case HAND:return "One-handed layout, cycle left, right and full width";
            case RESIZE:return "Resize keyboard";
            case THEME:return "Change keyboard theme and key borders";
            default:return s.label;
        }
    }
    private boolean panelOpen(){
        return writing!=null||tools||chooseLayout||editing||resizing||theming||clipboard||!altLetters.isEmpty();
    }
    private void closePanels(){
        stopWriting();clearWords();
        tools=chooseLayout=editing=resizing=theming=clipboard=false;
        altLetters="";
        mode=0;returnSymbols=0;
    }
    private int toolPage,returnSymbols;
    private void runTool(Shortcut s){
        if(store==null||live!=null)return;
        int previous=symbolPage();
        closePanels();
        returnSymbols=previous;
        switch(s){
            case EMOJI:mode=3;break;
            case SETTINGS:settings();break;
            case SYSTEM:picker();break;
            case SPEECH:manageSpeech();break;
            case PASTE:clipboard=!clipboardBlocked();break;
            case EDIT:editing=true;break;
            case LAYOUTS:chooseLayout=true;break;
            case VOICE:page=page==Page.VOICE?Page.TYPING:Page.VOICE;break;
            case LANGUAGE:mode=previous;changeLayout();return;
            case RESIZE:resizing=true;break;
            case THEME:theming=true;break;
            case HAND:
                int side=(store.prefs.getInt("hand",0)+1)%3;
                store.prefs.edit().putInt("hand",side).apply();break;
        }
        if(!panelOpen()&&mode==0&&page==Page.TYPING&&s!=Shortcut.VOICE)mode=previous;
        render();
    }
    private void fit(TextView view,int minimum,float preferred){
        int min=dp(minimum);
        int max=dp(preferred*Math.min(1.5f,getResources().getConfiguration().fontScale));
        view.setAutoSizeTextTypeUniformWithConfiguration(min,Math.max(min+1,max),1,android.util.TypedValue.COMPLEX_UNIT_PX);
    }
    private void plate(View v,int color,int radius,int x,int y){
        plate(v,color,radius,x,y,false);
    }
    private void plate(View v,int color,int radius,int x,int y,boolean outline){
        int fill=outline&&color==board()?normal():color;
        GradientDrawable face=shape(fill,outline?9:radius);
        if(outline)face.setStroke(dp(1),dark()?(color==primary()?0xff61748a:0xffa0b4cb):0xff586e84);
        face.setColor(pressColors(fill));
        v.setBackground(new InsetDrawable(face,dp(x),dp(y),dp(x),dp(y)));
    }
    // Solid state colors give feedback on the first pressed draw, even without animators.
    static ColorStateList pressColors(int rest){
        int pressed=Color.luminance(rest)>.4?0xff83b5df:0xff537397;
        return new ColorStateList(new int[][]{{android.R.attr.state_pressed},{}},new int[]{pressed,rest});
    }
    private View icon(LinearLayout bar,String glyph,String label,int color,Runnable fn){
        Glyph v=new Glyph(this,glyph,color==primary()?0xff163348:fg(),21);
        if(glyph.equals("return")&&getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)
            v.setScaleX(-1);
        action(v,label,fn);
        plate(v,color,18,7,7);
        bar.addView(v,new LinearLayout.LayoutParams(dp(48),dp(48)));
        return v;
    }
    private void toolbar(int width){
        clearWords();wordStrip=null;
        if(speech==null)refreshSpeech();
        LinearLayout bar=row();
        boolean back=panelOpen()||mode==3;
        icon(bar,back?"return":"tools",back?"Close panel":"Open tools",primary(),()->{
            int previous=back?returnSymbols:symbolPage();
            closePanels();
            if(!back){toolPage=0;returnSymbols=previous;}
            else if(page==Page.TYPING&&pref("keepSymbols",true))mode=previous;
            tools=!back;
            render();
        });
        if(!back&&suggestion!=null&&canSuggest()){
            clipActions(bar);
            microphone=icon(bar,"mic",micLabel(),normal(),this::mic);
            if(voiceBlocked()||store==null)disable(microphone);
            return;
        }
        // A mode change keeps every touch target in the same place, including the pins.
        int chipWidth=speech==null?0:speech.selected.size()>1||speech.label().length()>4?66:48;
        pinCount=Math.max(0,Math.min(4,(width-96-chipWidth)/48));
        java.util.List<Shortcut> pins=Shortcut.pins(savedPins());
        if(pinCount==0)pad(bar,1);
        for(int i=0;i<pinCount;i++){
            Shortcut s=pins.get(i);
            Glyph pin=new Glyph(this,shortcutIcon(s),fg(),21);
            action(pin,name(s),()->runTool(s));
            if(tools){
                plate(pin,normal(),18,4,8);
                dragSource(pin,s);
                dropTarget(pin,i);
            }
            else plate(pin,board(),16,3,6);
            if(s==Shortcut.PASTE&&clipboardBlocked())disable(pin);
            bar.addView(pin,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        if(typingField()&&language.enabled(LanguageSettings.PREDICT)){
            wordStrip=new LinearLayout(this);
            wordStrip.setWeightSum(3);
            for(int i=0;i<3;i++){
                LinearLayout slot=new LinearLayout(this);
                wordStrip.addView(slot,new LinearLayout.LayoutParams(0,dp(48),1));
            }
            wordStrip.setVisibility(View.GONE);
            bar.addView(wordStrip,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        if(speech!=null){
            TextView chip=new TextView(this);
            chip.setTextDirection(View.TEXT_DIRECTION_LTR);
            chip.setTextColor(fg());
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setIncludeFontPadding(false);
            chip.setMaxLines(1);
            speechChip=chip;
            action(chip,"Speech",this::cycleSpeech);
            chip.setOnLongClickListener(v->{manageSpeech();return true;});
            bar.addView(chip,new LinearLayout.LayoutParams(dp(chipWidth),dp(48)));
            updateSpeechChip();
        }
        View mic=icon(bar,"mic",micLabel(),normal(),this::mic);
        microphone=mic;
        if(voiceBlocked()||store==null)disable(mic);
    }
    private void updateSpeechChip(){
        boolean multiple=speech.selected.size()>1;
        boolean wide=speech.label().length()>4;
        int inset=wide?1:multiple?14:5;
        speechChip.setContentDescription("Speech, "+speechName(speech)+(filesReady?"":", download required")+
                (multiple?", tap for "+speechName(speech.next())+", hold to manage languages":", manage speech languages"));
        speechChip.setText(speech.label());
        fit(speechChip,8,wide?10:12);
        plate(speechChip,mod(),12,inset,12);
        speechChip.setPadding(dp(inset+3),0,dp(inset+3),0);
    }
    private void disable(View v){v.setEnabled(false);v.setAlpha(.38f);}
    private void showToolsPage(int target,int count){
        if(!tools||live!=null||target==toolPage||target<0||target>=count)return;
        toolPage=target;
        render();
        surface.announceForAccessibility("Tools page "+(target+1)+" of "+count);
    }
    private void expandedTools(int height,int columns,boolean writingEnabled){
        // Keep persisted pin order independent of the tile arrangement.
        ArrayList<Shortcut> items=new ArrayList<>(Arrays.asList(Shortcut.EMOJI,Shortcut.PASTE,
                Shortcut.EDIT,Shortcut.SETTINGS,Shortcut.VOICE,Shortcut.LAYOUTS,Shortcut.THEME,
                Shortcut.RESIZE,Shortcut.HAND,Shortcut.LANGUAGE,Shortcut.SPEECH,Shortcut.SYSTEM));
        if(writingEnabled)items.add(3,null);
        int size=columns*2,count=(items.size()+size-1)/size;
        toolPage=Math.min(toolPage,count-1);
        int direction=getResources().getConfiguration().getLayoutDirection();
        ToolPager pager=new ToolPager(this,delta->showToolsPage(toolPage+delta,count));
        pager.setLayoutDirection(direction);
        surface.addView(pager,new LinearLayout.LayoutParams(-1,-2));
        int tileHeight=Math.max(60,(height-48)/2);
        for(int line=0;line<2;line++){
            LinearLayout strip=new LinearLayout(this);
            strip.setBaselineAligned(false);
            strip.setLayoutDirection(direction);
            pager.addView(strip,-1,dp(tileHeight));
            for(int col=0;col<columns;col++){
                int index=toolPage*size+line*columns+col;
                if(index>=items.size()){pad(strip,1);continue;}
                Shortcut s=items.get(index);
                LinearLayout tile=new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                plate(tile,normal(),16,3,3);
                String title;
                if(s==null){
                    title=language.ready(language.selected())?"Writing":"Set up AI";
                    action(tile,"Open writing tools",()->{closePanels();openWriting();render();});
                }else{
                    title=s==Shortcut.VOICE&&page==Page.VOICE?"Typing":s.label;
                    if(s==Shortcut.LANGUAGE)title="Language";
                    if(s==Shortcut.EDIT)title="Edit text";
                    action(tile,name(s),()->runTool(s));
                    dragSource(tile,s);
                    if(s==Shortcut.PASTE&&clipboardBlocked())disable(tile);
                }
                tile.addView(new Glyph(this,s==null?"writing":shortcutIcon(s),fg(),25),dp(32),dp(29));
                TextView label=new TextView(this);
                label.setText(title);
                label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                label.setTextColor(fg());
                label.setMaxLines(1);
                label.setGravity(Gravity.CENTER);
                label.setIncludeFontPadding(false);
                label.setPadding(dp(5),0,dp(5),0);
                fit(label,10,13);
                tile.addView(label,new LinearLayout.LayoutParams(-1,dp(21)));
                add(strip,tile,1,tileHeight,0);
            }
        }
        LinearLayout dots=new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        dots.setLayoutDirection(direction);
        pager.addView(dots,-1,dp(48));
        for(int i=0;i<count;i++){
            int target=i;
            boolean active=target==toolPage;
            FrameLayout hit=new FrameLayout(this);
            View dot=new View(this);
            dot.setBackground(shape(active?(dark()?primary():0xff225e90):(dark()?0xff77879b:0xff9aaec3),4));
            hit.addView(dot,new FrameLayout.LayoutParams(dp(active?20:7),dp(7),Gravity.CENTER));
            hit.setSelected(active);
            action(hit,"Tools page "+(target+1)+" of "+count,()->showToolsPage(target,count));
            dots.addView(hit,dp(48),dp(48));
        }
    }
    private LinearLayout row(){
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Weight-based keys are centered, so skip the extra baseline measurement.
        row.setBaselineAligned(false);
        surface.addView(row,new LinearLayout.LayoutParams(-1,-2));
        return row;
    }
    private void add(LinearLayout r,View v,float weight,int h,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),weight);p.setMargins(dp(margin),0,dp(margin),0);r.addView(v,p);}
    private void pad(LinearLayout r,float w){add(r,new View(this),w,1,0);}
    private void action(View v,String desc,Runnable fn){
        v.setContentDescription(desc);v.setFocusable(true);v.setClickable(true);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo node){
                super.onInitializeAccessibilityNodeInfo(host,node);
                node.setClassName(Button.class.getName());
            }
        });
        v.setOnClickListener(x->{
            if(!showing||!x.isAttachedToWindow()||!x.isShown()||!x.isEnabled())return;
            if(live!=null&&!(x.getTag() instanceof Page)&&x.getTag()!=ENTER)return;
            if(store==null||store.prefs.getBoolean("haptic",true))
                x.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            fn.run();
        });
    }
    private boolean manualKeys(){
        return mode==3||(page==Page.TYPING&&!panelOpen());
    }
    private void keyPlate(View v,int color,KeyFace face){
        if(manualKeys())face.apply(v,dark(),borders());
        else plate(v,color,22,2,5,borders());
    }
    private View glyph(LinearLayout r,String icon,String desc,float weight,int h,int color,int ink,int size,Runnable fn){
        Glyph v=new Glyph(this,icon,ink,size);
        if(icon.equals("enter"))v.setTag(ENTER);
        action(v,desc,fn);
        keyPlate(v,color,icon.equals("enter")?KeyFace.ENTER:KeyFace.MODIFIER);
        add(r,v,weight,h,0);
        return v;
    }
    private TextView key(LinearLayout r,String txt,String desc,float w,int h,int color,float size,Runnable fn){
        return key(r,txt,desc,w,h,color,size,null,color==mod()?KeyFace.MODIFIER:KeyFace.LETTER,fn);
    }
    private TextView key(LinearLayout r,String txt,String desc,float w,int h,int color,float size,
                         String digit,KeyFace face,Runnable fn){
        TextView v=digit==null?new TextView(this):new KeyFace.Numbered(this,digit,dark());
        v.setGravity(Gravity.CENTER);
        v.setMaxLines(1);
        v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        fit(v,9,size);
        v.setTextColor(fg());
        v.setText(txt);
        v.setIncludeFontPadding(false);
        action(v,desc,fn);
        keyPlate(v,color,face);
        add(r,v,w,h,0);
        return v;
    }
    private void tool(LinearLayout row,String name,String description,int height,int color,boolean enabled,Runnable fn){
        TextView cell=new TextView(this);
        cell.setGravity(Gravity.CENTER);
        cell.setText(name);
        cell.setMaxLines(2);
        cell.setTextColor(color==primary()?0xff163348:fg());
        cell.setIncludeFontPadding(false);
        int size=name.length()==1?22:14;
        fit(cell,10,size);
        action(cell,description,fn);plate(cell,color,13,1,3);
        cell.setEnabled(enabled);
        cell.setAlpha(enabled?1:.42f);
        add(row,cell,1,height,2);
    }
    private WritingPanel writing;
    private void stopWriting(){
        if(writing!=null){
            runner.cancel(false);
            writing=null;
            // Do not retain a detached preview or click closures on the hidden IME.
            if(surface!=null&&surface.getChildCount()>1)surface.removeViews(1,surface.getChildCount()-1);
        }
    }
    private void dismissWriting(){
        stopWriting();
        if(showing&&surface!=null&&live==null)render();
    }
    private void openWriting(){
        if(!languageAllowed(LanguageSettings.ENABLE))return;
        if(!language.ready(language.selected())){openSettings("ai");return;}
        LanguageEditor target=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
        if(target==null||target.passage().trim().isEmpty()){
            message("Select up to 192 characters or place the cursor after a short line");
            return;
        }
        writing=new WritingPanel(target);
    }
    private final class WritingPanel {
        private LanguageEditor target;
        private String proposal,undo,notice;
        private boolean working,insert;
        WritingPanel(LanguageEditor source){target=source;}
        boolean owns(){
            return writing==this&&languageAllowed(LanguageSettings.ENABLE)&&language.ready(language.selected())&&
                target.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection());
        }
        boolean valid(){return owns()&&matches(target);}
        private void stale(){
            if(writing==this){dismissWriting();message("Editor changed. Open Writing again.");}
        }
        private void generate(Writing.Action action){
            if(!valid()){stale();return;}
            working=true;notice=null;insert=action==Writing.Action.CONTINUE;
            String source=target.passage();
            String prompt=Writing.prompt(language.selected(),action,source.trim());
            render();
            releaseWeights();
            runner.submit(prompt,Writing.budget(action),result->{
                if(!valid()){stale();return;}
                working=false;
                String answer=Writing.proposal(action,source,result);
                if(answer.isEmpty()){
                    notice="No usable change. Try a shorter passage or another model.";
                }else if(insert){
                    proposal=answer.matches("(?s)^[.,!?:،؟].*")?answer:KeyboardLogic.prefix(source,answer);
                }else{
                    int left=0,right=source.length();
                    while(left<right&&Character.isWhitespace(source.charAt(left)))left++;
                    while(right>left&&Character.isWhitespace(source.charAt(right-1)))right--;
                    String replacement=source.substring(0,left)+answer+source.substring(right);
                    if(replacement.length()<=192)proposal=replacement;
                    else notice="Result too long. Select a shorter passage.";
                }
                render();
            },error->{
                if(!valid()){stale();return;}
                working=false;notice=error;render();
            });
        }
        private void apply(){
            if(!valid()||proposal==null){stale();return;}
            String original=insert?"":target.passage();
            int from=target.end-original.length();
            String result=proposal;
            proposal=null;
            if(!target.replace(from,target.end,result,this::owns)){stale();return;}
            if(!owns())return;
            LanguageEditor after=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
            if(after==null||after.start!=after.end||after.end!=from+result.length()||
                    !after.before.endsWith(result)||!after.after.equals(target.after)){
                dismissWriting();
                message("Check the change in your editor. Use its Undo if needed.");
                return;
            }
            target=after;
            proposal=result;
            undo=original;
            render();
        }
        private void undo(){
            if(!valid()||undo==null){stale();return;}
            if(!target.replace(target.end-proposal.length(),target.end,undo,this::owns)){
                stale();return;
            }
            dismissWriting();
        }
        private void preview(String title,String value,int h){
            TextView label=new TextView(KeyboardService.this);
            label.setPadding(dp(12),dp(6),dp(12),dp(6));
            label.setTextColor(fg());label.setTextSize(15);
            label.setText(title+"\n"+value);
            label.setSaveEnabled(false);
            label.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            ScrollView scroll=new ScrollView(KeyboardService.this);
            scroll.addView(label,-1,-2);
            plate(scroll,normal(),13,3,2);
            surface.addView(scroll,new LinearLayout.LayoutParams(-1,dp(h)));
        }
        void draw(int h){
            if(working){
                ProgressBar progress=new ProgressBar(KeyboardService.this);
                surface.addView(progress,new LinearLayout.LayoutParams(-1,dp(h)));
                preview("Working locally…","You can cancel at any time.",h);
                tool(row(),"Cancel","Cancel writing",h,mod(),true,KeyboardService.this::dismissWriting);
            }else if(proposal!=null){
                preview(undo!=null?"Applied":insert?"Review continuation":"Review replacement",proposal,2*h);
                LinearLayout buttons=row();
                if(undo!=null){
                    tool(buttons,"Undo","Undo writing",h,mod(),true,this::undo);
                    tool(buttons,"Done","Done writing",h,primary(),true,KeyboardService.this::dismissWriting);
                }else{
                    tool(buttons,"Cancel","Cancel proposal",h,mod(),true,KeyboardService.this::dismissWriting);
                    tool(buttons,insert?"Insert":"Replace",insert?"Insert continuation":"Replace text",h,primary(),true,this::apply);
                }
            }else{
                preview(notice==null?(target.start==target.end?"Line before cursor":"Selected text"):notice,target.passage(),h);
                LinearLayout actions=row();
                for(Writing.Action a:Writing.Action.values()){
                    if(a==Writing.Action.ENGLISH)actions=row();
                    boolean translation=a.ordinal()>=Writing.Action.ENGLISH.ordinal();
                    String label=(translation?"Translate to ":"")+a.label;
                    tool(actions,label,translation?"Translate to "+a.label:a.label+" text",h,mod(),true,()->generate(a));
                }
            }
        }
    }

    private LanguageSettings language;
    private LanguageRunner runner;
    private LinearLayout wordStrip;
    private final ExecutorService lexiconWorker=Executors.newSingleThreadExecutor();
    private String loadingLayout,loadedLayout;
    private TypingLexicon lexicon;
    private PersianPairs pairs;
    private boolean pairLoadStarted;
    private final Runnable captureWords=this::requestWords;
    private final Runnable predictAfterPause=this::predict;
    private WordRequest wordRequest;
    private boolean predicting;
    private KeyUndo undoKey;

    private static final class WordRequest {
        final LanguageEditor editor;
        final String layout, prefix, prompt;
        final List<String> shown=new ArrayList<>(3);
        boolean waitingForModel;
        List<String> extraLocal=Collections.emptyList();

        WordRequest(LanguageEditor editor,String layout){
            this.editor=editor;
            this.layout=layout;
            prefix=editor.currentWord();
            prompt=prefix.isEmpty()?editor.prediction():editor.prefixPrompt();
        }
    }

    private static final class KeyUndo {
        final LanguageEditor editor;
        final String removed,added,literal;
        KeyUndo(LanguageEditor editor,String removed,String added,String literal){
            this.editor=editor;this.removed=removed;this.added=added;this.literal=literal;
        }
    }

    private boolean languageAllowed(String feature){
        return language!=null&&language.enabled(feature)&&live==null&&page!=Page.NUMBERS&&
            !protectedField()&&!terminalConnection()&&(inputType()&15)==1&&visible()&&
            getCurrentInputConnection()!=null;
    }

    private boolean typingField(){
        if(language==null||page!=Page.TYPING||mode!=0||panelOpen()||live!=null||
                protectedField()||terminalConnection())return false;
        int type=inputType(), variation=type&InputType.TYPE_MASK_VARIATION;
        return (type&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT&&
            (type&InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0&&
            variation!=InputType.TYPE_TEXT_VARIATION_URI&&variation!=InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS&&
            variation!=InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS&&variation!=InputType.TYPE_TEXT_VARIATION_FILTER;
    }

    private void clearWords(){
        main.removeCallbacks(captureWords);
        main.removeCallbacks(predictAfterPause);
        wordRequest=null;
        if(predicting){runner.cancel(false);predicting=false;}
        if(wordStrip!=null){
            for(int i=0;i<3;i++)((LinearLayout)wordStrip.getChildAt(i)).removeAllViews();
            wordStrip.setVisibility(View.GONE);
            LinearLayout bar=(LinearLayout)wordStrip.getParent();
            if(bar!=null)for(int i=1;i<=pinCount&&i<bar.getChildCount();i++)bar.getChildAt(i).setVisibility(View.VISIBLE);
        }
    }
    private void releaseLanguage(){
        undoKey=null;
        stopWriting();clearWords();
        if(runner!=null)runner.cancel(true);
    }
    private boolean canPredict(){
        return typingField()&&language.enabled(LanguageSettings.PREDICT)&&visible()&&
            wordStrip!=null&&wordStrip.isAttachedToWindow()&&getCurrentInputConnection()!=null;
    }
    private void edited(){
        clearWords();
        loadTypingData();
        queueWords();
    }
    private void queueWords(){
        if(!canPredict())return;
        main.removeCallbacks(captureWords);
        main.post(captureWords);
    }
    private boolean matches(LanguageEditor target){
        return target.matches(getCurrentInputEditorInfo(),getCurrentInputConnection());
    }
    private LanguageEditor typingEditor(){
        return typingField()&&visible()?LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection()):null;
    }
    private TypingLexicon activeLexicon(){
        return typing.equals(loadedLayout)?lexicon:null;
    }
    private void dropTypingData(){
        loadingLayout=loadedLayout=null;
        lexicon=null;pairs=null;pairLoadStarted=false;
        typingDataEpoch++;
    }
    private int typingDataEpoch;
    private void loadTypingData(){
        if(!typingField()||(!language.enabled(LanguageSettings.PREDICT)&&
                !language.enabled(LanguageSettings.AUTOCORRECT)&&!language.enabled(LanguageSettings.TOUCH)))return;
        String layout=typing;
        int epoch=typingDataEpoch;
        if(!layout.equals(loadedLayout)&&!layout.equals(loadingLayout)){
            loadingLayout=layout;
            lexiconWorker.execute(()->{
                TypingLexicon table=null;
                try(java.io.InputStream in=getAssets().open("typing/"+layout+".gz")){
                    table=new TypingLexicon(layout,in);
                }catch(java.io.IOException|RuntimeException ignored){}
                TypingLexicon loaded=table;
                main.post(()->{
                    if(epoch!=typingDataEpoch||!layout.equals(loadingLayout))return;
                    loadingLayout=null;loadedLayout=layout;lexicon=loaded;
                    if(wordRequest!=null&&layout.equals(typing))showLocal(wordRequest);
                });
            });
        }
        if(layout.equals("fa")&&language.enabled(LanguageSettings.PAIRS)&&!pairLoadStarted){
            pairLoadStarted=true;
            lexiconWorker.execute(()->{
                try(java.io.InputStream in=getAssets().open(PersianPairs.ASSET)){
                    PersianPairs table=new PersianPairs(in);
                    main.post(()->{if(epoch!=typingDataEpoch)return;pairs=table;if(wordRequest!=null)showLocal(wordRequest);});
                }catch(java.io.IOException|RuntimeException ignored){}
            });
        }
    }
    private boolean current(WordRequest request){
        return request==wordRequest&&request.layout.equals(typing)&&canPredict()&&matches(request.editor);
    }
    private void requestWords(){
        if(!canPredict())return;
        LanguageEditor editor=typingEditor();
        if(wordRequest!=null&&wordRequest.editor.equivalent(editor))return;
        clearWords();
        if(editor==null)return;
        WordRequest request=new WordRequest(editor,typing);
        if(request.prompt.isEmpty())return;
        wordRequest=request;
        request.waitingForModel=runner.available();
        if(request.waitingForModel)main.postDelayed(predictAfterPause,150);
        showLocal(request);
    }
    private void showLocal(WordRequest request){
        if(!current(request))return;
        boolean pair=request.prefix.isEmpty();
        List<String> local;
        if(pair){
            if(pairs==null||!language.enabled(LanguageSettings.PAIRS)||
                    !PersianPairs.applicable(request.layout,request.prompt))return;
            local=pairs.lookup(request.prompt);
        }else{
            TypingLexicon table=activeLexicon();
            if(table==null)return;
            local=table.suggest(request.prefix);
        }
        int limit=request.waitingForModel?2:3;
        appendWords(request,local,pair?Candidate.PAIR:Candidate.LEXICON,limit);
        if(request.waitingForModel&&!pair)request.extraLocal=local;
    }
    private void predict(){
        WordRequest request=wordRequest;
        if(request==null||!current(request))return;
        releaseWeights();
        predicting=true;
        String prompt=request.prompt;
        if("fa".equals(request.layout))prompt=PersianPairs.normalize(prompt);
        boolean prefix=!request.prefix.isEmpty();
        runner.submit(prompt,prefix?NativeLanguage.Mode.PREFIX:NativeLanguage.Mode.NEXT_WORD,output->{
            finishPrediction(request,output);
        },reason->{
            if(android.util.Log.isLoggable("TinyASR.Candidates",android.util.Log.DEBUG))
                android.util.Log.d("TinyASR.Candidates",reason);
            finishPrediction(request,"");
        });
    }
    private void finishPrediction(WordRequest request,String output){
        predicting=false;
        if(!current(request))return;
        request.waitingForModel=false;
        List<String> words;
        if(request.prefix.isEmpty())words=Writing.chips(output);
        else{
            TypingLexicon table=activeLexicon();
            words=table==null?Collections.emptyList():Writing.completions(request.prefix,output);
            if(table!=null)words.removeIf(word->!table.attested(word));
        }
        appendWords(request,words,Candidate.MODEL,3);
        appendWords(request,request.extraLocal,Candidate.LEXICON,3);
    }
    private enum Candidate { LEXICON, PAIR, MODEL }
    private void appendWords(WordRequest request,List<String> words,Candidate source,int limit){
        for(String word:words){
            if(request.shown.size()>=limit)break;
            String id=("fa".equals(request.layout)?PersianPairs.normalize(word):word)
                .toLowerCase(Locale.forLanguageTag(request.layout));
            if(request.shown.contains(id))continue;
            LinearLayout slot=(LinearLayout)wordStrip.getChildAt(request.shown.size());
            request.shown.add(id);
            boolean pair=source==Candidate.PAIR;
            String label=pair?word+"\nواژه‌نامه":word;
            String action=pair?"Insert dictionary word ":request.prefix.isEmpty()?"Insert word ":"Complete word ";
            tool(slot,label,action+word,48,source==Candidate.MODEL?normal():mod(),true,()->{
                if(!current(request))return;
                LanguageEditor target=request.editor;
                int from=target.start-request.prefix.length();
                if(target.replace(from,target.end,word,()->wordRequest==request&&canPredict()&&
                        target.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()))){
                    undoKey=null;
                    edited();
                }
            });
            slot.getChildAt(0).setOnTouchListener(LetterRow::release);
        }
        if(!request.shown.isEmpty()){
            LinearLayout bar=(LinearLayout)wordStrip.getParent();
            for(int i=1;i<=pinCount;i++)bar.getChildAt(i).setVisibility(View.GONE);
            wordStrip.setVisibility(View.VISIBLE);
        }
    }
    private boolean correctWordOnSpace(){
        TypingLexicon table=activeLexicon();
        if(table==null||!typingField()||!language.enabled(LanguageSettings.AUTOCORRECT))return false;
        LanguageEditor editor=typingEditor();
        if(editor==null)return false;
        String word=editor.currentWord(), corrected=table.autocorrect(word);
        return corrected!=null&&applyKeyCorrection(editor,word,corrected+" ",word);
    }
    private boolean applyKeyCorrection(LanguageEditor editor,String removed,String added,String literal){
        if(!editor.replace(editor.start-removed.length(),editor.end,added,()->typingField()&&visible()&&
                editor.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection())))return false;
        undoKey=new KeyUndo(editor,removed,added,literal);
        return true;
    }
    private boolean undoLastCorrection(){
        KeyUndo undo=undoKey;
        undoKey=null;
        if(undo==null)return false;
        LanguageEditor now=typingEditor();
        if(now==null||!now.followsEdit(undo.editor,undo.removed,undo.added))return false;
        return now.replace(now.start-undo.added.length(),now.end,undo.literal,()->typingField()&&visible()&&
            now.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()));
    }

    private boolean canSuggest(){
        return clipboardManager!=null&&live==null&&visible()&&
                clipboardEnabled()&&!terminalConnection()&&getCurrentInputConnection()!=null&&
                (!protectedField()||RecentClip.maskedField(getCurrentInputEditorInfo()));
    }
    private void watchClips(){
        if(watching||!canSuggest())return;
        try{
            clipboardManager.addPrimaryClipChangedListener(onClip);
            watching=true;
            refreshClip();
        }catch(RuntimeException unavailable){stopClips();}
    }
    private void stopClips(){
        collectNext=false;
        clearHistoryLabels();
        if(watching){
            watching=false;
            try{clipboardManager.removePrimaryClipChangedListener(onClip);}catch(RuntimeException ignored){}
        }
        main.removeCallbacks(expireClip);
        main.removeCallbacks(pendingClipRefresh);
        suggestion=null;
        if(clipLabel!=null){clipLabel.setText("");clipLabel=null;}
    }
    private void refreshClip(){
        if(!watching)return;
        if(!canSuggest()){stopClips();return;}
        // Defer clipboard-driven re-layout until UP/CANCEL, including candidate and history taps.
        main.removeCallbacks(pendingClipRefresh);
        if(pressed(surface)){
            main.postDelayed(pendingClipRefresh,60);
            return;
        }
        RecentClip next=null;
        EditorInfo editor=getCurrentInputEditorInfo();
        boolean collect=collectNext&&historyEnabled();
        collectNext=false;
        try{
            next=RecentClip.inspect(clipboardManager,editor,dismissed,collect?history:null);
            if(collect)scheduleHistoryExpiry();
            if(next==null&&historyEnabled()&&NumberPad.requested(inputType())&&dismissed==0){
                ArrayList<ClipHistory.Item> matches=history.matching(inputType(),0);
                if(!matches.isEmpty())next=new RecentClip(matches.get(0));
            }
        }catch(RuntimeException ignored){/* unavailable or restricted by Android */}
        if(next==null&&suggestion==null&&!clipboard)return;
        if(clipLabel!=null)clipLabel.setText("");
        suggestion=next;
        main.removeCallbacks(expireClip);
        if(next!=null&&next.saved==null)main.postDelayed(expireClip,next.time+RecentClip.TTL-System.currentTimeMillis());
        if(!panelOpen()||clipboard)render();
    }
    private boolean pressed(View v){
        if(v==null)return false;
        if(v.isPressed())return true;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(pressed(group.getChildAt(i)))return true;
        }
        return false;
    }
    private boolean historyEnabled(){
        return !clipboardBlocked()&&!terminalConnection()&&pref(ClipHistory.KEY,false);
    }
    private void clearHistoryLabels(){
        for(TextView label:historyLabels)label.setText("");
        historyLabels.clear();
    }
    private void clearHistory(){
        main.removeCallbacks(expireHistory);
        history.clear();clearHistoryLabels();
        if(suggestion!=null&&suggestion.saved!=null){
            suggestion=null;
            if(clipLabel!=null){clipLabel.setText("");clipLabel=null;}
        }
    }
    private void scheduleHistoryExpiry(){
        main.removeCallbacks(expireHistory);
        long delay=history.prune(System.currentTimeMillis());
        if(delay>0)main.postDelayed(expireHistory,delay);
    }
    private void expireHistory(){
        scheduleHistoryExpiry();
        if(clipboard||suggestion!=null&&suggestion.saved!=null)refreshClip();
    }
    private void hideClip(){
        if(suggestion==null)return;
        dismissed=suggestion.time;
        suggestion=null;
        main.removeCallbacks(expireClip);
        if(clipLabel!=null){clipLabel.setText("");clipLabel=null;}
        if(showing&&live==null)render();
    }
    private void clipActions(LinearLayout bar){
        EditorInfo editor=getCurrentInputEditorInfo();
        InputConnection target=getCurrentInputConnection();
        RecentClip item=suggestion;
        long revision=clipRevision;
        int field=editor.fieldId,type=editor.inputType;
        TextView label=new TextView(this);
        if(clipLabel!=null)clipLabel.setText("");
        clipLabel=label;
        label.setText(item.label);
        label.setTextColor(fg());
        label.setGravity(Gravity.CENTER);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setPadding(dp(14),0,dp(14),0);
        label.setSaveEnabled(false);
        plate(label,normal(),18,4,6);
        action(label,item.masked?"Insert masked clipboard item":item.saved!=null?"Insert recent number":"Paste recent clipboard item",()->{
            if(!canSuggest()||editor!=getCurrentInputEditorInfo()||target!=getCurrentInputConnection()||
                    suggestion!=item||revision!=clipRevision||editor.fieldId!=field||editor.inputType!=type)return;
            hideClip();
            try{
                if(canSuggest()&&editor==getCurrentInputEditorInfo()&&target==getCurrentInputConnection()&&
                        !(item.saved==null?item.paste(clipboardManager,editor,target):pasteSaved(target,item.saved)))
                    message("Paste unavailable here");
            }catch(RuntimeException ignored){message("Paste unavailable here");}
        });
        label.setOnTouchListener(LetterRow::release);
        bar.addView(label,new LinearLayout.LayoutParams(0,dp(48),1));
        icon(bar,"close","Dismiss clipboard suggestion",mod(),()->hideClip());
    }
    private boolean clipboardEnabled(){
        return store!=null&&store.prefs.getBoolean("clipboardActions",true);
    }
    private boolean clipboardBlocked(){
        return protectedField()||terminalConnection()||!clipboardEnabled();
    }
    private boolean pasteSaved(InputConnection target,ClipHistory.Item item){
        return target==getCurrentInputConnection()&&canSuggest()&&historyEnabled()&&history.contains(item)&&
                RecentClip.compatible(item.value,inputType())&&target.commitText(item.value,1);
    }
    private void clipboardPanel(){
        boolean restricted=clipboardBlocked(),enabled=historyEnabled();
        int direction=getResources().getConfiguration().getLayoutDirection();
        if(restricted||!canSuggest())return;
        if(suggestion!=null)clipActions(row());
        if(enabled){
            ArrayList<ClipHistory.Item> items=history.matching(inputType(),suggestion==null?0:suggestion.time);
            LinearLayout heading=row();
            heading.setLayoutDirection(direction);
            TextView title=new TextView(this);
            title.setText("Recent · 3 min");
            title.setTextColor(fg());
            title.setGravity(Gravity.CENTER);
            add(heading,title,1.6f,48,0);
            tool(heading,"Clear","Clear clipboard history",48,mod(),true,()->{
                if(historyEnabled()){clearHistory();render();}
            });
            if(!items.isEmpty()){
                ScrollView scroll=new ScrollView(this);
                scroll.setSaveEnabled(false);
                LinearLayout list=new LinearLayout(this);
                list.setOrientation(LinearLayout.VERTICAL);
                scroll.addView(list,-1,-2);
                surface.addView(scroll,-1,dp(Math.min(items.size(),suggestion==null?2:1)*48));
                for(ClipHistory.Item item:items)historyRow(list,item,direction);
            }else if(suggestion==null){
                TextView empty=new TextView(this);
                empty.setText("No compatible recent copies");
                empty.setTextColor(fg());empty.setGravity(Gravity.CENTER);
                add(row(),empty,1,48,0);
            }
        }else{
            TextView note=new TextView(this);
            note.setText("Keep 4 short copies in memory for 3 minutes. Only new copies while visible. Avoid secrets.");
            note.setGravity(Gravity.CENTER);
            note.setMaxLines(3);fit(note,11,14);note.setTextColor(fg());
            note.setPadding(dp(10),0,dp(10),0);
            add(row(),note,1,56,0);
            tool(row(),"Enable recent history","Enable recent history",48,mod(),true,()->{
                if(canSuggest()&&!clipboardBlocked())store.prefs.edit().putBoolean(ClipHistory.KEY,true).apply();
            });
        }
        LinearLayout actions=row();
        actions.setLayoutDirection(direction);
        clipboardCard(actions,"copy","Copy","Copy selection",56,false,()->editorAction(android.R.id.copy));
        clipboardCard(actions,"cut","Cut","Cut selection",56,false,()->editorAction(android.R.id.cut));
        clipboardCard(actions,"lock","Privacy","Clipboard privacy settings",56,false,()->openSettings("clipboard"));
    }
    private void historyRow(LinearLayout list,ClipHistory.Item item,int direction){
        EditorInfo editor=getCurrentInputEditorInfo();
        InputConnection target=getCurrentInputConnection();
        int field=editor.fieldId,type=editor.inputType;
        LinearLayout bar=new LinearLayout(this);
        bar.setLayoutDirection(direction);
        TextView text=new TextView(this);
        text.setText(item.label);text.setGravity(Gravity.CENTER);text.setTextColor(fg());
        text.setSingleLine();text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setPadding(dp(12),0,dp(12),0);text.setSaveEnabled(false);
        historyLabels.add(text);
        plate(text,normal(),14,4,3);
        action(text,"Insert recent copy",()->{
            if(editor!=getCurrentInputEditorInfo()||editor.fieldId!=field||editor.inputType!=type)return;
            try{if(!pasteSaved(target,item))message("Paste unavailable here");}
            catch(RuntimeException ignored){message("Paste unavailable here");}
        });
        add(bar,text,1,48,0);
        icon(bar,"close","Remove recent copy",mod(),()->{
            if(historyEnabled()){history.remove(item);scheduleHistoryExpiry();render();}
        });
        list.addView(bar,-1,dp(48));
    }
    private void clipboardCard(LinearLayout row,String symbol,String label,String description,int height,
                               boolean restricted,Runnable click){
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.addView(new Glyph(this,symbol,fg(),21),dp(32),dp(26));
        TextView name=new TextView(this);
        name.setText(label);
        name.setGravity(Gravity.CENTER);
        name.setTextColor(fg());
        fit(name,10,13);
        card.addView(name,new LinearLayout.LayoutParams(-1,dp(18)));
        action(card,description,click);
        plate(card,normal(),15,3,3);
        if(restricted)disable(card);
        add(row,card,1,height,0);
    }
    private void editPanel(int h){
        boolean restricted=clipboardBlocked();
        LinearLayout arrows=row();
        String[] directions={"left","up","down","right"};
        int[] codes={KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT};
        for(int i=0;i<4;i++){
            int code=codes[i];
            glyph(arrows,directions[i],"Move cursor "+directions[i],1,h,normal(),fg(),22,()->cursor(code));
        }
        LinearLayout edits=row();
        tool(edits,"Select all","Select all",h,normal(),true,()->editorAction(android.R.id.selectAll));
        tool(edits,"Cut","Cut selection",h,normal(),!restricted,()->editorAction(android.R.id.cut));
        tool(edits,"Copy","Copy selection",h,normal(),!restricted,()->editorAction(android.R.id.copy));
        tool(edits,"Paste","Paste into editor",h,normal(),!restricted,()->editorAction(android.R.id.paste));
        LinearLayout bottom=row();
        glyph(bottom,"undo","Undo",1,h,mod(),fg(),22,()->editorAction(android.R.id.undo));
        glyph(bottom,"redo","Redo",1,h,mod(),fg(),22,()->editorAction(android.R.id.redo));
        tool(bottom,"ABC","Return to letters",h,mod(),true,this::typingKeyboard);
        glyph(bottom,"keyboard","Choose system keyboard",1,h,mod(),fg(),22,this::picker);
    }
    private void typingKeyboard(){navigate(Page.TYPING);}
    private void navigate(Page destination){
        if(NumberPad.requested(inputType())&&KeyboardLogic.password(inputType()))return;
        if(live!=null&&!owns(generation)){abort();return;}
        // Switching from a visible preview to letters must free the word strip immediately.
        if(destination==Page.TYPING&&page==Page.VOICE&&suggestion!=null&&!protectedField()){
            dismissed=suggestion.time;
            suggestion=null;
            main.removeCallbacks(expireClip);
            if(clipLabel!=null){clipLabel.setText("");clipLabel=null;}
            page=destination;closePanels();render();return;
        }
        // Toolbar pins can include the reciprocal shortcut. Refresh its icon and label if so.
        boolean keepToolbar=wordStrip==null&&!(destination==Page.TYPING&&language!=null&&
                language.enabled(LanguageSettings.PREDICT))&&page!=Page.NUMBERS&&destination!=Page.NUMBERS&&!panelOpen()&&mode!=3&&!Shortcut.pins(savedPins()).contains(Shortcut.VOICE);
        page=destination;
        closePanels();
        render(keepToolbar);
    }
    private void pageKey(LinearLayout row,Page destination,float weight,int height){
        if(destination==Page.NUMBERS){
            TextView pad=key(row,"123","Show number pad",weight,height,mod(),15,()->navigate(Page.NUMBERS));
            pad.setTag(destination);
            return;
        }
        boolean letters=destination==Page.TYPING;
        View key=glyph(row,letters?"keyboard":"wave",letters?"Show typing keyboard":"Show voice pad",
                weight,height,mod(),fg(),letters?22:19,()->navigate(destination));
        key.setTag(destination);
    }
    private boolean borders(){return store!=null&&store.prefs.getBoolean("keyBorders",false);}
    private void themePanel(){
        LinearLayout options=row();
        String[] names={"System","Light","Dark"};
        for(int i=0;i<names.length;i++){
            int value=i;
            tool(options,names[i],names[i]+" theme",48,store.prefs.getInt("theme",0)==i?primary():normal(),
                    true,()->{store.prefs.edit().putInt("theme",value).apply();render();});
        }
        LinearLayout controls=row();
        String label="Key borders · "+(borders()?"On":"Off");
        tool(controls,label,label,48,borders()?primary():normal(),true,
                ()->store.prefs.edit().putBoolean("keyBorders",!borders()).apply());
        tool(controls,"Done","Finish theme",48,mod(),true,()->{mode=symbolPage();theming=false;render();});
    }
    private void resizePanel(int h){
        LinearLayout size=row();
        tool(size,"−","Decrease key height",48,normal(),h>40,()->height(Math.max(40,h-4)));
        tool(size,h+" dp","Reset to 48 dp",48,mod(),true,()->height(48));
        tool(size,"+","Increase key height",48,normal(),h<64,()->height(Math.min(64,h+4)));
        LinearLayout confirm=row();
        tool(confirm,"Done","Finish resizing",48,primary(),true,()->{mode=symbolPage();resizing=false;render();});
    }
    private void height(int value){
        store.prefs.edit().putInt("height",value).apply();
        render();
        surface.announceForAccessibility(value+" dp");
    }
    private void voiceKeys(){
        LinearLayout edits=row();
        edits.setLayoutDirection(pref("mirrorVoice",false)?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        TextView space=key(edits,"Space","Insert space • hold for Android keyboard picker",1.25f,48,normal(),14,()->text(" "));
        space.setOnLongClickListener(this::holdSpace);
        key(edits,fa?"،":",","Comma",1,48,mod(),20,()->text(fa?"،":","));
        key(edits,".","Full stop",1,48,mod(),20,()->text("."));
        View del=glyph(edits,"back","Delete",1,48,mod(),fg(),21,this::erase);
        repeat(del);
        if(padShortcut())pageKey(edits,Page.NUMBERS,1,48);
        pageKey(edits,Page.TYPING,1,48);
        glyph(edits,"enter","Enter or editor action",1,48,mod(),fg(),21,this::enter);
    }
    private void padSymbol(LinearLayout row,String symbols,int index,int h){
        if(index>=symbols.length()){pad(row,1);return;}
        String value=symbols.substring(index,index+1);
        key(row,value.equals(" ")?"Space":value,value.equals(" ")?"Insert space":value,
                1,h,normal(),value.equals(" ")?14:22,()->text(value));
    }
    private void numberPad(int h){
        int type=inputType();
        boolean numeric=NumberPad.requested(type);
        boolean pin=numeric&&KeyboardLogic.password(type);
        EditorInfo info=getCurrentInputEditorInfo();
        Locale locale=info!=null&&info.hintLocales!=null&&!info.hintLocales.isEmpty()?
                info.hintLocales.get(0):getResources().getConfiguration().getLocales().get(0);
        String extra=NumberPad.symbols(type,locale);
        // Keep the familiar four-column pitch. More symbols go in the navigation row.
        if(!pin){
            LinearLayout top=row();
            pageKey(top,Page.TYPING,1,h);
            if(!numeric)pageKey(top,Page.VOICE,1,h);
            else if(!clipboardBlocked())glyph(top,"clipboard","Clipboard",1,h,mod(),fg(),21,()->runTool(Shortcut.PASTE));
            for(int i=2;i<extra.length();i++)padSymbol(top,extra,i,h);
            glyph(top,"globe","Choose system keyboard",1,h,mod(),fg(),21,this::picker);
        }
        for(int i=0;i<4;i++){
            LinearLayout cells=row();
            for(int j=0;j<3;j++){
                if(i==3&&j!=1){padSymbol(cells,extra,j/2,h);continue;}
                String digit=Integer.toString(i==3?0:i*3+j+1);
                key(cells,digit,digit,1,h,normal(),23,()->text(digit));
            }
            if(i==0)repeat(glyph(cells,"back","Delete",1,h,mod(),fg(),23,this::erase));
            if(i==1)glyph(cells,"left","Move cursor left",1,h,mod(),fg(),22,()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));
            if(i==2)glyph(cells,"right","Move cursor right",1,h,mod(),fg(),22,()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
            if(i==3)glyph(cells,"enter","Enter or editor action",1,h,primary(),0xff163348,22,this::enter);
        }
    }
    private boolean holdSpace(View key){
        if(key.isEnabled()&&key.isShown()&&visible())picker();
        return true; // Android consumes the hold even if switching is blocked.
    }
    private void spaceGestures(View space,boolean immediate){
        class Gesture implements View.OnTouchListener,View.OnLongClickListener {
            float anchor;
            boolean moving,held;
            @Override public boolean onLongClick(View view){
                held=true;
                return holdSpace(view);
            }
            @Override public boolean onTouch(View view,MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        anchor=event.getX();moving=held=false;return false;
                    case MotionEvent.ACTION_MOVE:
                        if(held)return true;
                        float delta=event.getX()-anchor;
                        int steps=(int)(delta/dp(14));
                        if(steps!=0){
                            moving=true;
                            view.cancelLongPress();
                            view.setPressed(false);
                            for(int i=0;i<Math.abs(steps);i++)
                                sendDownUpKeyEvents(steps<0?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
                            anchor+=steps*dp(14);
                        }
                        return moving;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if(moving){view.setPressed(false);return true;}
                        if(immediate&&!held)return LetterRow.release(view,event);
                }
                return false;
            }
        }
        Gesture gesture=new Gesture();
        space.setOnTouchListener(gesture);
        space.setOnLongClickListener(gesture);
    }
    private LinearLayout letterRow(LetterRow.Pattern pattern){
        LetterRow row=new LetterRow(this,pattern,dp(3),dark(),borders());
        surface.addView(row);
        return row;
    }
    private final class LetterTap implements View.OnTouchListener {
        final boolean immediate;
        float downX,downY;
        boolean moved;
        MotionEvent release;
        LetterTap(boolean immediate){this.immediate=immediate;}

        @Override public boolean onTouch(View key,MotionEvent event){
            boolean correction=typingField()&&language.enabled(LanguageSettings.TOUCH);
            if(!correction)return immediate&&LetterRow.release(key,event);
            float x=event.getX(),y=event.getY();
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:downX=x;downY=y;moved=false;break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    moved|=Math.hypot(x-downX,y-downY)>Math.min(key.getWidth(),key.getHeight())*.18;
                    break;
                case MotionEvent.ACTION_CANCEL:moved=true;break;
                default:break;
            }
            if(event.getActionMasked()!=MotionEvent.ACTION_UP)return false;
            if(!moved&&event.getPointerCount()==1)release=event;
            try{return LetterRow.release(key,event);}
            finally{release=null;}
        }

        void type(View key,String rendered){
            if(release==null||!nearbyKey(key,rendered,release.getX(),release.getY()))text(rendered);
        }
    }

    private boolean nearbyKey(View key,String literal,float x,float y){
        TypingLexicon table=activeLexicon();
        if(table==null||!typingField()||!language.enabled(LanguageSettings.TOUCH)||
                key.getWidth()<=0||key.getHeight()<=0||x<0||y<0||x>=key.getWidth()||y>=key.getHeight())return false;
        double edge=Math.min(Math.min(x,key.getWidth()-x)/key.getWidth(),
                             Math.min(y,key.getHeight()-y)/key.getHeight());
        if(edge>.14)return false; // Centered taps always retain their literal key.
        LanguageEditor editor=typingEditor();
        if(editor==null||editor.start!=editor.end||editor.endsInsideWord())return false;
        String prefix=editor.currentWord();
        if(!table.mayCorrectTap(prefix,literal))return false;
        Rect hit=new Rect();
        key.getDrawingRect(hit);
        surface.offsetDescendantRectToMyCoords(key,hit);
        float px=hit.left+x,py=hit.top+y;
        Rect neighbor=new Rect();
        String corrected=null;
        for(int i=1;i<surface.getChildCount();i++){
            if(!(surface.getChildAt(i) instanceof LinearLayout))continue;
            LinearLayout cells=(LinearLayout)surface.getChildAt(i);
            for(int j=0;j<cells.getChildCount();j++){
                View candidate=cells.getChildAt(j);
                if(candidate==key||!(candidate.getTag() instanceof LetterTap)||!candidate.isShown())continue;
                candidate.getDrawingRect(neighbor);
                surface.offsetDescendantRectToMyCoords(candidate,neighbor);
                if(!adjacentAtTouch(hit,neighbor,px,py))continue;
                String letter=((TextView)candidate).getText().toString();
                if(!table.strongTapWord(prefix,letter))continue;
                if(corrected!=null&&!corrected.equals(letter))return false;
                corrected=letter;
            }
        }
        if(corrected==null||!applyKeyCorrection(editor,"",corrected,literal))return false;
        edited();
        return true;
    }

    static boolean adjacentAtTouch(Rect a,Rect b,float x,float y){
        if(a.width()<=0||a.height()<=0||b.width()<=0||b.height()<=0)return false;
        float gapX=Math.max(0,Math.max(a.left,b.left)-Math.min(a.right,b.right));
        float gapY=Math.max(0,Math.max(a.top,b.top)-Math.min(a.bottom,b.bottom));
        if(gapX>Math.min(a.width(),b.width())*.15f||gapY>Math.min(a.height(),b.height())*.15f)return false;
        float dx=Math.max(0,Math.max(b.left-x,x-b.right))/Math.min(a.width(),b.width());
        float dy=Math.max(0,Math.max(b.top-y,y-b.bottom))/Math.min(a.height(),b.height());
        // Prefer a shared edge over a corner where multiple neighbors are plausible.
        return dx+dy<=.17f&&(dx==0||dy==0);
    }

    private void typingRows(int h,boolean numbers){
        boolean english=mode==0&&typing.equals("en");
        boolean persian=mode==0&&typing.equals("fa");
        if(mode==0&&numbers){
            LinearLayout nums=english||persian?letterRow(LetterRow.Pattern.EVEN):row();
            String seq=fa?"۱۲۳۴۵۶۷۸۹۰":"1234567890";
            for(char ch:seq.toCharArray())key(nums,""+ch,""+ch,1,h-8,board(),17,()->text(""+ch));
        }
        TypingLayouts layout=TypingLayouts.by(typing);
        String[][] letters=mode==0?layout.rows:KeyboardLogic.rows(fa,mode);
        String digits=typing.equals("fa")?"۱۲۳۴۵۶۷۸۹۰":typing.equals("en")?"1234567890":"";
        boolean hints=mode==0&&!numbers;
        for(int i=0;i<letters.length;i++){
            LinearLayout r;
            if(english&&i==1)r=letterRow(LetterRow.Pattern.HOME);
            else if(english&&i==2)r=letterRow(LetterRow.Pattern.SHIFT);
            else if(english||persian)r=letterRow(LetterRow.Pattern.EVEN);
            else r=row();
            boolean stagger=!english&&i==1&&mode==0&&letters[1].length<letters[0].length;
            if(stagger)pad(r,.5f);
            float side=english?1.5f:persian?1:1.72f;
            if(i==2&&mode==0&&!persian){
                Glyph modifier=(Glyph)glyph(r,caps?"caps":"shift",shiftLabel(),side,h,mod(),shiftInk(),24,this::shift);
                if(english)((LetterRow)r).onShift(()->{
                    modifier.updateShift(caps,shiftInk());
                    modifier.setContentDescription(shiftLabel());
                });
            }
            for(int j=0;j<letters[i].length;j++){
                String raw=letters[i][j];
                String s=mode==0?TypingLayouts.key(raw,shift,typing):raw;
                String variants=mode==0?layout.variants(raw):"";
                String digit=hints&&i==0&&j<digits.length()?digits.substring(j,j+1):null;
                String extra=digit==null?variants:digit+variants;
                String suffix=extra.isEmpty()?"":" • hold for "+extra;
                // Reserve the same hint space above Persian ج without inventing an eleventh digit.
                String hint=persian&&hints&&i==0&&digit==null?"":digit;
                LetterTap touch=mode==0?new LetterTap(english||persian):null;
                TextView v=key(r,s,s+suffix,1,h,board(),mode==0?21:mode==3?24:19,hint,KeyFace.LETTER,
                        ()->text(english?TypingLayouts.key(raw,shift,"en"):s));
                if(touch!=null){
                    v.setTag(touch);
                    v.setOnTouchListener(touch);
                    action(v,s+suffix,()->touch.type(v,english?TypingLayouts.key(raw,shift,"en"):s));
                }
                if(english)((LetterRow)r).onShift(()->{
                    String label=TypingLayouts.key(raw,shift,"en");
                    v.setText(label);
                    v.setContentDescription(label+suffix);
                });
                if(!extra.isEmpty())v.setOnLongClickListener(held->{
                    if(english||persian||typingField()&&language.enabled(LanguageSettings.TOUCH))held.setPressed(false);
                    if(live!=null||!held.isEnabled()||!held.isShown()||!showing)return true;
                    if(variants.isEmpty())text(digit);
                    else{altLetters=extra;render();}
                    return true;
                });
            }
            if(stagger)pad(r,.5f);
            if(i==2){
                View del=glyph(r,"back","Delete",side,h,mod(),fg(),24,this::erase);
                repeat(del);
            }
        }
        LinearLayout bot=row();
        boolean abc=mode!=0;
        TextView symbols=key(bot,abc?"ABC":"?123",abc?"Return to letters":
                padShortcut()?"Numbers and symbols • hold for number pad":"Numbers and symbols",1.5f,h,mod(),14,()->{
            if(abc)typingKeyboard();else{mode=1;render();}
        });
        if(!abc&&padShortcut())symbols.setOnLongClickListener(v->{
            if(live==null&&v.isShown()&&v.isEnabled()&&padShortcut())navigate(Page.NUMBERS);
            return true;
        });
        if(mode==1||mode==2){
            key(bot,mode==1?"=\\<":"123","Switch symbol page",1.1f,h,board(),14,()->{mode=mode==1?2:1;render();});
        }else{
            TextView comma=key(bot,fa?"،":",","Comma • hold for emoji",.9f,h,board(),21,()->text(fa?"،":","));
            if(english||persian)comma.setOnTouchListener(LetterRow::release);
            comma.setOnLongClickListener(v->{mode=3;render();return true;});
        }
        View globe=glyph(bot,"globe","Switch typing language • hold for system keyboards",1,h,board(),fg(),21,this::changeLayout);
        globe.setOnLongClickListener(v->{picker();return true;});
        TextView space=key(bot,TypingLayouts.by(typing).label.split(" · ")[0],
            "Space • swipe to move cursor • hold for Android keyboard picker",2.84f,h,mod(),14,null,KeyFace.SPACE,()->text(" "));
        spaceGestures(space,english||persian);
        // Together with Space this uses the original 4.2 units. Period and Enter stay put.
        pageKey(bot,NumberPad.requested(inputType())?Page.NUMBERS:Page.VOICE,1.36f,h);
        TextView period=key(bot,".",fa?"Period • hold for Persian half space":"Period • hold for question mark",
                .9f,h,board(),21,()->text("."));
        if(english||persian)period.setOnTouchListener(LetterRow::release);
        period.setOnLongClickListener(v->{
            if(english||persian)v.setPressed(false);
            text(fa?"\u200c":"?");
            return true;
        });
        glyph(bot,"enter","Enter or editor action",1.5f,h,primary(),0xff163348,22,this::enter);
    }
    private void cachedRows(android.util.LruCache<String,LinearLayout[]> cache,String id,Runnable build){
        LinearLayout[] cached=cache.get(id);
        if(cached==null){
            int first=surface.getChildCount();
            build.run();
            cached=new LinearLayout[surface.getChildCount()-first];
            for(int i=0;i<cached.length;i++)cached[i]=(LinearLayout)surface.getChildAt(first+i);
            cache.put(id,cached);
            return;
        }
        for(LinearLayout row:cached){
            for(int j=0;j<row.getChildCount();j++)row.getChildAt(j).setPressed(false);
            surface.addView(row);
        }
    }
    private void render(){render(false);}
    private void render(boolean keepToolbar){
        if(surface==null)return;
        clearHistoryLabels();
        // Keep the same attached recording bar, including its live PCM history and controls.
        View header=review==null?recording:review;
        boolean keep=live==null?keepToolbar:surface.getChildAt(0)==header;
        if(keep)surface.removeViews(1,surface.getChildCount()-1);
        else surface.removeAllViews();
        int width=surface.getWidth()>0?Math.round(surface.getWidth()/getResources().getDisplayMetrics().density):
                getResources().getConfiguration().screenWidthDp;
        int hand=store==null?0:store.prefs.getInt("hand",0);
        int inset=hand==0?0:Math.max(0,Math.min(width-304,width/7));
        surface.setPadding(dp(3+(hand==2?inset:0)),0,dp(3+(hand==1?inset:0)),dp(4));
        surface.setBackgroundColor(board());
        int normalH=store==null?48:store.prefs.getInt("height",48);
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        int h=landscape?Math.min(37,normalH):normalH;
        boolean numbers=store!=null&&store.prefs.getBoolean("numberRow",false);
        int panelH=(4*h+(numbers?h-8:0))/3;
        boolean autoPad=page==Page.NUMBERS&&NumberPad.requested(inputType());
        if(autoPad&&suggestion!=null&&canSuggest()&&!clipboard)clipActions(row());
        if(autoPad&&clipboard){
            LinearLayout top=row();
            icon(top,"return","Close panel",primary(),()->{closePanels();render();});
            pad(top,1);
        }
        if(!keep&&!autoPad){
            if(live!=null)surface.addView(header,new LinearLayout.LayoutParams(-1,review==null?dp(48):-2));
            else toolbar(width-inset-6);
        }
        if(chooseLayout){
            LinearLayout list=null;
            int idx=0;
            for(String code:layouts()){
                if(idx++%(h<40?4:3)==0)list=row();
                String label=TypingLayouts.by(code).label;
                tool(list,label.split(" · ")[0],"Use "+label,Math.min(h,48),code.equals(typing)?normal():mod(),
                    true,()->useLayout(code));
            }
            LinearLayout r=row();
            tool(r,"System","Choose system keyboard",Math.min(h,48),mod(),true,this::picker);
        }else if(!altLetters.isEmpty()){
            LinearLayout r=row();
            altLetters.codePoints().forEach(cp->{
                String a=new String(Character.toChars(cp));
                boolean mark=cp==0x0654;
                key(r,mark?"◌"+a:a,mark?"Hamza above":a,1,48,normal(),21,
                        ()->{altLetters="";text(TypingLayouts.key(a,shift,typing));render();});
            });
        }else if(writing!=null)writing.draw(panelH);
        else if(tools){
            boolean ai=languageAllowed(LanguageSettings.ENABLE);
            int columns=width-inset<320?3:4;
            int height=4*h+(numbers?h-8:0);
            String key=height+":"+columns+":"+dark()+":"+page+":"+clipboardBlocked()+":"+toolPage+":"+ai+
                    ":"+(ai&&language.ready(language.selected()));
            cachedRows(grid,key,()->expandedTools(height,columns,ai));
        }
        else if(clipboard)clipboardPanel();
        else if(editing)editPanel(panelH);
        else if(resizing)resizePanel(normalH);
        else if(theming)themePanel();
        else if(page==Page.NUMBERS&&mode!=3)numberPad(landscape?h:Math.max(h,48));
        else if(page==Page.VOICE&&mode!=3)cachedRows(rows,"voice:"+fa+":"+dark()+":"+borders(),this::voiceKeys);
        else if(mode==0)cachedRows(rows,typing+":"+shift+":"+caps+":"+h+":"+numbers+":"+dark()+":"+borders(),
                ()->typingRows(h,numbers));
        else typingRows(h,numbers);
        if(live!=null)freezeKeys();
        else{loadTypingData();queueWords();}
    }
    private void freezeKeys(){
        // Navigation cannot write text, launch the system picker or start capture.
        for(int i=1;i<surface.getChildCount();i++){
            LinearLayout keys=(LinearLayout)surface.getChildAt(i);
            for(int j=0;j<keys.getChildCount();j++){
                View key=keys.getChildAt(j);
                key.cancelLongPress();
                key.setPressed(false);
                key.setEnabled(key.getTag() instanceof Page||
                        (key.getTag()==ENTER&&terminal==null&&capturing().state.phase()==DictationState.Phase.LISTENING));
            }
        }
    }
    private int shiftInk(){return shift?(dark()?primary():0xff174c7c):fg();}
    private String shiftLabel(){return fa?"Hamza":caps?"Shift, caps lock":shift?"Shift, on":"Shift";}
    private void shift(){
        if(fa){text("ٔ");return;}
        long now=SystemClock.elapsedRealtime();
        if(now-lastShift<360){caps=!caps;shift=caps;}
        else{caps=false;shift=!shift;}
        lastShift=now;
        refreshCase();
    }
    private void refreshCase(){
        if(!typing.equals("en")||!(surface.getChildAt(1) instanceof LetterRow)){
            render();
            return;
        }
        // Keep active fingers on their original views, including across one-shot Shift.
        // The cache key includes case, so discard references under the previous case.
        rows.evictAll();
        for(int i=1;i<surface.getChildCount();i++){
            View row=surface.getChildAt(i);
            if(row instanceof LetterRow)((LetterRow)row).refreshLabels();
        }
    }
    private void editorAction(int action){
        if(live!=null||clipboardBlocked()&&(action==android.R.id.cut||action==android.R.id.copy||action==android.R.id.paste))return;
        InputConnection c=getCurrentInputConnection();
        if(c==null||!c.performContextMenuAction(action))message("Action unavailable in this editor");
    }
    private void repeat(View b){
        class DeletePress implements View.OnTouchListener,Runnable {
            boolean repeated;
            @Override public void run(){
                if(!b.isPressed()||!b.isEnabled()||!b.isShown()||live!=null||!visible())return;
                repeated=true;
                erase();
                main.postDelayed(this,65);
            }
            @Override public boolean onTouch(View key,MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        main.removeCallbacks(this);
                        repeated=false;
                        main.postDelayed(this,430);
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        main.removeCallbacks(this);
                        break;
                    case MotionEvent.ACTION_UP:
                        main.removeCallbacks(this);
                        if(repeated){
                            key.setPressed(false);
                            return true;
                        }
                        if(key.getParent() instanceof LetterRow)return LetterRow.release(key,event);
                        break;
                }
                return false;
            }
        }
        b.setOnTouchListener(new DeletePress());
    }
}
