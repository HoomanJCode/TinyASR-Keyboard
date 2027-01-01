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
public class KeyboardService extends InputMethodService {
    boolean startsOnVoice(){return false;}
    private boolean quickSwitch(){return pref("quickSwitch",true);}
    // Android can keep the previous component alive during a picker transition.
    private static KeyboardService foreground;
    static boolean noteContextSafe(){
        KeyboardService ime=foreground;
        return ime==null || (!ime.protectedField() && !ime.terminalConnection() && ime.live==null);
    }
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());

    private ModelStore store;
    private PersonalWords personal;
    private final ManualCorrection manualCorrection = new ManualCorrection();
    // An editor cannot reliably tell us which parts of its current text came from an IME paste.
    private final android.util.LruCache<String,Boolean> pastedFields = new android.util.LruCache<>(16);
    private String editorKey() {
        EditorInfo info = getCurrentInputEditorInfo();
        return info == null ? "" : info.packageName + "/" + info.fieldId;
    }
    private boolean canLearn() {
        return personal != null && !keyboardTestEditor() && !Pinyin.ID.equals(typing)
                && typingField() && visible() && pref(PersonalWords.LEARN, true);
    }
    private LanguageEditor correctionSnapshot() {
        return canLearn() && pastedFields.get(editorKey()) == null
                ? LanguageEditor.forCorrection(getCurrentInputEditorInfo(), getCurrentInputConnection()) : null;
    }
    private void resetLearning() {
        manualCorrection.reset();
        if (personal != null) personal.reset();
    }
    private void clipboardEdit() {
        clearCorrectionInput();
        cancelCorrectionReview(false);
        pastedFields.put(editorKey(), Boolean.TRUE);
        resetLearning();
    }
    private LinearLayout surface;
    private KeyPreview keyPreview;
    private void clearKeyPreview() {
        if (keyPreview != null) keyPreview.clear();
    }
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
        return KeyboardLogic.password(type)||!startsOnVoice()||
                (getCurrentInputEditorInfo()!=null&&protectedField()&&!TermuxInput.terminal(getCurrentInputEditorInfo()))?Page.TYPING:Page.VOICE;
    }
    private boolean padShortcut(){
        return NumberPad.requested(inputType())||store==null||store.prefs.getBoolean(NumberPad.SHORTCUT,true);
    }
    private boolean editing,resizing,theming,clipboard;
    private int pinCount;
    private TextView speechChip,clipLabel;
    private final List<TextView> clipPartLabels=new ArrayList<>(3);
    private View speechControl;
    private ClipboardManager clipboardManager;
    private RecentClip suggestion;
    private long dismissed,clipRevision;
    private boolean clipRefreshDeferred;
    private final ClipHistory history=new ClipHistory();
    private final Runnable expireHistory=this::expireHistory;
    private final ArrayList<TextView> historyLabels=new ArrayList<>();
    private boolean watching;
    private final Runnable expireClip=this::expireCurrent;
    private void expireCurrent(){
        if(alternateKeys!=null){
            clipRefreshDeferred=true;
            return;
        }
        if(pressed(surface)){main.postDelayed(expireClip,60);return;}
        hideClip();
    }
    private final Runnable pendingClipRefresh=this::refreshClip;
    private final ClipboardManager.OnPrimaryClipChangedListener onClip=()->{
        clipRevision++;
        dismissed=0;
        if(watching&&canSuggest()&&historyEnabled()){
            try{RecentClip.inspect(clipboardManager,getCurrentInputEditorInfo(),dismissed,history);}
            catch(RuntimeException unavailable){/* The system may revoke clipboard access. */}
            scheduleHistoryExpiry();
        }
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
    private int mode,generation;private String typing="en";private boolean chooseLayout;
    private AlternateKeys alternateKeys;
    private long lastShift=-1000;
    private LiveDictation live;
    private static final int MAX_QUEUED_KEYS=32;
    private static final long FINISH_TIMEOUT_MS=4500;
    private final ArrayDeque<Runnable> afterSpeech=new ArrayDeque<>();
    private Runnable finishDeadline;
    private boolean queueFull,enterQueued;
    private static final Object ENTER_KEY=new Object();
    private int speechSegment;
    private SpeechPreview reliable;
    private static final Object COMPOSE_KEY=new Object();
    private static final class SpeechPreview {
        final int segment;
        final String language,text;
        SpeechPreview(int segment,String language,String text){
            this.segment=segment;this.language=language;this.text=text;
        }
    }
    private int originalAction,originalType,originalField;

    private final NativeSpeech.Model weights=new NativeSpeech.Model();
    private final Runnable expire=()->worker.execute(weights::close);
    private void releaseWeights(){
        main.removeCallbacks(expire);
        if(!worker.isShutdown())worker.execute(weights::close);
    }
    private RecordingBar recording;
    private InputConnection owner;
    private EditorInfo editorAtStart;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private int theme(){return store==null?0:store.prefs.getInt("theme",0);}
    private boolean blue(){return theme()==BlueKeyboardTheme.ID;}
    private boolean dark(){int t=theme();return t==2||(t==0&&(getResources().getConfiguration().uiMode&48)==32);}
    private KeyboardDesign.Style keyStyle(){
        return KeyboardDesign.style(store==null?null:store.prefs);
    }
    private KeyboardDesign.Geometry typingGeometry(){
        return page==Page.TYPING&&!panelOpen()&&mode!=3
                ?KeyboardDesign.geometry(store==null?null:store.prefs):KeyboardDesign.Geometry.ORIGINAL;
    }
    private int board(){return keyStyle().board(dark(),blue()?BlueKeyboardTheme.BOARD:dark()?0xff232832:0xffe8eef5);}
    private int normal(){return keyStyle().key(dark(),blue()?BlueKeyboardTheme.KEY:dark()?0xff353d4a:0xffffffff);}
    private int mod(){return keyStyle().modifier(dark(),blue()?BlueKeyboardTheme.KEY:dark()?0xff414f65:0xffd2dfed);}
    private int fg(){return keyStyle().ink(dark(),blue()?BlueKeyboardTheme.INK:dark()?0xffedf2fa:0xff21313e);}
    private int primary(){return keyStyle().accent(dark(),blue()?BlueKeyboardTheme.ACCENT:dark()?0xffa8d5ff:0xffb4d8fa);}
    private int onPrimary(){return keyStyle().accentInk(dark(),blue()?0xffffffff:0xff163348);}
    private int recordingHeight(){return dp(blue()?62:48);}
    private GradientDrawable shape(int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){forgetTranscript();hideTranscript();if(FileTranscript.ready())FileTranscript.get().clear();if(writing!=null)dismissWriting();releaseLanguage();stopClips();clearHistory();abort();}
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if (KeyPreview.ENABLED.equals(key)) clearKeyPreview();
        if(KeyboardDesign.LAYOUT.equals(key)||KeyboardDesign.STYLE.equals(key)){
            clearCaches();
            if(showing&&surface!=null&&live==null)render();
            return;
        }
        if (LanguageSettings.PREDICT.equals(key) && !prefs.getBoolean(key, false)) showWordSlots(false);
        if(LanguageSettings.verificationKey(key)){
            LanguageModel selected=this.language==null?null:this.language.selected();
            if(selected==null||!key.endsWith(selected.sha))return;
        }
        if("developerMode".equals(key)||PersonalWords.LEARN.equals(key)||PersonalWords.CLEAR.equals(key)||PersonalWords.DATA.equals(key)&&!prefs.contains(key)){
            resetLearning();clearWords();queueWords();
        }
        if("typingLayouts".equals(key)&&showing&&surface!=null&&live==null){
            syncLayout();loadTypingData();render();return;
        }
        if(TypingDictionaries.CHANGED.equals(key)){
            dropTypingData();
            if(showing&&surface!=null&&live==null){loadTypingData();queueWords();}
            return;
        }
        if(key==null||key.startsWith("ai.")){
            requestLexicon(preferredTypingLayout());
            if(this.commandTarget!=null)abort();
            releaseLanguage();
            grid.evictAll();
            if(live==null&&showing&&surface!=null)render();
        }
        if(TermuxInput.PREFERENCE.equals(key)){
            if(terminal!=null)abort();
            else if(live==null&&showing&&TermuxInput.terminal(getCurrentInputEditorInfo()))render();
        }
        if("quickSwitch".equals(key)||NumberPad.SHORTCUT.equals(key)||"mirrorVoice".equals(key)){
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
        if(("keyBorders".equals(key)||"theme".equals(key)||"clipboardActions".equals(key)||VoiceNote.ENABLED.equals(key)||ClipHistory.KEY.equals(key))&&live==null&&showing&&surface!=null)render();
        if(key==null||key.startsWith("pack:")||key.startsWith("speech")||
                key.equals("liveTyping")||key.equals("voiceLanguage")||key.equals("recognitionMic"))abort();
    };
    @Override public void onCreate(){
        super.onCreate();
        clipboardManager=getSystemService(ClipboardManager.class);
        try{
            store=new ModelStore(this);
            personal=new PersonalWords(store.prefs);
            language=new LanguageSettings(this,store.prefs);
            runner=new LanguageRunner(this,main,worker,language);
            store.prefs.registerOnSharedPreferenceChangeListener(changed);
            requestLexicon(preferredTypingLayout());
        }
        catch(Exception e){store=null;}
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff,filter);
    }
    @Override public View onCreateInputView(){
        clearKeyPreview();
        stopClips();
        clearTake();
        clearCaches();
        page=initialPage();
        closePanels();
        surface=new LinearLayout(this){
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if(surface==this&&event.getActionMasked()==MotionEvent.ACTION_DOWN){
                    dismissAlternates();
                    cancelCorrectionReview(true);
                }
                if (surface == this && keyPreview != null) {
                    boolean allowed = showing && live == null && alternateKeys == null && !protectedField()
                            && !terminalConnection() && pref(KeyPreview.ENABLED, true);
                    keyPreview.observe(event, allowed,
                            blue() ? 0xffeaf5ff : dark() ? 0xff485d77 : 0xfff9fcff,
                            fg(), blue() ? BlueKeyboardTheme.ACCENT : dark() ? 0xff8097b2 : 0xff7e9db9);
                }
                boolean handled = super.dispatchTouchEvent(event);
                if (!handled && surface == this) clearKeyPreview();
                return handled;
            }
            @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                super.onSizeChanged(w,h,oldW,oldH);
                if (surface == this && (w != oldW || h != oldH)) {clearKeyPreview();dismissAlternates();}
                if(w!=oldW&&w>0&&(oldW>0||Math.abs(w-dp(getResources().getConfiguration().screenWidthDp))>2))
                    post(()->{if(surface==this&&isAttachedToWindow())render();});
            }
            @Override protected void onDetachedFromWindow(){
                if(surface==this){clearKeyPreview();releaseLanguage();stopClips();clearTake();}
                super.onDetachedFromWindow();
            }
            @Override public void onVisibilityAggregated(boolean visible){
                super.onVisibilityAggregated(visible);
                if(visible&&surface==this&&showing)post(KeyboardService.this::watchClips);
                if(!visible&&surface==this&&showing){
                    clearKeyPreview();
                    showWordSlots(false);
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
        keyPreview = new KeyPreview(surface, view -> view.getTag() == KeyPreview.CHARACTER
                || view.getTag() instanceof LetterTap);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        surface.setMotionEventSplittingEnabled(true);
        render();
        return surface;
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public void onStartInput(EditorInfo e,boolean restart){
        forgetTranscript();
        clearKeyPreview();
        releaseLanguage();stopClips();if(!restart||!sameField(e))dismissed=0;
        clearTake();
        clearCaches();
        super.onStartInput(e,restart);
        boolean same=restart&&sameField(e);
        int symbols=same?symbolPage():0;
        if(!same){
            page=initialPage();
            showWordSlots(false);
        }
        routedType=inputType();
        routedField=e==null?0:e.fieldId;
        routedPackage=e==null?null:e.packageName;
        routedPrivate=protectedField();
        VoiceOrbService.refresh();
        shift=caps=false;
        lastShift=-1000;
        closePanels();
        mode=symbols;
        if(!protectedField()&&(inputType()&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT)
            requestLexicon(preferredTypingLayout());
        // onStartInputView follows for the visible keyboard and performs the layout once.
    }
    @Override public void onStartInputView(EditorInfo e,boolean restart){
        if(foreground!=null&&foreground!=this)foreground.hidden();
        foreground=this;
        stopClips();
        clearTake();
        super.onStartInputView(e,restart);
        boolean same=restart&&sameField(e);
        int symbols=same?symbolPage():0;
        if(!same){
            page=initialPage();
            showWordSlots(false);
        }
        showing=true;
        VoiceOrbService.refresh();
        closePanels();
        mode=symbols;
        refreshSpeech();
        syncLayout();
        render();
        watchClips();
    }
    private void hidden(){clearKeyPreview();showWordSlots(false);if(foreground==this)foreground=null;showing=false;VoiceOrbService.refresh();releaseLanguage();stopClips();page=Page.VOICE;closePanels();clearTake();clearCaches();}
    // InputMethodService defaults can call finishComposingText. Termux flushes that to the PTY.
    private boolean terminalConnection(){
        return terminal!=null||TermuxInput.terminal(getCurrentInputEditorInfo());
    }
    @Override public void onFinishInputView(boolean finishing){
        if(finishing)forgetTranscript();
        boolean skipFlush=terminalConnection();
        hidden();
        if(!skipFlush)super.onFinishInputView(finishing);
    }
    @Override public void onFinishCandidatesView(boolean finishing){
        if(!terminalConnection())super.onFinishCandidatesView(finishing);
    }
    @Override public void onWindowHidden(){hidden();super.onWindowHidden();}
    @Override public void onFinishInput(){
        forgetTranscript();
        boolean skipFlush=terminalConnection();
        hidden();
        if(!skipFlush)super.onFinishInput();
    }
    @Override public void onUnbindInput(){forgetTranscript();hidden();super.onUnbindInput();}
    @Override public void onConfigurationChanged(Configuration config){hidden();super.onConfigurationChanged(config);}
    @Override public void onLowMemory(){if(writing!=null)dismissWriting();releaseLanguage();dropTypingData();abort();clearCaches();super.onLowMemory();}
    @Override public void onTrimMemory(int level){
        if(writing!=null)dismissWriting();
        releaseLanguage();
        if(level>=TRIM_MEMORY_RUNNING_LOW){dropTypingData();abort();clearCaches();}
        super.onTrimMemory(level);
    }
    @Override public void onDestroy(){
        forgetTranscript();hidden();clearHistory();
        unregisterReceiver(screenOff);
        if(store!=null)store.prefs.unregisterOnSharedPreferenceChangeListener(changed);
        dropTypingData();
        main.removeCallbacksAndMessages(null);
        lexiconWorker.shutdownNow();
        // The decoder queue is shared across the two services. hidden() enqueued release.
        super.onDestroy();
    }
    @Override public void onUpdateSelection(int os,int oe,int ns,int ne,int start,int end){
        if(os!=ns||oe!=ne||start>=0||end>=0)forgetTranscript();
        if(os!=ns||oe!=ne)dismissAlternates();
        if(suggestionSpace!=null&&(suggestionSpace.start!=ns||suggestionSpace.end!=ne))suggestionSpace=null;
        CorrectionReview reviewTask=correctionReview;
        if(reviewTask!=null&&(reviewTask.after.start!=ns||reviewTask.after.end!=ne||start>=0||end>=0))
            cancelCorrectionReview(true);
        KeyUndo pendingUndo=undoKey;
        if(pendingUndo!=null){
            int expected=pendingUndo.editor.start-pendingUndo.removed.length()+pendingUndo.added.length();
            if(ns!=expected||ne!=expected||start>=0||end>=0){
                LanguageEditor current=typingEditor();
                if(current==null||!current.followsEdit(pendingUndo.editor,pendingUndo.removed,pendingUndo.added))
                    undoKey=null;
            }
        }
        if((!wordTouches.isEmpty()||correctionInputStart!=null)&&(os!=ns||oe!=ne||start>=0||end>=0)){
            LanguageEditor current=typingEditor();
            if(current==null){wordTouches.clear();clearCorrectionInput();}
            else if(current.start==ns&&current.end==ne){
                if(!wordTouches.isEmpty()){
                    WordTouch last=wordTouches.get(wordTouches.size()-1);
                    if(start>=0||end>=0||!current.followsEdit(last.anchor,"",last.entered))wordTouches.clear();
                }
                if(start>=0||end>=0||!isCorrectionInput(current,correctionInputText))clearCorrectionInput();
            }
        }
        super.onUpdateSelection(os,oe,ns,ne,start,end);
        if (manualCorrection.active()) {
            if (start >= 0 || end >= 0) manualCorrection.reset();
            else {
                LanguageEditor now = correctionSnapshot();
                if (now == null) manualCorrection.reset();
                else if (now.start == ns && now.end == ne) manualCorrection.selection(now, typing, personal);
            }
        }
        if(live==null){
            if(writing!=null&&!writing.applying&&(start>=0||end>=0||!writing.valid()))dismissWriting();
            if(start>=0||end>=0)clearWords();
            else if(os!=ns||oe!=ne||wordRequest==null){
                // A delayed selection notification must not discard candidates for the current cursor.
                WordRequest request=wordRequest;
                if(request!=null&&(request.editor.start!=ns||request.editor.end!=ne)&&!matches(request.editor))
                    clearWords();
                queueWords();
            }
        }
        if(commandTarget!=null&&(ns!=os||ne!=oe)&&!matches(commandTarget)){abort();return;}
        if(terminal!=null&&(ns!=os||ne!=oe||start>=0||end>=0))abort();
        else if(draft!=null&&!draft.selection(ns,ne,start,end)){
            abort();
            message("Dictation stopped because the editor or cursor changed.");
        }
    }
    private boolean keyboardTestEditor(){
        EditorInfo info=getCurrentInputEditorInfo();
        return info!=null&&getPackageName().equals(info.packageName)
                &&SettingsActivity.KEYBOARD_TEST_EDITOR.equals(info.privateImeOptions);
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
            if(!owns(generation)){
                boolean sameEditor=visible()&&owner==getCurrentInputConnection()
                        &&editorAtStart==getCurrentInputEditorInfo();
                boolean noMic=needsPermission();
                abort();
                if(sameEditor)message(noMic?"Dictation stopped because microphone permission was removed.":
                        "Dictation stopped because this editor changed.");
                return;
            }
            main.postDelayed(this,200);
        }
    };
    private void clearTake(){clearTake(false);}
    private void clearTake(boolean warm){
        afterSpeech.clear();
        queueFull=false;
        enterQueued=false;
        reliable=null;
        speechSegment=0;
        if(finishDeadline!=null){main.removeCallbacks(finishDeadline);finishDeadline=null;}
        EditorDraft previous=draft;
        draft=null;
        boolean same=owner!=null&&owner==getCurrentInputConnection()&&editorAtStart==getCurrentInputEditorInfo()
                &&!protectedField();
        generation++;
        main.removeCallbacks(guard);
        if(surface!=null)surface.setKeepScreenOn(false);
        if(live!=null){
            live.cancel();
            CaptureOwner.shared.release(live);
            // Never return a frozen editing key or private tile to an idle keyboard.
            rows.evictAll();
            grid.evictAll();
        }
        if(recording!=null)recording.preview("");
        if(review!=null)review.clear();
        review=null;
        terminal=null;commandTarget=null;
        live=null;recording=null;owner=null;editorAtStart=null;
        VoiceOrbService.refresh();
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
    private java.util.List<String> layouts(){return TypingLayouts.sanitize(store==null?"en":store.prefs.getString("typingLayouts","en"));}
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
        speech=store.speechMode();
        filesReady=store.ready(plan(speech.routes()));
    }
    private void cycleSpeech(){
        if(speech==null||speech.selected.size()==1){manageSpeech();return;}
        selectMode(speech.next());
        updateSpeechChip();
        microphone.setContentDescription(micLabel());
        surface.announceForAccessibility("Speech "+speechName(speech)
                +(filesReady?"":", download required"));
    }
    private String preferredTypingLayout(){
        List<String> choices=layouts();
        String saved=store==null?"en":store.prefs.getString("typingActive",store.prefs.getBoolean("persianText",false)?"fa":"en");
        return choices.contains(saved)?saved:choices.get(0);
    }

    private void syncLayout(){
        java.util.List<String> list=layouts();
        typing=store==null?"en":store.prefs.getString("typingActive",store.prefs.getBoolean("persianText",false)?"fa":"en");
        if(!list.contains(typing))setLayout(list.get(0));
        fa=TypingLayouts.by(typing).arabicScript();
    }
    private void setLayout(String id){
        resetLearning();
        wordTouches.clear();
        boolean changed=!typing.equals(id);
        typing=id;
        fa=TypingLayouts.by(id).arabicScript();
        if(store==null)return;
        store.prefs.edit().putString("typingActive",id).apply();
        requestLexicon(id);
        if(!changed||speech==null)return;
        SpeechMode match=speech.focus(id,codes->store.ready(plan(codes)));
        if(match!=speech){selectMode(match);return;}
        if(speech.routes().contains(speech.match(id))&&filesReady)return;
        String reason=speech.match(id)==null?" voice unavailable":" needs download";
        String layoutWarning=id.toUpperCase(Locale.ROOT)+reason;
        Toast.makeText(this,layoutWarning+" · Keeping "+speech.label(),Toast.LENGTH_SHORT).show();
    }
    private void useLayout(String id){
        mode=symbolPage();caps=shift=chooseLayout=tools=false;dismissAlternates();
        setLayout(id);
        render();
    }
    private void changeLayout(){java.util.List<String> l=layouts();if(l.size()==1){layoutPicker();return;}useLayout(l.get((l.indexOf(typing)+1)%l.size()));}
    private int layoutPage;
    private void layoutPicker(){layoutPage=0;chooseLayout=true;render();}
    private void cursor(int key){cursorSteps(key,1);}
    private void cursorSteps(int key,int count){
        if(!editingAllowed())return;
        InputConnection target=getCurrentInputConnection();
        if(target==null)return;
        cancelCorrectionReview(false);
        suggestionSpace=null;
        wordTouches.clear();
        resetLearning();
        undoKey=null;
        restoredWord=null;
        clearWords();
        for(int i=0;i<count&&target==getCurrentInputConnection();i++)sendDownUpKeyEvents(key);
        // The editor reports its new selection asynchronously. Do not recapture its old cursor here.
    }
    private void text(String s){text(s,null);}
    private void text(String s, WordTouch edge){
        cancelCorrectionReview(true);
        if(!editingAllowed())return;
        InputConnection c=getCurrentInputConnection();
        undoKey=null;
        if(c!=null){
            LanguageEditor autoSpace=suggestionSpace;
            suggestionSpace=null;
            if(autoSpace!=null&&s.length()==1&&".,،!?؟;؛:。…".indexOf(s.charAt(0))>=0
                    &&typingField()&&visible()&&matches(autoSpace)&&autoSpace.before.endsWith(" ")){
                boolean applied=autoSpace.replace(autoSpace.start-1,autoSpace.end,s,
                        ()->typingField()&&visible()&&autoSpace.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()));
                if(applied||!matches(autoSpace)){
                    wordTouches.clear();resetLearning();edited();return;
                }
            }
            LanguageEditor before = correctionSnapshot();
            boolean hadRevision = manualCorrection.active();
            boolean revising = manualCorrection.editing(before, typing);
            boolean boundary = isWordBoundary(s);
            boolean keepLiteral = boundary && keepRestoredWord();
            LanguageEditor inputBefore=correctionInputBefore(s);
            if (boundary && !hadRevision && !keepLiteral && correctWordAtBoundary(s)) {
                resetLearning();
            } else if (c.commitText(s,1)) {
                trackCorrectionInput(inputBefore,s);
                boolean deferPeriod = ".".equals(s) && correctionEnabled() && !revising;
                if (revising && boundary) {
                    manualCorrection.boundary(before, correctionSnapshot(), typing, s, personal);
                    personal.reset();
                    wordTouches.clear();
                } else if (!keepLiteral && before != null && (revising || before.start != before.end
                        || before.endsInsideWord())
                        && manualCorrection.edited(before, correctionSnapshot(), typing, 0, s)) {
                    personal.reset();
                    wordTouches.clear();
                } else {
                    if (revising) wordTouches.clear();
                    else trackWordTouch(s, edge);
                    if (!hadRevision && correctionOffer==null && canLearn() &&
                            getCurrentInputConnection() == c && !deferPeriod && !keepLiteral
                            && (before == null || before.start == before.end && !before.endsInsideWord()))
                        personal.key(typing, s);
                    else resetLearning();
                }
            } else {
                clearCorrectionInput();
                wordTouches.clear();
                resetLearning();
            }
            edited();
            if(" ".equals(s)) startCorrectionReview();
            if(boundary)clearCorrectionInput();
        }
        if((mode==1||mode==2)&&!pref("keepSymbols",true)&&" ".equals(s)){typingKeyboard();return;}
        if(page==Page.TYPING&&shift&&!caps){shift=false;lastShift=-1000;refreshCase();}
    }
    private void erase(){
        clearCorrectionInput();
        cancelCorrectionReview(true);
        suggestionSpace = null;
        wordTouches.clear();
        if (personal != null) personal.reset();
        clearWords();
        if (!editingAllowed()) return;
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        if (undoLastCorrection()) {
            manualCorrection.reset();
            edited();
            return;
        }
        if (protectedField()) {
            manualCorrection.reset();
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            return;
        }
        LanguageEditor snapshot = correctionSnapshot();
        CharSequence selected = c.getSelectedText(0);
        boolean accepted;
        int deleted = 0;
        if (selected != null && selected.length() > 0) accepted = c.commitText("", 1);
        else {
            CharSequence before = c.getTextBeforeCursor(192, 0);
            if (before != null && before.length() != 0) {
                android.icu.text.BreakIterator clusters = android.icu.text.BreakIterator.getCharacterInstance();
                clusters.setText(before.toString());
                int end = clusters.last(), start = clusters.previous();
                if (start != android.icu.text.BreakIterator.DONE) deleted = end - start;
            }
            accepted = deleted == 0 ? c.deleteSurroundingTextInCodePoints(1, 0) : c.deleteSurroundingText(deleted, 0);
        }
        if (accepted && (deleted > 0 || selected != null && selected.length() > 0))
            manualCorrection.edited(snapshot, correctionSnapshot(), typing, deleted, "");
        else manualCorrection.reset();
        if(accepted)edited();
    }
    private void enter(){
        if(live!=null){afterDictation(this::enter,true);return;}
        LanguageEditor before = manualCorrection.active() ? correctionSnapshot() : null;
        boolean revising = manualCorrection.editing(before, typing);
        if (revising) manualCorrection.boundary(before, before, typing, "", personal);
        resetLearning();
        InputConnection target = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        if (target==null || info==null) return;
        undoKey=null;
        boolean keepLiteral=keepRestoredWord() || revising;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0
                && (info.imeOptions & EditorInfo.IME_MASK_ACTION)!=EditorInfo.IME_ACTION_NONE) {
            if (!keepLiteral) correctWordAtBoundary("");
            if (target==getCurrentInputConnection() && info==getCurrentInputEditorInfo())
                dispatchEnter(target);
        } else if ((keepLiteral || !correctWordAtBoundary("\n")) && target==getCurrentInputConnection()) {
            target.commitText("\n",1);
        }
        wordTouches.clear();
        edited();
    }
    private void dispatchEnter(InputConnection target){
        if(target==null||target!=getCurrentInputConnection()||getCurrentInputEditorInfo()==null)return;
        if(!sendDefaultEditorAction(true)&&target==getCurrentInputConnection())target.commitText("\n",1);
    }
    private LanguageEditor commandTarget;
    private void compose(){
        if(!languageAllowed(LanguageSettings.ENABLE)){
            message("Enable Writing tools in On-device AI.");
            return;
        }
        if(!runner.available()){
            message("Choose a ready model in On-device AI.");
            return;
        }
        LanguageEditor snapshot=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
        if(snapshot==null||snapshot.start!=snapshot.end){
            message("Place the cursor where you want to insert the draft.");return;
        }
        startMic(snapshot);
    }
    private void mic(){startMic(null);}
    private void startMic(LanguageEditor command){
        if(live!=null||!visible()||voiceBlocked())return;
        if(writing!=null)dismissWriting();
        releaseLanguage();
        if(store==null){message("Model catalog unavailable");return;}
        if(needsPermission()){message("Allow microphone access in TinyASR Keyboard");openSettings("voice");return;}
        SpeechMode active=store.speechMode();
        boolean parallel=command==null && !protectedField() && !terminalConnection() && proseField()
                && active.automatic() && ParallelPolicy.enabled(store);
        if(parallel && active.routes().size()!=active.selected.size()){
            if(store.ready(plan(active.selected)))
                active=new SpeechMode(active.selected,SpeechMode.AUTO);
            else parallel=ParallelSpeech.supported(active.routes());
        }
        speech=active;
        ModelStore.Plan plan=plan(active.routes());
        if(!store.ready(plan)){message("Download the selected speech files first");openSettings("languages");return;}
        InputConnection c=getCurrentInputConnection();
        if(c==null)return;
        final int id=++generation;
        EditorInfo target=getCurrentInputEditorInfo();
        TermuxInput raw=TermuxInput.eligible(target)&&termuxEnabled()?new TermuxInput(target):null;
        EditorDraft initial=null;
        if(raw==null&&command==null){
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
        commandTarget=command;
        inline=command==null&&raw==null&&store.prefs.getBoolean("liveTyping",true);
        draft=initial;
        main.removeCallbacks(expire);
        live=createTake(plan,id,inline||raw!=null,parallel&&raw==null?new ParallelPolicy(this,language,active.routes().size()):null);
        VoiceOrbService.refresh();
        if(!CaptureOwner.shared.claim(live)){
            clearTake(false);watchClips();
            message("Finish the other recording first.");
            return;
        }
        try{live.start(CaptureOwner.shared.hardware);}
        catch(RuntimeException failed){
            clearTake(false);watchClips();message("Could not start the microphone.");return;
        }
        displayTake(id,active);
        decode(live);
    }
    private void decode(LiveDictation take){worker.execute(()->take.run(weights));}
    private LiveDictation createTake(ModelStore.Plan plan,int id,boolean rolling,ParallelSpeech.Policy policy){
        return new LiveDictation(store,plan,rolling,policy,new LiveDictation.Listener(){
            private java.util.concurrent.atomic.AtomicReference<SpeechPreview> latest=
                    new java.util.concurrent.atomic.AtomicReference<>();
            private final java.util.concurrent.atomic.AtomicInteger awaiting=
                    new java.util.concurrent.atomic.AtomicInteger();

            public void level(int ticket,double db){
                main.post(()->{
                    if(currentBar(id)&&live.state.recording(ticket)){
                        if(owns(id))recording.sample(db);else abort();
                    }
                });
            }
            public void partial(int index,String route,String words){
                java.util.concurrent.atomic.AtomicReference<SpeechPreview> slot=latest;
                if(slot.getAndSet(new SpeechPreview(index,route,words))!=null)return;
                main.post(()->showPreview(id,slot.getAndSet(null)));
            }
            public void segment(int index,String route,String words,long through)throws java.io.IOException{
                if(awaiting.incrementAndGet()>4){
                    awaiting.decrementAndGet();
                    throw new java.io.IOException("Editor is too busy to keep up with dictation.");
                }
                // The next segment gets a new preview slot, ordered after this commit.
                latest=new java.util.concurrent.atomic.AtomicReference<>();
                // Post immutable segment commits in decode order. Do not coalesce them with previews.
                main.post(()->{
                    awaiting.decrementAndGet();
                    if(!currentBar(id))return;
                    if(!owns(id)){abort();return;}
                    if(index!=speechSegment || (terminal==null&&!draft.commitChunk(words,route))){
                        abort();
                        message("Dictation stopped. This editor changed or did not accept all the text.");
                        return;
                    }
                    if(terminal!=null&&!terminal.stage(words))finishTake(id);
                    live.acceptAudioThrough(through);
                    speechSegment++;
                    reliable=null;
                });
            }
            public void stopped(){
                main.post(()->{
                    if(currentBar(id)&&owns(id)){showPhase(false);armFinishDeadline(id);}
                });
            }
            public void limit(){
                main.post(()->{
                    if(currentBar(id)&&owns(id)){
                        showPhase(false);
                        armFinishDeadline(id);
                        message(commandTarget!=null?"Voice Compose command reached its recording limit.":
                                "Review recording reached its limit. Enable Live typing for continuous dictation.");
                    }
                });
            }
            public void done(String s,String error,String diagnostics){
                main.post(()->result(id,s,error,diagnostics));
            }
        });
    }
    private void showPreview(int id,SpeechPreview preview){
        if(preview==null||!currentBar(id)||preview.segment!=speechSegment||live.state.idle())return;
        if(!owns(id)){abort();return;}
        if(!preview.text.isEmpty())reliable=preview;
        if(live.state.finishing())return;
        if(!inline)recording.preview(terminal==null?preview.text:TermuxInput.oneLine(preview.text));
        else if(!draft.preview(preview.text,preview.language)){
            abort();
            message("Dictation stopped. This editor changed or cannot update composing text.");
        }
    }
    private boolean currentBar(int id){return live!=null&&review==null&&id==generation;}
    private void displayTake(int id,SpeechMode active){
        recording=new RecordingBar(this,fg(),primary(),blue(),commandTarget==null?speechName(active):"Compose",
            ()->finishTake(id),inline?null:()->{if(currentBar(id))abort();});
        if(terminal==null)recording.addShortcuts(
                ()->afterDictation(this::openToolsAfterSpeech),
                ()->afterDictation(this::cycleSpeech),blue()?BlueKeyboardTheme.compactCodes(active):null);
        if(panelOpen()){
            closePanels();
            render();
        }else{
            surface.removeViewAt(0);
            surface.addView(recording,0,new LinearLayout.LayoutParams(-1,recordingHeight()));
        }
        showPhase(true);
        main.removeCallbacks(guard);
        main.post(guard);
    }
    private void openToolsAfterSpeech(){
        int previous=symbolPage();
        closePanels();
        tools=true;toolPage=0;returnSymbols=previous;
        render();
    }
    private void afterDictation(Runnable key){afterDictation(key,false);}
    private void afterDictation(Runnable key,boolean editorAction){
        if(live==null){key.run();return;}
        int id=generation;
        if(!owns(id)){abort();return;}
        if(commandTarget!=null){
            clearTake();
            render();
            message("Voice Compose cancelled.");
            key.run();
            return;
        }
        if(terminal!=null){
            finishTake(id);
            message("Review the dictation before editing in Termux.");
            return;
        }
        if(editorAction&&enterQueued)return; // Coalesce repeated Enter while one editor action is pending.
        if(afterSpeech.size()<MAX_QUEUED_KEYS){
            afterSpeech.addLast(key);
            if(editorAction)enterQueued=true;
        }
        else if(!queueFull){
            queueFull=true;
            message("Finishing dictation. Wait before typing more keys.");
        }
        finishTake(id);
    }
    private void finishTake(int id){
        if(!currentBar(id)||!owns(id))return;
        if(live.state.accept()){
            showPhase(false);
            armFinishDeadline(id);
        }
    }
    private void armFinishDeadline(int id){
        if(finishDeadline!=null)return;
        finishDeadline=()->{
            if(currentBar(id)&&live.state.finishing())
                result(id,"","Recognition took too long. Kept the available draft.","Finalization timed out");
        };
        main.postDelayed(finishDeadline,FINISH_TIMEOUT_MS);
    }
    private void showPhase(boolean opening){
        DictationState state=live.state;
        surface.setKeepScreenOn(state.keepAwake(visible()));
        recording.show(state.phase(),opening);
    }
    private void result(int id,String words,String error,String diagnostics){
        if(generation!=id||live==null||review!=null)return;
        if(!owns(id)){abort();return;}
        if(store.prefs.getBoolean("developerMode",false))
            store.prefs.edit().putString("lastCaptureSummary",diagnostics).apply();
        if(commandTarget!=null){
            LanguageEditor snapshot=commandTarget;
            boolean finished=live.state.finishing();
            clearTake(false);
            if(error==null&&finished&&!words.isEmpty()&&words.length()<=192&&matches(snapshot)&&
                    languageAllowed(LanguageSettings.ENABLE)&&runner.available()){
                closePanels();
                writing=new WritingPanel(snapshot);
                writing.command(words);
            }else{
                render();watchClips();
                message(error!=null?error:"No draft. Keep the command short and the cursor in place.");
            }
            return;
        }
        if(terminal!=null && live.state.finishing()){
            String candidate=words.isEmpty()&&error!=null&&reliable!=null?reliable.text:words;
            terminal.stage(candidate);
            String line=terminal.line();
            if(!line.isEmpty() && live.state.review()){
                if(finishDeadline!=null){main.removeCallbacks(finishDeadline);finishDeadline=null;}
                releaseWeights();
                recording.preview("");
                review=new TermuxReview(this,line,fg(),normal(),mod(),primary(),
                        ()->{if(id==generation)abort();},()->insertTermux(id));
                render();
                if(terminal.reviewFull())message("Termux review is full. The last chunk was omitted. Review before inserting.");
                else if(error!=null)message("Dictation ended early. Review the available text before inserting.");
                return;
            }
            if(error==null)error="No printable text to insert";
        }
        boolean accepted=false;
        if(terminal==null && draft!=null && live.state.complete()){
            // A failed/slow native finalizer may still have given us a recent usable suffix.
            SpeechPreview fallback=error!=null?reliable:null;
            if(!words.isEmpty())accepted=draft.update(words,true);
            else if(fallback!=null)accepted=draft.commitChunk(fallback.text,fallback.language);
            else accepted=draft.current();
            if(!accepted)error="Dictation stopped. The editor changed or did not accept all the text.";
        }
        if(id!=generation)return;

        InputConnection target=owner;
        EditorInfo editor=editorAtStart;
        int queuedType=originalType, queuedOptions=originalAction, queuedField=originalField;
        ArrayDeque<Runnable> keys=accepted?new ArrayDeque<>(afterSpeech):new ArrayDeque<>();
        clearTake(error==null);
        render();
        int stopped=generation;
        while(!keys.isEmpty()&&generation==stopped&&live==null&&visible()&&!protectedField()
                &&target==getCurrentInputConnection()&&editor==getCurrentInputEditorInfo()
                &&editor.inputType==queuedType&&editor.imeOptions==queuedOptions&&editor.fieldId==queuedField){
            try{keys.removeFirst().run();}
            catch(RuntimeException disconnected){
                message("The editor stopped accepting input. Check the text before trying the key again.");
                break;
            }
        }
        if(live==null)watchClips();
        if(error!=null)message(error);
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
        for(String code:mode.routes())label.append(", ").append(ModelStore.display(code));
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
            case AUDIO:return FileTranscript.ready()?fileLabel("Review transcript","مرور متن"):AudioFileActivity.title(this);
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
        return writing!=null||tools||chooseLayout||editing||resizing||theming||clipboard;
    }
    private void closePanels(){
        clearCorrectionInput();
        hideTranscript();
        cancelCorrectionReview(false);
        wordTouches.clear();
        resetLearning();
        stopWriting();clearWords();
        tools=chooseLayout=editing=resizing=theming=clipboard=false;
        dismissAlternates();
        mode=0;returnSymbols=0;
    }
    private int toolPage,returnSymbols;
    private void runTool(Shortcut s){
        if(store==null||live!=null)return;
        int previous=symbolPage();
        closePanels();
        returnSymbols=previous;
        switch(s){
            case AUDIO:audioFile();break;
            case EMOJI:mode=3;break;
            case SETTINGS:settings();break;
            case SYSTEM:picker();break;
            case SPEECH:manageSpeech();break;
            case PASTE:
                clipboard=!clipboardBlocked();
                if(clipboard&&watching&&canSuggest()){
                    try{inspectClip(false,true);}catch(RuntimeException|LinkageError unavailable){stopClips();}
                }
                break;
            case EDIT:editing=true;break;
            case LAYOUTS:layoutPage=0;chooseLayout=true;break;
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
        KeyboardDesign.Style style=keyStyle();
        int fill=outline&&color==board()?normal():color;
        GradientDrawable face=shape(fill,style.radius(outline?9:radius));
        if(outline||style.forceBorder())face.setStroke(dp(1),style.ink(dark(),
                blue()?(color==primary()?primary():BlueKeyboardTheme.LINE):dark()?(color==primary()?0xff61748a:0xffa0b4cb):0xff586e84));
        face.setColor(pressColors(fill));
        v.setBackground(new InsetDrawable(face,dp(x),dp(y),dp(x),dp(y)));
    }
    // Solid state colors give feedback on the first pressed draw, even without animators.
    static ColorStateList pressColors(int rest){
        int pressed=Color.luminance(rest)>.4?0xff83b5df:0xff537397;
        return new ColorStateList(new int[][]{{android.R.attr.state_pressed},{}},new int[]{pressed,rest});
    }
    private View icon(LinearLayout bar,String glyph,String label,int color,Runnable fn){
        Glyph v=new Glyph(this,glyph,color==primary()&&!blue()?onPrimary():fg(),21);
        if(glyph.equals("return")&&getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)
            v.setScaleX(-1);
        action(v,label,fn);
        plate(v,blue()&&color==primary()?normal():color,blue()?BlueKeyboardTheme.RADIUS:18,blue()?3:7,blue()?5:7);
        bar.addView(v,new LinearLayout.LayoutParams(dp(48),dp(48)));
        return v;
    }
    private void toolbar(int width){
        clearWords();wordStrip=null;candidateRail=null;topClipItems=null;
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
        // A mode change keeps every touch target in the same place, including the pins.
        boolean topCompose=blue()&&!back&&page==Page.VOICE;
        int chipWidth=speech==null?0:blue()?BlueKeyboardTheme.SPEECH_WIDTH:
                speech.selected.size()>1||speech.label().length()>4?66:48;
        pinCount=Math.max(0,Math.min(4,(width-96-chipWidth-(topCompose?48:0))/48));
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
            else plate(pin,blue()?normal():board(),blue()?BlueKeyboardTheme.RADIUS:16,3,6);
            if(s==Shortcut.PASTE&&clipboardBlocked()||s==Shortcut.AUDIO&&!fileField())disable(pin);
            bar.addView(pin,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        if(!back){
            candidateRail=candidateScroll();
            candidateRail.setVisibility(View.GONE);
            LinearLayout items=new LinearLayout(this);
            candidateRail.addView(items,new android.widget.FrameLayout.LayoutParams(-2,dp(48)));
            topClipItems=new LinearLayout(this);
            items.addView(topClipItems,new LinearLayout.LayoutParams(-2,dp(48)));
            if(typingField()&&candidatesEnabled()){
                wordStrip=new LinearLayout(this);
                int cell=Math.max(64,(width-96-chipWidth)/3);
                for(int i=0;i<MAX_WORD_CHIPS;i++){
                    LinearLayout slot=new LinearLayout(this);
                    if(i>=3)slot.setVisibility(View.GONE);
                    wordStrip.addView(slot,new LinearLayout.LayoutParams(dp(cell),dp(48)));
                }
                items.addView(wordStrip,new LinearLayout.LayoutParams(-2,dp(48)));
            }
            bar.addView(candidateRail,new LinearLayout.LayoutParams(0,dp(48),1));
            refreshTopClips();
        }
        if(topCompose){
            View compose=icon(bar,"compose","Voice Compose",normal(),this::compose);
            compose.setTag(COMPOSE_KEY);
            if(voiceBlocked()||terminalConnection()||(inputType()&15)!=1)disable(compose);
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
            if(blue()){
                LinearLayout compact=new LinearLayout(this);
                compact.setGravity(Gravity.CENTER);
                compact.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                compact.addView(new Glyph(this,"globe",fg(),17),dp(18),dp(32));
                compact.addView(chip,new LinearLayout.LayoutParams(0,dp(40),1));
                chip.setMaxLines(2);
                chip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                speechControl=compact;
                plate(compact,normal(),BlueKeyboardTheme.RADIUS,3,5);
            }else speechControl=chip;
            action(speechControl,"Speech",this::cycleSpeech);
            speechControl.setOnLongClickListener(v->{afterDictation(this::manageSpeech);return true;});
            bar.addView(speechControl,new LinearLayout.LayoutParams(dp(chipWidth),dp(48)));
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
        speechControl.setContentDescription("Speech, "+speechName(speech)+(filesReady?"":", download required")+
                (multiple?", tap for "+speechName(speech.next())+", hold to manage languages":", manage speech languages"));
        if(blue()){
            speechChip.setText(BlueKeyboardTheme.compactCodes(speech)+(speech.automatic()?"\nAuto":""));
            speechChip.setTextSize(10);
            return;
        }
        speechChip.setText(speech.label());
        fit(speechChip,8,wide?10:12);
        plate(speechChip,mod(),12,inset,12);
        speechChip.setPadding(dp(inset+3),0,dp(inset+3),0);
    }
    private void disable(View v){v.setEnabled(false);v.setAlpha(.38f);}
    private LanguageEditor importOrigin;
    private String importPackage;
    private FileTranscript autoResult,preview;
    private TextView transcriptLabel;
    private long autoDeadline;
    private final Runnable offerImport=this::offerTranscript;
    private final Runnable forgetOrigin=this::forgetTranscript;
    private String fileLabel(String en,String fa){return AudioFileActivity.tr(this,en,fa);}
    private boolean fileField(){
        return store!=null&&live==null&&!protectedField()&&!terminalConnection()&&proseField()
                && getCurrentInputConnection()!=null;
    }
    private boolean fileVisible(){
        return foreground==this&&visible()&&fileField()&&VoiceNoteActivity.unlocked(this);
    }
    private LanguageEditor insertionPoint(){
        if(!fileVisible())return null;
        LanguageEditor now=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
        return now!=null&&now.start==now.end?now:null;
    }
    void forgetTranscript(){
        main.removeCallbacks(forgetOrigin);
        importOrigin=null;importPackage=null;autoResult=null;
        main.removeCallbacks(offerImport);
    }
    private void hideTranscript(){
        if(transcriptLabel!=null)transcriptLabel.setText("");
        transcriptLabel=null;preview=null;
    }
    static void expireTranscriptPreview(){
        KeyboardService ime=foreground;
        if(ime!=null){
            boolean open=ime.preview!=null;
            ime.hideTranscript();
            if(open)ime.main.post(()->{if(ime.visible()&&ime.live==null)ime.render();});
        }
    }
    private void audioFile(){
        if(!fileVisible())return;
        FileTranscript job=FileTranscript.get();
        forgetTranscript();
        if(job!=null){
            if(job.text()!=null){preview=job;tools=true;}
            else message(fileLabel("File picker already open","انتخاب فایل باز است"));
            return;
        }
        SpeechMode choice=store.speechMode();
        if(!store.ready(store.plan(choice.routes()))){
            message(fileLabel("Download the selected speech model in Languages.","مدل گفتار انتخابی را در زبان‌ها دریافت کنید."));
            openSettings("languages");return;
        }
        LanguageEditor point=insertionPoint();
        if(!fileVisible())return;
        job=FileTranscript.start(this);
        if(job==null)return;
        // Retain the bounded editor guard briefly. Long imports require explicit review.
        importOrigin=point;
        main.postDelayed(forgetOrigin,120000);
        importPackage=getCurrentInputEditorInfo().packageName;
        releaseLanguage();releaseWeights();
        try{
            startActivity(new Intent(this,AudioFileActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("request",job.id));
        }catch(RuntimeException unavailable){
            job.clear();
            message(fileLabel("Unable to open the file picker.","انتخاب فایل باز نشد."));
        }
    }
    void transcriptReturned(FileTranscript job){
        if(job!=FileTranscript.get()||job.text()==null)return;
        autoResult=job;autoDeadline=SystemClock.elapsedRealtime()+8000;
        main.post(offerImport);
    }
    private void offerTranscript(){
        FileTranscript job=autoResult;
        if(job==null||job!=FileTranscript.get()||job.text()==null)return;
        if(!visible()&&SystemClock.elapsedRealtime()<autoDeadline){
            main.removeCallbacks(offerImport);
            main.postDelayed(offerImport,200);return;
        }
        LanguageEditor origin=importOrigin;
        boolean same=fileVisible()&&SystemClock.elapsedRealtime()<autoDeadline&&origin!=null
                &&Objects.equals(importPackage,getCurrentInputEditorInfo().packageName);
        forgetTranscript(); // Consume before any editor IPC, even if the editor rejects it.
        if(same&&insertTranscript(job,origin))return;
        if(fileVisible())message(fileLabel("Open Tools → Review transcript to insert.","برای درج، ابزارها ← مرور متن را باز کنید."));
    }
    private boolean insertTranscript(FileTranscript job,LanguageEditor point){
        if(point==null||point.start!=point.end||!fileVisible()||job!=FileTranscript.get())return false;
        InputConnection target=getCurrentInputConnection();
        if(!point.matches(getCurrentInputEditorInfo(),target)||!fileVisible()
                ||!point.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()))return false;
        String value=job.text();if(value==null)return false;
        clipboardEdit();wordTouches.clear();clearWords();
        try{
            if(!target.commitText(value,1))return false;
        }catch(RuntimeException unavailable){return false;}
        if(preview==job)tools=false;
        job.clear();return true;
    }
    private void transcriptPanel(int height){
        FileTranscript job=preview;
        String value=job.text();
        if(!fileVisible()||value==null){hideTranscript();return;}
        if(transcriptLabel!=null)transcriptLabel.setText("");
        LanguageEditor point=insertionPoint();
        ScrollView box=new ScrollView(this);
        TextView content=new TextView(this);transcriptLabel=content;
        content.setSaveEnabled(false);content.setTextColor(fg());content.setTextSize(16);
        content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        content.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        content.setPadding(dp(12),dp(8),dp(12),dp(8));content.setText(value);
        box.addView(content,-1,-2);surface.addView(box,-1,dp(Math.max(60,height-48)));
        LinearLayout actions=row();
        String insert=fileLabel("Insert","درج"),copy=fileLabel("Copy","کپی"),clear=fileLabel("Clear","پاک کردن");
        tool(actions,insert,insert,48,primary(),point!=null,()->{
            if(preview!=job||!fileVisible())return;
            if(!insertTranscript(job,point))message(fileLabel("Place the cursor and reopen the transcript.","نشانگر را قرار دهید و متن را دوباره باز کنید."));
        });
        tool(actions,copy,copy,48,mod(),clipboardEnabled(),()->{
            if(preview!=job||!fileVisible()||!clipboardEnabled()||job.text()==null)return;
            try{job.copyFromReview(clipboardManager);}
            catch(RuntimeException denied){message(fileLabel("Copy unavailable","کپی ممکن نیست"));}
        });
        tool(actions,clear,clear,48,mod(),true,()->{if(preview==job)job.clear();});
    }
    private void indicator(LinearLayout dots,int page){
        for(int i=0;i<dots.getChildCount();i++){
            FrameLayout hit=(FrameLayout)dots.getChildAt(i);
            boolean active=page==i;
            hit.setSelected(active);
            View dot=hit.getChildAt(0);
            dot.setBackground(shape(active?(dark()?primary():0xff225e90):(dark()?0xff77879b:0xff9aaec3),4));
            dot.setLayoutParams(new FrameLayout.LayoutParams(dp(active?20:7),dp(7),Gravity.CENTER));
        }
    }
    private void expandedTools(int height,int columns,boolean writingEnabled){
        // Keep persisted pin order independent of the tile arrangement.
        ArrayList<Shortcut> items=new ArrayList<>(Arrays.asList(Shortcut.EMOJI,Shortcut.PASTE,
                Shortcut.EDIT,Shortcut.SETTINGS,Shortcut.VOICE,Shortcut.LAYOUTS,Shortcut.THEME,
                Shortcut.RESIZE,Shortcut.HAND,Shortcut.LANGUAGE,Shortcut.SPEECH,Shortcut.AUDIO,Shortcut.SYSTEM));
        if(writingEnabled)items.add(3,null);
        int size=columns*2,count=(items.size()+size-1)/size;
        toolPage=Math.min(toolPage,count-1);
        int direction=getResources().getConfiguration().getLayoutDirection();
        int tileHeight=Math.max(60,(height-48)/2);
        LinearLayout dots=new LinearLayout(this);
        ToolPager pager=new ToolPager(this,toolPage,dp(tileHeight)*2,direction,target->{
            if(!tools||live!=null||!dots.isAttachedToWindow())return;
            toolPage=target;
            grid.evictAll();
            indicator(dots,target);
            surface.announceForAccessibility("Tools page "+(target+1)+" of "+count);
        });
        surface.addView(pager,new LinearLayout.LayoutParams(-1,-2));
        for(int screen=0;screen<count;screen++){
            LinearLayout panel=new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setLayoutDirection(direction);
            pager.addPage(panel);
            for(int line=0;line<2;line++){
                LinearLayout strip=new LinearLayout(this);
                strip.setBaselineAligned(false);
                strip.setLayoutDirection(direction);
                panel.addView(strip,-1,dp(tileHeight));
                for(int col=0;col<columns;col++){
                    int index=screen*size+line*columns+col;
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
                        if(s==Shortcut.AUDIO)title=name(s);
                        action(tile,name(s),()->runTool(s));
                        dragSource(tile,s);
                        if(s==Shortcut.PASTE&&clipboardBlocked()||s==Shortcut.AUDIO&&!fileField())disable(tile);
                    }
                    tile.addView(new Glyph(this,s==null?"writing":shortcutIcon(s),fg(),25),dp(32),dp(29));
                    TextView label=new TextView(this);
                    label.setText(title);
                    label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    label.setTextColor(fg());
                    label.setMaxLines(s==Shortcut.AUDIO?2:1);
                    label.setGravity(Gravity.CENTER);
                    label.setIncludeFontPadding(false);
                    label.setPadding(dp(5),0,dp(5),0);
                    fit(label,10,13);
                    tile.addView(label,new LinearLayout.LayoutParams(-1,dp(s==Shortcut.AUDIO?30:21)));
                    add(strip,tile,1,tileHeight,0);
                }
            }
        }
        dots.setGravity(Gravity.CENTER);
        dots.setLayoutDirection(direction);
        pager.addView(dots,-1,dp(48));
        for(int i=0;i<count;i++){
            int target=i;
            FrameLayout hit=new FrameLayout(this);
            hit.addView(new View(this));
            action(hit,"Tools page "+(target+1)+" of "+count,()->pager.go(target));
            dots.addView(hit,dp(48),dp(48));
        }
        indicator(dots,toolPage);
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
            cancelCorrectionReview(true);
            if(store==null||store.prefs.getBoolean("haptic",true))
                try{x.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}catch(RuntimeException unavailable){/* Optional system feedback. */}
            if(live!=null&&commandTarget!=null&&x.getTag()==COMPOSE_KEY)finishTake(generation);
            else afterDictation(fn,x.getTag()==ENTER_KEY);
        });
    }
    private boolean manualKeys(){
        return mode==3||(page==Page.TYPING&&!panelOpen());
    }
    private void keyPlate(View v,int color,KeyFace face){
        if(manualKeys())face.apply(v,dark(),borders(),blue(),typingGeometry(),keyStyle(),0,0);
        else plate(v,color,keyStyle().radius(blue()?BlueKeyboardTheme.RADIUS:10),2,3,borders());
    }
    private View glyph(LinearLayout r,String icon,String desc,float weight,int h,int color,int ink,int size,Runnable fn){
        Glyph v=new Glyph(this,icon,ink,size);
        if(icon.equals("enter"))v.setTag(ENTER_KEY);
        action(v,desc,fn);
        keyPlate(v,color,icon.equals("enter")?KeyFace.ENTER:KeyFace.MODIFIER);
        add(r,v,weight,h,0);
        return v;
    }
    private TextView character(TextView key) {
        key.setTag(KeyPreview.CHARACTER);
        return key;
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
        cell.setTextColor(color==primary()?onPrimary():fg());
        cell.setIncludeFontPadding(false);
        int size=name.length()==1?22:14;
        fit(cell,10,size);
        action(cell,description,fn);plate(cell,color,blue()?BlueKeyboardTheme.RADIUS:13,1,3);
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
        if(showing&&live==null)watchClips();
        if(showing&&surface!=null&&live==null)render();
    }
    private void openWriting(){
        if(!languageAllowed(LanguageSettings.ENABLE))return;
        if(!runner.available()){openSettings("ai");return;}
        LanguageEditor target=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
        if(target==null||target.passage().trim().isEmpty()){
            message("Select up to 192 characters or place the cursor after a short line");
            return;
        }
        writing=new WritingPanel(target);
    }
    private final class WritingPanel {
        private LanguageEditor target;
        private final LanguageModel panelModel=language.selected();
        private String proposal,undo,notice;
        private boolean working,insert,composing,applying;
        void command(String instruction){
            composing=working=insert=true;
            render();
            runner.submit(Writing.command(language.selected(),instruction),NativeLanguage.Mode.WRITING,result->{
                if(!valid()){stale();return;}
                String text=Writing.composed(instruction,result);
                if(text.isEmpty()){
                    dismissWriting();message("No usable draft. Try a shorter command.");return;
                }
                proposal=KeyboardLogic.prefix(target.before,text);
                working=false;render();
            },error->{if(writing==this){dismissWriting();message(error);}});
        }
        WritingPanel(LanguageEditor source){target=source;}
        boolean owns(){
            return writing==this&&languageAllowed(LanguageSettings.ENABLE)&&panelModel==language.selected()&&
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
            if(!language.ready(panelModel)){
                dismissWriting();
                message("The selected model changed. Open Writing again.");
                return;
            }
            String original=insert?"":target.passage();
            int from=target.end-original.length();
            String result=proposal;
            proposal=null;
            applying=true;
            try{if(!target.replace(from,target.end,result,this::owns)){stale();return;}}
            finally{applying=false;}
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
        private void compactDraft(){
            TextView text=new TextView(KeyboardService.this);
            text.setPadding(dp(12),dp(9),dp(12),dp(9));
            text.setTextColor(fg());text.setTextSize(15);text.setText(proposal);
            text.setMinHeight(dp(44));text.setSaveEnabled(false);
            text.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            ScrollView scroll=new ScrollView(KeyboardService.this){
                @Override protected void onMeasure(int width,int height){
                    super.onMeasure(width,MeasureSpec.makeMeasureSpec(dp(112),MeasureSpec.AT_MOST));
                }
            };
            scroll.addView(text,-1,-2);
            plate(scroll,normal(),blue()?BlueKeyboardTheme.RADIUS:12,3,2);
            surface.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        }
        private void compactAction(LinearLayout row,String title,String label,int color,Runnable action){
            tool(row,title,label,48,color,true,action);
            View button=row.getChildAt(row.getChildCount()-1);
            LinearLayout.LayoutParams layout=(LinearLayout.LayoutParams)button.getLayoutParams();
            layout.width=dp(86);layout.weight=0;button.setLayoutParams(layout);
        }
        private void drawCompose(){
            if(proposal!=null)compactDraft();
            LinearLayout actions=row();
            if(working){
                TextView status=new TextView(KeyboardService.this);
                status.setText("Working locally…");status.setTextColor(fg());
                status.setGravity(Gravity.CENTER_VERTICAL);
                status.setPaddingRelative(dp(10),0,0,0);
                actions.addView(status,new LinearLayout.LayoutParams(0,dp(48),1));
                compactAction(actions,"Cancel","Cancel writing",normal(),KeyboardService.this::dismissWriting);
            }else{
                pad(actions,1);
                if(undo!=null){
                    compactAction(actions,"Undo","Undo writing",normal(),this::undo);
                    compactAction(actions,"Done","Done writing",primary(),KeyboardService.this::dismissWriting);
                }else{
                    compactAction(actions,"Cancel","Cancel proposal",normal(),KeyboardService.this::dismissWriting);
                    compactAction(actions,"Insert","Insert composed draft",primary(),this::apply);
                }
            }
        }
        void draw(int h){
            if(composing){drawCompose();return;}
            if(working){
                ProgressBar progress=new ProgressBar(KeyboardService.this);
                surface.addView(progress,new LinearLayout.LayoutParams(-1,dp(h)));
                preview("Working locally…","You can cancel at any time.",h);
                tool(row(),"Cancel","Cancel writing",h,mod(),true,KeyboardService.this::dismissWriting);
            }else if(proposal!=null){
                preview(undo!=null?"Applied":composing?"Review composed draft":insert?"Review continuation":"Review replacement",proposal,2*h);
                LinearLayout buttons=row();
                if(undo!=null){
                    tool(buttons,"Undo","Undo writing",h,mod(),true,this::undo);
                    tool(buttons,"Done","Done writing",h,primary(),true,KeyboardService.this::dismissWriting);
                }else{
                    tool(buttons,"Cancel","Cancel proposal",h,mod(),true,KeyboardService.this::dismissWriting);
                    tool(buttons,insert?"Insert":"Replace",composing?"Insert composed draft":insert?"Insert continuation":"Replace text",h,primary(),true,this::apply);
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
    private static final int MAX_WORD_CHIPS=10;
    private static final long EARLY_CANDIDATE_WAIT_MS=900;
    private LinearLayout wordStrip,topClipItems;
    private CandidateScroll candidateRail;
    // Once a suggestion appears, reserve its slots until the editor session ends.
    private boolean wordSlotsActive;
    private final ExecutorService lexiconWorker=Executors.newSingleThreadExecutor();
    private String loadingLayout,loadedLayout;
    private TypingLexicon lexicon;
    private PersianPairs pairs;
    private boolean pairLoadStarted;
    private final Runnable captureWords=()->suggestSafely(this::requestWords);
    private void suggestSafely(Runnable task){
        // Never retry the key or issue an editor write from an optional candidate callback.
        try{task.run();}
        catch(RuntimeException|LinkageError unavailable){
            clearWords();
            LanguageRunner.localFailure();
        }
    }
    private final Runnable predictAfterPause=()->suggestSafely(this::predict);
    private Pinyin pinyin;
    private boolean candidatesEnabled(){
        return Pinyin.ID.equals(typing)||language.enabled(LanguageSettings.PREDICT);
    }
    private WordRequest wordRequest;
    private boolean predicting;
    private KeyUndo undoKey;
    private LanguageEditor suggestionSpace;

    private static final class WordRequest {
        final LanguageEditor editor;
        final String layout, prefix, prompt;
        final Set<String> shown=new HashSet<>();
        boolean waitingForModel,reserveEarly;
        RankedWord earlyLocal;
        Map<String,Integer> learning=Collections.emptyMap();

        WordRequest(LanguageEditor editor,String layout){
            this.editor=editor;
            this.layout=layout;
            if(Pinyin.ID.equals(layout)){
                prefix=prompt=Pinyin.syllable(editor);
                return;
            }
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
        return mode==0 && correctionField();
    }

    private boolean correctionField(){
        if(language==null||page!=Page.TYPING||mode==3||panelOpen()||live!=null||
                protectedField()||terminalConnection())return false;
        return proseField();
    }
    private boolean proseField(){
        int type=inputType(), variation=type&InputType.TYPE_MASK_VARIATION;
        return (type&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT&&
            (type&InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0&&
            variation!=InputType.TYPE_TEXT_VARIATION_PERSON_NAME&&
            variation!=InputType.TYPE_TEXT_VARIATION_URI&&variation!=InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS&&
            variation!=InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS&&variation!=InputType.TYPE_TEXT_VARIATION_FILTER;
    }

    private void clearWords(){
        main.removeCallbacks(captureWords);
        main.removeCallbacks(predictAfterPause);
        main.removeCallbacks(releaseEarlyWordSlot);
        wordRequest=null;
        if(predicting){runner.cancel(false);predicting=false;}
        if(wordStrip!=null){
            for(int i=0;i<wordStrip.getChildCount();i++){
                LinearLayout slot=(LinearLayout)wordStrip.getChildAt(i);
                if(slot.getChildCount()!=0)slot.removeAllViews();
                if(i>=3)slot.setVisibility(View.GONE);
            }
        }
    }
    private void showWordSlots(boolean show){
        wordSlotsActive=show;
        updateCandidateRail();
    }
    private void updateCandidateRail(){
        if(candidateRail==null||!(candidateRail.getParent() instanceof LinearLayout))return;
        if(wordStrip!=null)wordStrip.setVisibility(wordSlotsActive?View.VISIBLE:View.GONE);
        boolean show=wordStrip!=null&&wordSlotsActive||topClipItems.getChildCount()>0;
        int visibility=show?View.VISIBLE:View.GONE;
        if(candidateRail.getVisibility()==visibility)return;
        LinearLayout bar=(LinearLayout)candidateRail.getParent();
        int end=bar.indexOfChild(candidateRail);
        for(int i=1;i<end;i++)bar.getChildAt(i).setVisibility(show?View.GONE:View.VISIBLE);
        candidateRail.setVisibility(visibility);
    }
    private CandidateScroll candidateScroll(){
        CandidateScroll strip=new CandidateScroll(this);
        boolean rtl=android.text.TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(typing))
                ==View.LAYOUT_DIRECTION_RTL;
        strip.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        return strip;
    }
    private void refreshTopClips(){
        if(topClipItems==null)return;
        if(topClipItems.getChildCount()>0)clearClipParts();
        topClipItems.removeAllViews();
        if(suggestion!=null&&canSuggest())clipboardChips(topClipItems);
        updateCandidateRail();
    }
    private void releaseLanguage(){
        clearCorrectionInput();
        dismissAlternates();
        cancelCorrectionReview(false);
        suggestionSpace=null;
        wordTouches.clear();
        restoredWord=null;
        resetLearning();
        undoKey=null;
        stopWriting();clearWords();
        if(runner!=null)runner.cancel(true);
    }
    private boolean canPredict(){
        return typingField()&&candidatesEnabled()&&visible()&&
            wordStrip!=null&&candidateRail!=null&&candidateRail.getParent() instanceof View
            &&((View)candidateRail.getParent()).getParent()==surface&&getCurrentInputConnection()!=null;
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
        pinyin=null;lexicon=null;pairs=null;pairLoadStarted=false;
        typingDataEpoch++;
    }
    private int typingDataEpoch;
    private void requestLexicon(String layout){
        TypingDictionaries.Pack pack=TypingDictionaries.forLayout(layout);
        if(pack==null||language==null||lexiconWorker.isShutdown()||
                (pack.format!=TypingDictionaries.Format.PINYIN&&!language.enabled(LanguageSettings.PREDICT)&&!correctionEnabled()))return;
        if(layout.equals(loadedLayout)){
            if(!layout.equals(loadingLayout))loadingLayout=null;
            return;
        }
        if(layout.equals(loadingLayout))return;
        int epoch=typingDataEpoch;
        loadingLayout=layout;
        lexiconWorker.execute(()->{
            TypingLexicon table=null;
            Pinyin index=null;
            try{
                TypingDictionaries dictionaries=new TypingDictionaries(this,store.prefs);
                if(pack.format==TypingDictionaries.Format.PINYIN)index=dictionaries.openPinyin(pack);
                else table=dictionaries.open(pack,layout);
            }catch(Exception|OutOfMemoryError ignored){}
            TypingLexicon loaded=table;
            Pinyin characters=index;
            main.post(()->{
                if(epoch!=typingDataEpoch||!layout.equals(loadingLayout))return;
                loadingLayout=null;loadedLayout=layout;lexicon=loaded;pinyin=characters;
                if(wordRequest!=null&&layout.equals(typing))suggestSafely(()->showLocal(wordRequest));
            });
        });
    }

    private void loadTypingData(){
        if(!typingField()||lexiconWorker.isShutdown())return;
        String layout=typing;
        requestLexicon(layout);
        int epoch=typingDataEpoch;
        if(layout.equals("fa")&&language.enabled(LanguageSettings.PREDICT)&&!pairLoadStarted){
            pairLoadStarted=true;
            lexiconWorker.execute(()->{
                try(java.io.InputStream in=getAssets().open(PersianPairs.ASSET)){
                    PersianPairs table=new PersianPairs(in);
                    main.post(()->{if(epoch!=typingDataEpoch)return;pairs=table;if(wordRequest!=null)suggestSafely(()->showLocal(wordRequest));});
                }catch(java.io.IOException|RuntimeException|OutOfMemoryError ignored){}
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
        if(Pinyin.ID.equals(typing)){
            requestLexicon(typing);
            showLocal(request);
            return;
        }
        if(canLearn()&&pastedFields.get(editorKey())==null)request.learning=personal.rankingCounts();
        request.reserveEarly=request.waitingForModel=runner.predictionsAvailable();
        if(request.waitingForModel){
            main.postDelayed(predictAfterPause,150);
            main.postDelayed(releaseEarlyWordSlot,EARLY_CANDIDATE_WAIT_MS);
        }
        showLocal(request);
    }
    private void hanzi(WordRequest request,String choices,int offset){
        if(!current(request)||choices.isEmpty())return;
        for(int i=0;i<3;i++)((LinearLayout)wordStrip.getChildAt(i)).removeAllViews();
        request.shown.clear();
        int end=Math.min(offset+(choices.length()>3?2:3),choices.length());
        List<String> options=new ArrayList<>();
        for(int i=offset;i<end;i++)options.add(choices.substring(i,i+1));
        appendWords(request,options,Candidate.PINYIN,3);
        if(choices.length()>3){
            LinearLayout last=(LinearLayout)wordStrip.getChildAt(2);
            tool(last,"›","More characters",48,mod(),true,()->hanzi(request,choices,end%choices.length()));
        }
    }
    private void showLocal(WordRequest request){
        if(!current(request))return;
        if(Pinyin.ID.equals(request.layout)){
            if(pinyin!=null&&loadedLayout.equals(request.layout))hanzi(request,pinyin.chars(request.prefix),0);
            return;
        }
        boolean next=request.prefix.isEmpty();
        String context=predictionContext(request);
        List<RankedWord> candidates=new ArrayList<>(MAX_WORD_CHIPS+6);
        if(!request.learning.isEmpty()){
            rank(candidates,request,context,forPrefix(request,personal.next(request.layout,context)),Candidate.MEMORY,94);
            if(!next)rank(candidates,request,context,personal.completions(request.layout,request.prefix),Candidate.MEMORY,82);
        }
        if(pairs!=null&&PersianPairs.applicable(request.layout,context))
            rank(candidates,request,context,forPrefix(request,pairs.lookup(context)),Candidate.PAIR,92);
        TypingLexicon table=activeLexicon();
        if(!next&&table!=null)
            rank(candidates,request,context,table.suggest(request.prefix,MAX_WORD_CHIPS),Candidate.LEXICON,88);
        if(request.reserveEarly&&request.earlyLocal!=null) candidates.add(request.earlyLocal);
        candidates.sort((a,b)->Integer.compare(b.score,a.score));
        request.earlyLocal=null;
        Set<String> ranked=new HashSet<>();
        for(RankedWord item:candidates){
            String id=candidateId(request,item.word);
            if(!ranked.add(id)||request.shown.contains(id))continue;
            if(request.reserveEarly&&wordSlot(0).getChildCount()!=0&&wordSlot(1).getChildCount()!=0
                    &&request.earlyLocal==null){
                request.earlyLocal=item;
                continue;
            }
            appendWords(request,Collections.singletonList(item.word),item.source,MAX_WORD_CHIPS);
        }
    }

    private static String predictionContext(WordRequest request){
        if(request.prefix.isEmpty())return request.prompt;
        return request.prompt.endsWith(request.prefix)
                ?request.prompt.substring(0,request.prompt.length()-request.prefix.length()).trim():"";
    }

    private static final class RankedWord {
        final String word;
        final Candidate source;
        final int score;
        RankedWord(String word,Candidate source,int score){this.word=word;this.source=source;this.score=score;}
    }

    private static void rank(List<RankedWord> output,WordRequest request,String context,
                             List<String> words,Candidate source,int base){
        for(int i=0;i<words.size();i++){
            String word=words.get(i);
            int learned=PersonalWords.rankingBoost(request.learning,request.layout,context,word);
            output.add(new RankedWord(word,source,base-4*i+learned));
        }
    }

    private static String candidateId(WordRequest request,String word){
        return ("fa".equals(request.layout)?PersianPairs.normalize(word):word)
                .toLowerCase(Locale.forLanguageTag(request.layout));
    }

    private static List<String> forPrefix(WordRequest request,List<String> words){
        if(request.prefix.isEmpty())return words;
        boolean persian="fa".equals(request.layout);
        Locale locale=Locale.forLanguageTag(request.layout);
        String prefix=(persian?PersianPairs.normalize(request.prefix):request.prefix).toLowerCase(locale);
        List<String> found=new ArrayList<>();
        for(String word:words){
            String form=(persian?PersianPairs.normalize(word):word).toLowerCase(locale);
            if(form.startsWith(prefix)&&!form.equals(prefix)){
                // Prefer the user's exact prefix when normalization keeps the same character positions.
                if(word.length()>request.prefix.length()&&prefix.length()==request.prefix.length()
                        &&form.length()==word.length())found.add(request.prefix+word.substring(request.prefix.length()));
            }
        }
        return found;
    }
    private void predict(){
        if(correctionReview!=null)return;
        WordRequest request=wordRequest;
        if(request==null||!current(request))return;
        releaseWeights();
        predicting=true;
        String prompt=request.prompt;
        if("fa".equals(request.layout))prompt=PersianPairs.normalize(prompt);
        boolean prefix=!request.prefix.isEmpty();
        runner.submit(prompt,prefix?NativeLanguage.Mode.PREFIX:NativeLanguage.Mode.NEXT_WORD,output->{
            suggestSafely(()->finishPrediction(request,output));
        },reason->{
            suggestSafely(()->finishPrediction(request,""));
        });
    }
    private void finishPrediction(WordRequest request,String output){
        if(request!=wordRequest)return;
        predicting=false;
        if(!current(request))return;
        request.reserveEarly=request.waitingForModel=false;
        main.removeCallbacks(releaseEarlyWordSlot);
        TypingLexicon table=activeLexicon();
        List<String> words=request.prefix.isEmpty()?Writing.chips(output):
                table==null?Collections.emptyList():Writing.completions(request.prefix,output);
        String context=predictionContext(request);
        RankedWord local=request.earlyLocal;
        request.earlyLocal=null;
        RankedWord model=null;
        for(int i=0;i<words.size();i++){
            String word=words.get(i);
            String id=candidateId(request,word);
            if(request.shown.contains(id)||local!=null&&id.equals(candidateId(request,local.word)))continue;
            int frequency=table==null?0:table.frequency(word);
            if(table!=null&&frequency==0)continue;
            int lexical=Math.max(0,Math.min(12,(frequency-340)/15));
            int accepted=PersonalWords.rankingBoost(request.learning,request.layout,context,word);
            int score=75+lexical+accepted-4*i;
            if(model==null||score>model.score)model=new RankedWord(word,Candidate.MODEL,score);
        }
        int threshold=local==null?75:local.score;
        if(model!=null&&model.score>=threshold){
            appendWords(request,Collections.singletonList(model.word),Candidate.MODEL,MAX_WORD_CHIPS);
            if(local!=null)appendWords(request,Collections.singletonList(local.word),local.source,MAX_WORD_CHIPS);
        }else{
            if(local!=null)appendWords(request,Collections.singletonList(local.word),local.source,MAX_WORD_CHIPS);
            if(model!=null)appendWords(request,Collections.singletonList(model.word),Candidate.MODEL,MAX_WORD_CHIPS);
        }
    }

    private final Runnable releaseEarlyWordSlot=()->{
        WordRequest request=wordRequest;
        if(request==null||!current(request))return;
        request.reserveEarly=false;
        RankedWord local=request.earlyLocal;
        request.earlyLocal=null;
        if(local!=null)appendWords(request,Collections.singletonList(local.word),local.source,MAX_WORD_CHIPS);
    };

    private LinearLayout wordSlot(int index){
        return (LinearLayout)wordStrip.getChildAt(index);
    }

    private enum Candidate { LEXICON, PAIR, MEMORY, MODEL, PINYIN }
    private void appendWords(WordRequest request,List<String> words,Candidate source,int limit){
        for(String word:words){
            if(request.shown.size()>=limit)break;
            String id=candidateId(request,word);
            if(request.shown.contains(id))continue;
            int position=0;
            while(position<limit&&
                    (wordSlot(position).getChildCount()!=0||position==2&&request.reserveEarly
                            ||position==MAX_WORD_CHIPS-1&&request.waitingForModel))position++;
            if(position>=limit)break;
            LinearLayout slot=wordSlot(position);
            slot.setVisibility(View.VISIBLE);
            request.shown.add(id);
            String label=word;
            boolean insert=request.prefix.isEmpty();
            boolean pair=source==Candidate.PAIR&&insert;
            String action=source==Candidate.PINYIN?"Convert to ":pair?"Insert dictionary word ":insert?"Insert word ":"Complete word ";
            boolean debug=pref("developerMode",false);
            String origin=source==Candidate.MODEL?"model":source==Candidate.MEMORY?(insert?"learned pair":"learned correction"):
                    source==Candidate.PAIR?"dictionary":source==Candidate.PINYIN?"Pinyin":"word list";
            int tint=source==Candidate.MODEL?(dark()?0xff59437e:0xffe4d7ff):source==Candidate.MEMORY
                    ?(dark()?0xff1d4665:0xffcce6fa):(dark()?0xff215549:0xffc9f3e4);
            tool(slot,label,action+word+(debug?", "+origin:""),48,debug?tint:normal(),true,()->{
                if(!current(request))return;
                LanguageEditor target=request.editor;
                int from=insert?target.start:target.start-request.prefix.length();
                String value=insert?KeyboardLogic.prefix(target.before,word):word;
                boolean space=source!=Candidate.PINYIN&&target.after.isEmpty();
                if(space)value+=" ";
                if(target.replace(from,target.end,value,()->wordRequest==request&&canPredict()&&
                        target.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()))){
                    if(source!=Candidate.PINYIN&&canLearn()&&pastedFields.get(editorKey())==null)
                        personal.accept(request.layout,predictionContext(request),word);
                    wordTouches.clear();undoKey=null;resetLearning();
                    suggestionSpace=space?LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection()):null;
                    edited();
                }
            });
            View chip=slot.getChildAt(0);
            chip.setOnTouchListener(LetterRow::release);
            if(source==Candidate.MEMORY)chip.setOnLongClickListener(v->{
                v.setPressed(false);
                if(!current(request))return true;
                PopupMenu menu=new PopupMenu(this,v);
                menu.getMenu().add("Forget this word");
                menu.setOnMenuItemClickListener(item->{
                    if(current(request)&&personal.forget(request.layout,word)){
                        cancelCorrectionReview(false);
                        edited();
                    }
                    return true;
                });
                menu.show();
                return true;
            });
        }
        if(!request.shown.isEmpty())showWordSlots(true);
    }
    private static boolean isWordBoundary(String key) {
        // A period can still be part of a domain. Wait until Space or Enter confirms it.
        return key.length()==1 && " ,،!?؟;؛。".indexOf(key.charAt(0))>=0;
    }

    private boolean correctionEnabled() {
        return language!=null && (language.enabled(LanguageSettings.AUTOCORRECT)
                || language.enabled(LanguageSettings.TOUCH));
    }

    private static final class WordTouch {
        final LanguageEditor anchor;
        final int index;
        final List<String> neighbors, edgeKeys;
        String entered="";

        WordTouch(LanguageEditor editor,int index,List<String> neighbors,List<String> edgeKeys) {
            this.anchor=editor;
            this.index=index;
            this.neighbors=neighbors;
            this.edgeKeys=edgeKeys;
        }
    }
    private final List<WordTouch> wordTouches=new ArrayList<>(24);
    private LanguageEditor restoredWord;

    private boolean keepRestoredWord() {
        LanguageEditor restored=restoredWord;
        restoredWord=null;
        return restored!=null && correctionField() && visible() && matches(restored);
    }

    private void trackWordTouch(String value, WordTouch touch) {
        if(!correctionField()||(!".".equals(value)&&!value.codePoints().allMatch(Character::isLetter))){
            wordTouches.clear();
            return;
        }
        if(touch!=null&&wordTouches.size()<24)wordTouches.add(touch);
        wordTouches.removeIf(item->item.entered.endsWith(".")||item.entered.length()+value.length()>25);
        for(WordTouch item:wordTouches)item.entered+=value;
    }

    private boolean correctWordAtBoundary(String delimiter) {
        List<WordTouch> touches=new ArrayList<>(wordTouches);
        wordTouches.clear();
        TypingLexicon table=activeLexicon();
        if(table==null||!correctionField()||!correctionEnabled()||!visible())return false;
        LanguageEditor editor=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
        if(editor==null)return false;
        boolean afterPeriod=editor.before.endsWith(".");
        String word=editor.correctionWord(afterPeriod);
        if(word.isEmpty()||canLearn()&&personal.protectedSpelling(typing,word))return false;
        String original=word+(afterPeriod?".":"");
        TouchStrictness strictness=language.strictness();
        Map<Integer,List<String>> neighbors=new HashMap<>();
        if(language.enabled(LanguageSettings.TOUCH)&&table.normalize(word).length()==word.length()){
            for(WordTouch touch:touches)
                if(!touch.entered.isEmpty()&&original.endsWith(touch.entered)
                        &&editor.followsEdit(touch.anchor,"",touch.entered))
                    neighbors.put(touch.index,strictness==TouchStrictness.HIGH?touch.edgeKeys:
                            strictness==TouchStrictness.LOW||touch.edgeKeys.isEmpty()?touch.neighbors:touch.edgeKeys);
        }
        TypingLayouts keys=TypingLayouts.by(typing);
        String corrected=table.autocorrect(word,keys,false,neighbors,strictness);
        boolean fromAdjacent=corrected!=null;
        if(!fromAdjacent&&language.enabled(LanguageSettings.AUTOCORRECT))
            corrected=table.autocorrect(word,keys,true,Collections.emptyMap(),strictness);
        reviewAdjacent=fromAdjacent;
        reviewAuthored=isCorrectionInput(editor,original);
        if(corrected==null){
            if(reviewAuthored&&" ".equals(delimiter)&&correctionAiAllowed()&&runner.reviewAvailable()){
                boolean adjacent=assistEnabled(true);
                List<String> options=adjacent?table.correctionChoices(word,keys,false,neighbors,strictness):Collections.emptyList();
                if(options.isEmpty()&&assistEnabled(false)){
                    adjacent=false;
                    options=table.correctionChoices(word,keys,true,Collections.emptyMap(),strictness);
                }
                if(!options.isEmpty())
                    correctionOffer=new CorrectionOffer(editor,original,correctionContext(editor,original),options,adjacent);
            }
            return false;
        }
        if(applyKeyCorrection(editor,original,corrected+(afterPeriod?".":"")+delimiter,original)){
            if(reviewAuthored&&" ".equals(delimiter)&&correctionAiAllowed()&&assistEnabled(fromAdjacent))
                reviewContext=correctionContext(editor,original);
            return true;
        }
        // A failing editor may still have selected the old word. A blind Space
        // would replace it. Permit the literal delimiter only after verification.
        return !editor.restoreBoundary(original,()->correctionField()&&visible()&&
                editor.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()));
    }

    private boolean applyKeyCorrection(LanguageEditor editor,String removed,String added,String literal){
        if(!editor.replace(editor.start-removed.length(),editor.end,added,()->correctionField()&&visible()&&
                editor.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection())))return false;
        undoKey=new KeyUndo(editor,removed,added,literal);
        return true;
    }
    private boolean undoLastCorrection(){
        KeyUndo undo=undoKey;
        undoKey=null;
        if(undo==null)return false;
        LanguageEditor now=correctionField()&&visible()
                ? LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection()) : null;
        if(now==null||!now.followsEdit(undo.editor,undo.removed,undo.added))return false;
        boolean restored=now.replace(now.start-undo.added.length(),now.end,undo.literal,
                ()->correctionField()&&visible()&&
                now.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()));
        if (restored) {
            LanguageEditor after=LanguageEditor.read(getCurrentInputEditorInfo(),getCurrentInputConnection());
            if(after!=null&&after.followsEdit(now,undo.added,undo.literal)){
                restoredWord=after;
                if(canLearn()&&pastedFields.get(editorKey())==null)
                    personal.rememberRejected(typing,after.correctionWord(after.before.endsWith(".")));
            }
        }
        return restored||!matches(now);
    }

    private static final long CORRECTION_REVIEW_MS=600;
    private CorrectionReview correctionReview;
    private CorrectionOffer correctionOffer;
    private boolean reviewAdjacent,reviewAuthored;
    private LanguageEditor correctionInputStart;
    private String correctionInputText="";
    private String reviewContext="";
    private static final class CorrectionOffer {
        final LanguageEditor before;
        final String original,context;
        final List<String> options;
        final boolean adjacent;
        CorrectionOffer(LanguageEditor before,String original,String context,List<String> options,boolean adjacent){
            this.before=before;this.original=original;this.context=context;this.options=options;this.adjacent=adjacent;
        }
    }
    private static final class CorrectionReview {
        final KeyUndo undo;
        final LanguageEditor after;
        final long deadline;
        final CorrectionOffer offer;
        Runnable expires;
        CorrectionReview(KeyUndo undo,LanguageEditor after,long deadline,CorrectionOffer offer){
            this.undo=undo;
            this.after=after;
            this.deadline=deadline;
            this.offer=offer;
        }
    }

    private boolean assistEnabled(boolean adjacent){
        return adjacent?language.enabled(LanguageSettings.TOUCH)&&language.enabled(LanguageSettings.TOUCH_ASSIST):
                language.enabled(LanguageSettings.AUTOCORRECT)&&language.enabled(LanguageSettings.SPELL_ASSIST);
    }

    private boolean correctionAiAllowed(){
        EditorInfo editor=getCurrentInputEditorInfo();
        return runner!=null&&editor!=null&&!getPackageName().equals(editor.packageName)
                &&typingField()&&visible()&&pastedFields.get(editorKey())==null;
    }

    private LanguageEditor correctionInputBefore(String key){
        if(key.isEmpty()||!key.codePoints().allMatch(Character::isLetter)||!correctionAiAllowed()
                ||(!assistEnabled(true)&&!assistEnabled(false)))return null;
        return typingEditor();
    }

    private boolean isCorrectionInput(LanguageEditor editor,String word){
        return correctionInputStart!=null&&!word.isEmpty()&&word.equals(correctionInputText)
                &&editor.followsEdit(correctionInputStart,"",word);
    }

    private void trackCorrectionInput(LanguageEditor before,String key){
        if(before==null||before.start!=before.end||before.endsInsideWord()){
            clearCorrectionInput();
            return;
        }
        if(isCorrectionInput(before,correctionInputText)&&correctionInputText.length()+key.length()<=24)
            correctionInputText+=key;
        else if(before.currentWord().isEmpty()){
            correctionInputStart=before;
            correctionInputText=key;
        }else clearCorrectionInput();
    }

    private void clearCorrectionInput(){
        correctionInputStart=null;
        correctionInputText="";
    }

    private CorrectionReview captureCorrectionReview(){
        KeyUndo undo=undoKey;
        if(undo==null||undo.removed.length()==0||!undo.added.endsWith(" ")
                ||keyboardTestEditor()||pastedFields.get(editorKey())!=null)return null;
        LanguageEditor after=typingEditor();
        if(after==null||!after.followsEdit(undo.editor,undo.removed,undo.added))return null;
        return new CorrectionReview(undo,after,SystemClock.uptimeMillis()+CORRECTION_REVIEW_MS,null);
    }

    private CorrectionReview captureCorrectionOffer(CorrectionOffer offer){
        if(offer==null||!correctionAiAllowed()||!assistEnabled(offer.adjacent))return null;
        LanguageEditor after=typingEditor();
        if(after==null||!after.followsEdit(offer.before,""," "))return null;
        return new CorrectionReview(null,after,SystemClock.uptimeMillis()+CORRECTION_REVIEW_MS,offer);
    }

    private void startCorrectionReview(){
        CorrectionOffer offer=correctionOffer;
        correctionOffer=null;
        String context=reviewContext;
        boolean authored=reviewAuthored;
        reviewContext="";
        reviewAuthored=false;
        if(!authored||!correctionAiAllowed()||!runner.reviewAvailable())return;
        CorrectionReview review=offer!=null?captureCorrectionOffer(offer):
                assistEnabled(reviewAdjacent)?captureCorrectionReview():null;
        if(review==null)return;
        correctionReview=review;
        review.expires=()->{if(correctionReview==review)cancelCorrectionReview(true);};
        main.postAtTime(review.expires,review.deadline);
        String prompt;
        if(offer!=null){
            prompt=Writing.spellingChoice(offer.context,offer.original,offer.options);
        }else{
            KeyUndo undo=review.undo;
            prompt=Writing.correctionChoice(context,undo.literal,
                    undo.added.substring(0,undo.added.length()-1));
        }
        releaseWeights();
        runner.review(prompt,answer->finishCorrectionReview(review,answer),
                reason->finishCorrectionReview(review,""));
    }

    private String correctionContext(LanguageEditor editor,String word){
        int end=editor.before.length()-word.length();
        if(end<=0||personal==null)return "";
        return personal.authoredContext(typing,editor.before.substring(0,end));
    }

    private void cancelCorrectionReview(boolean resumePrediction){
        correctionOffer=null;
        reviewContext="";
        reviewAuthored=false;
        CorrectionReview old=correctionReview;
        if(old==null)return;
        correctionReview=null;
        if(old.expires!=null)main.removeCallbacks(old.expires);
        if(runner!=null)runner.cancel(false);
        if(resumePrediction)resumeWordPrediction();
    }

    private void resumeWordPrediction(){
        if(wordRequest!=null&&wordRequest.waitingForModel){
            main.removeCallbacks(predictAfterPause);
            main.post(predictAfterPause);
        }
    }

    private void finishCorrectionReview(CorrectionReview review,String answer){
        if(correctionReview!=review)return;
        correctionReview=null;
        if(review.expires!=null)main.removeCallbacks(review.expires);
        if(review.offer!=null){
            CorrectionOffer offer=review.offer;
            int choice=Writing.selectedSpelling(answer,offer.options.size());
            if(choice>=0&&SystemClock.uptimeMillis()<review.deadline&&correctionAiAllowed()
                    &&assistEnabled(offer.adjacent)&&matches(review.after)){
                String ending=offer.original.endsWith(".")?". ":" ";
                String replacement=offer.options.get(choice)+ending;
                LanguageEditor after=review.after;
                if(after.replace(after.start-offer.original.length()-1,after.end,replacement,
                        ()->correctionAiAllowed()&&offer.before.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()))){
                    undoKey=new KeyUndo(offer.before,offer.original,replacement,offer.original);
                    resetLearning();
                    edited();
                    return;
                }
            }
            resumeWordPrediction();
            return;
        }
        if(Writing.vetoCorrection(answer)&&SystemClock.uptimeMillis()<review.deadline
                &&undoKey==review.undo&&typingField()&&visible()&&matches(review.after)){
            LanguageEditor after=review.after;
            String original=review.undo.literal+" ";
            if(after.replace(after.start-review.undo.added.length(),after.end,original,
                    ()->undoKey==review.undo&&typingField()&&visible()
                            &&after.sameField(getCurrentInputEditorInfo(),getCurrentInputConnection()))){
                undoKey=null;
                edited();
                return;
            }
        }
        resumeWordPrediction();
    }

    private boolean canSuggest(){
        if(clipboardManager==null||live!=null||!visible()||!clipboardEnabled()||getCurrentInputConnection()==null)
            return false;
        EditorInfo editor=getCurrentInputEditorInfo();
        if(terminalConnection())return TermuxInput.eligible(editor);
        return !protectedField()||RecentClip.maskedField(editor);
    }
    private void watchClips(){
        if(!canSuggest())return;
        try{
            if(!watching){
                clipboardManager.addPrimaryClipChangedListener(onClip);
                watching=true;
            }
            refreshClip();
        }catch(RuntimeException unavailable){stopClips();}
    }
    private void stopClips(){
        clipRefreshDeferred=false;
        clearHistoryLabels();
        if(watching){
            watching=false;
            try{clipboardManager.removePrimaryClipChangedListener(onClip);}catch(RuntimeException ignored){}
        }
        main.removeCallbacks(expireClip);
        main.removeCallbacks(pendingClipRefresh);
        suggestion=null;
        clearClipParts();
        if(clipLabel!=null){clipLabel.setText("");clipLabel=null;}
    }
    private void refreshClip(){
        if(!watching)return;
        try{inspectClip(true,false);}catch(RuntimeException|LinkageError unavailable){stopClips();}
    }
    private void inspectClip(boolean redraw,boolean collectCurrent){
        if(!canSuggest()){stopClips();return;}
        // Defer clipboard-driven re-layout until UP/CANCEL, including candidate and history taps.
        main.removeCallbacks(pendingClipRefresh);
        if(alternateKeys!=null){
            clipRefreshDeferred=true;
            return;
        }
        if(redraw&&pressed(surface)){
            main.postDelayed(pendingClipRefresh,60);
            return;
        }
        RecentClip next=null;
        EditorInfo editor=getCurrentInputEditorInfo();
        boolean collect=collectCurrent&&historyEnabled();
        try{
            next=terminalConnection()?RecentClip.inspectTerminal(clipboardManager,editor,dismissed):
                    RecentClip.inspect(clipboardManager,editor,dismissed,collect?history:null);
            if(collect)scheduleHistoryExpiry();
            if(next==null&&historyEnabled()&&NumberPad.requested(inputType())&&dismissed==0){
                ArrayList<ClipHistory.Item> matches=history.matching(inputType(),0);
                if(!matches.isEmpty())next=new RecentClip(matches.get(0));
            }
        }catch(RuntimeException ignored){/* unavailable or restricted by Android */}
        if(next==null&&suggestion==null&&!clipboard)return;
        if(clipLabel!=null)clipLabel.setText("");
        clearClipParts();
        suggestion=next;
        main.removeCallbacks(expireClip);
        if(next!=null&&next.saved==null)main.postDelayed(expireClip,next.time+RecentClip.TTL-System.currentTimeMillis());
        if(redraw){
            if(clipboard||page==Page.NUMBERS&&NumberPad.requested(inputType()))render();
            else refreshTopClips();
        }
    }
    private boolean pressed(View v){
        if(v==null)return false;
        if(v.isPressed()||v instanceof CandidateScroll&&((CandidateScroll)v).trackingTouch())return true;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(pressed(group.getChildAt(i)))return true;
        }
        return false;
    }
    private boolean historyEnabled(){
        return !keyboardTestEditor()&&!clipboardBlocked()&&!terminalConnection()&&pref(ClipHistory.KEY,false);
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
        clearClipParts();
        main.removeCallbacks(expireClip);
        if(clipLabel!=null){clipLabel.setText("");clipLabel=null;}
        if(showing&&live==null){
            if(clipboard||page==Page.NUMBERS&&NumberPad.requested(inputType()))render();
            else refreshTopClips();
        }
    }
    private void clearClipParts(){
        if(clipThumbnail!=null){clipThumbnail.cancel();clipThumbnail=null;}
        for(TextView label:clipPartLabels){
            label.setText("");
            label.setCompoundDrawablesRelative(null,null,null,null);
        }
        clipPartLabels.clear();
    }
    private void clipboardChips(LinearLayout bar){
        EditorInfo editor=getCurrentInputEditorInfo();
        InputConnection target=getCurrentInputConnection();
        RecentClip item=suggestion;
        long revision=clipRevision;
        int field=editor.fieldId,type=editor.inputType;
        if(item.whole){
            String description=item.isImage()&&!item.masked?"Paste image":item.terminal?"Paste copied line into Termux":item.masked?"Insert masked clipboard item":
                    item.saved!=null?"Insert recent number":"Paste recent clipboard item";
            TextView label=clipboardPill(bar,item.label,description,
                    ()->pasteClipboard(item,editor,target,revision,field,type));
            if(item.isImage()&&!item.masked){
                label.setText("");
                label.setMinWidth(dp(46));
                label.setMaxWidth(dp(46));
                previewImage(label,item,editor,revision);
            }
            clipLabel=label;
        }
        for(ClipboardParts.Part part:item.parts){
            String insertion=RecentClip.partText(part,type);
            if(insertion==null)continue;
            TextView label=clipboardPill(bar,insertion,"Insert copied "+part.kind.label,()->{
                if(!canSuggest()||clipboardBlocked()||suggestion!=item||revision!=clipRevision||
                        editor!=getCurrentInputEditorInfo()||target!=getCurrentInputConnection()||
                        editor.fieldId!=field||editor.inputType!=type)return;
                try{
                    clipboardEdit();
                    if(!item.pastePart(clipboardManager,editor,target,part)){
                        message("Copied value is no longer available");
                        return;
                    }
                    personal.reset();wordTouches.clear();undoKey=null;restoredWord=null;suggestionSpace=null;
                    hideClip();edited();
                }catch(RuntimeException unavailable){message("Paste unavailable here");}
            });
            label.setTextDirection(View.TEXT_DIRECTION_LTR);
        }
        icon(bar,"close","Dismiss clipboard suggestion",mod(),this::hideClip);
    }

    private TextView clipboardPill(LinearLayout bar,String value,String description,Runnable insert){
        TextView label=new TextView(this);
        label.setText(value);
        label.setTextColor(fg());
        label.setGravity(Gravity.CENTER);
        label.setTextSize(14);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        label.setMinWidth(dp(56));
        label.setMaxWidth(dp(148));
        label.setSaveEnabled(false);
        GradientDrawable pill=shape(normal(),18);
        pill.setStroke(dp(1),keyStyle().ink(dark(),dark()?0xff72849a:0xff8098b4));
        label.setBackground(new RippleDrawable(
                android.content.res.ColorStateList.valueOf(dark()?0x30ffffff:0x30000000),pill,null));
        label.setPaddingRelative(dp(11),0,dp(11),0);
        label.setIncludeFontPadding(false);
        action(label,description,insert);
        label.setOnTouchListener(LetterRow::release);
        LinearLayout.LayoutParams chip=new LinearLayout.LayoutParams(-2,dp(34));
        chip.gravity=Gravity.CENTER_VERTICAL;
        chip.setMarginStart(dp(2));chip.setMarginEnd(dp(2));
        bar.addView(label,chip);
        clipPartLabels.add(label);
        return label;
    }

    private static final java.util.concurrent.ThreadPoolExecutor CLIP_IMAGES=
            new java.util.concurrent.ThreadPoolExecutor(1,1,10,java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.ArrayBlockingQueue<>(1),r->new Thread(r,"TinyASR-clipboard-image"),
                    new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    static { CLIP_IMAGES.allowCoreThreadTimeOut(true); }
    private android.os.CancellationSignal clipThumbnail;

    private void previewImage(TextView label,RecentClip item,EditorInfo editor,long revision){
        android.graphics.drawable.Drawable fallback=getDrawable(android.R.drawable.ic_menu_gallery).mutate();
        fallback.setTint(fg());
        fallback.setBounds(0,0,dp(22),dp(22));
        label.setCompoundDrawablesRelative(fallback,null,null,null);
        if(clipThumbnail!=null)clipThumbnail.cancel();
        android.net.Uri uri;
        try{uri=item.thumbnailUri(clipboardManager,editor);}
        catch(RuntimeException unavailable){return;}
        if(uri==null)return;
        android.os.CancellationSignal request=new android.os.CancellationSignal();
        clipThumbnail=request;
        int size=dp(22);
        CLIP_IMAGES.execute(()->{
            if(request.isCanceled())return;
            android.graphics.Bitmap bitmap;
            try{
                BitmapFactory.Options options=new BitmapFactory.Options();
                options.inJustDecodeBounds=true;
                try(java.io.InputStream stream=getContentResolver().openInputStream(uri)){
                    BitmapFactory.decodeStream(stream,null,options);
                }
                int width=options.outWidth,height=options.outHeight;
                if(width<1||height<1||(long)width*height>40000000||request.isCanceled())return;
                options.inJustDecodeBounds=false;
                options.inSampleSize=1;
                while(Math.max(width,height)/options.inSampleSize>=size*2)options.inSampleSize*=2;
                try(java.io.InputStream stream=getContentResolver().openInputStream(uri)){
                    bitmap=BitmapFactory.decodeStream(stream,null,options);
                }
            }catch(java.io.IOException|RuntimeException unavailable){return;}
            if(bitmap==null)return;
            main.post(()->{
                if(request.isCanceled()||!canSuggest()||suggestion!=item||editor!=getCurrentInputEditorInfo()
                        ||revision!=clipRevision||!label.isAttachedToWindow())return;
                float scale=(float)size/Math.max(bitmap.getWidth(),bitmap.getHeight());
                android.graphics.drawable.BitmapDrawable thumb=new android.graphics.drawable.BitmapDrawable(getResources(),bitmap);
                thumb.setBounds(0,0,Math.max(1,Math.round(bitmap.getWidth()*scale)),
                        Math.max(1,Math.round(bitmap.getHeight()*scale)));
                label.setCompoundDrawablesRelative(thumb,null,null,null);
            });
        });
    }

    private void clipboardOnlyRow(){
        CandidateScroll scroll=candidateScroll();
        LinearLayout items=new LinearLayout(this);
        scroll.addView(items,new android.widget.FrameLayout.LayoutParams(-2,dp(48)));
        row().addView(scroll,new LinearLayout.LayoutParams(-1,dp(48)));
        clipboardChips(items);
    }

    private void pasteClipboard(RecentClip item,EditorInfo editor,InputConnection target,long revision,int field,int type){
        if(!canSuggest()||editor!=getCurrentInputEditorInfo()||target!=getCurrentInputConnection()||
                suggestion!=item||revision!=clipRevision||editor.fieldId!=field||editor.inputType!=type)return;
        clipboardEdit();
        hideClip();
        try{
            if(canSuggest()&&editor==getCurrentInputEditorInfo()&&target==getCurrentInputConnection()&&
                    !(item.saved==null?item.paste(clipboardManager,editor,target):pasteSaved(target,item.saved)))
                message("Paste unavailable here");
        }catch(RuntimeException ignored){message("Paste unavailable here");}
    }
    private boolean clipboardEnabled(){
        return store!=null&&store.prefs.getBoolean("clipboardActions",true);
    }
    private boolean clipboardBlocked(){
        return protectedField()||terminalConnection()||!clipboardEnabled();
    }
    private boolean pasteSaved(InputConnection target,ClipHistory.Item item){
        clipboardEdit();
        return target==getCurrentInputConnection()&&canSuggest()&&historyEnabled()&&history.contains(item)&&
                RecentClip.compatible(item.value,inputType())&&target.commitText(item.value,1);
    }
    private boolean canPasteNote(){
        return !clipboardBlocked() && canSuggest() && proseField() && VoiceNoteActivity.unlocked(this)
                && store.prefs.getBoolean(VoiceNote.ENABLED,false);
    }
    // For clipboard cards and the scrollable chip strip. Never return note contents.
    // Bind on render, discard on refresh. An old action cannot paste into a different editor.
    final Runnable voiceNotePasteAction(){
        if(!canPasteNote())return null;
        final EditorInfo editor=getCurrentInputEditorInfo();
        final InputConnection target=getCurrentInputConnection();
        if(editor==null||target==null)return null;
        final int id=generation,field=editor.fieldId,type=editor.inputType,options=editor.imeOptions;
        final String app=editor.packageName;
        final boolean panel=clipboard;
        return new Runnable(){
            private boolean valid(){
                return panel==clipboard && canPasteNote() && id==generation && editor==getCurrentInputEditorInfo()
                        && target==getCurrentInputConnection() && field==editor.fieldId
                        && type==editor.inputType && options==editor.imeOptions
                        && java.util.Objects.equals(app,editor.packageName);
            }
            public void run(){
                if(!valid())return;
                try{
                    String value=new VoiceNote(getNoBackupFilesDir()).read();
                    if(!valid())return;
                    if(value.isEmpty()){message("No saved voice note.");return;}
                    clipboardEdit();
                    if(valid()&&!target.commitText(value,1))message("This editor did not accept the note.");
                }catch(java.io.IOException|RuntimeException failed){message("Voice note unavailable.");}
            }
        };
    }
    private void voiceNoteCard(LinearLayout actions){
        Runnable paste=voiceNotePasteAction();
        if(paste!=null)clipboardCard(actions,"mic","Voice note","Paste saved voice note",56,false,paste);
    }
    private void clipboardPanel(){
        boolean restricted=clipboardBlocked(),enabled=historyEnabled();
        int direction=getResources().getConfiguration().getLayoutDirection();
        if(restricted||!canSuggest())return;
        if(suggestion!=null)clipboardOnlyRow();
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
            note.setText("Keep 4 short copies for 3 minutes while the keyboard can access them. Avoid secrets.");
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
        voiceNoteCard(actions);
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
        // Toolbar pins can include the reciprocal shortcut. Refresh its icon and label if so.
        boolean keepToolbar=candidateRail==null&&!(destination==Page.TYPING&&language!=null&&
                candidatesEnabled())&&page!=Page.NUMBERS&&destination!=Page.NUMBERS&&!panelOpen()&&mode!=3&&!Shortcut.pins(savedPins()).contains(Shortcut.VOICE);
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
        String[] names={"System","Light","Dark","Blue"};
        for(int i=0;i<names.length;i++){
            int value=i;
            tool(options,names[i],names[i]+" theme",48,store.prefs.getInt("theme",0)==i?primary():normal(),
                    true,()->{store.prefs.edit().putInt("theme",value).apply();render();});
        }
        LinearLayout geometryChoices=row();
        for(KeyboardDesign.Geometry choice:KeyboardDesign.Geometry.values()){
            boolean selected=choice==KeyboardDesign.geometry(store.prefs);
            tool(geometryChoices,choice.label,choice.label+" typing layout",48,selected?primary():normal(),
                    true,()->store.prefs.edit().putString(KeyboardDesign.LAYOUT,choice.name()).apply());
        }
        LinearLayout styleChoices=row();
        for(KeyboardDesign.Style choice:KeyboardDesign.Style.values()){
            tool(styleChoices,choice.label,choice.label+" key style",48,choice==keyStyle()?primary():normal(),
                    true,()->store.prefs.edit().putString(KeyboardDesign.STYLE,choice.name()).apply());
        }
        LinearLayout controls=row();
        String label="Key borders · "+(borders()?"On":"Off");
        if(!keyStyle().forceBorder())tool(controls,label,label,48,borders()?primary():normal(),true,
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
    private void blueVoiceKeys(){
        int direction=pref("mirrorVoice",false)?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR;
        LinearLayout top=row(),bottom=row();
        top.setLayoutDirection(direction);bottom.setLayoutDirection(direction);
        int h=48;
        glyph(top,"left","Move cursor left",BlueKeyboardTheme.LEFT,h,normal(),fg(),19,
                ()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));
        glyph(top,"right","Move cursor right",BlueKeyboardTheme.RIGHT,h,normal(),fg(),19,
                ()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
        repeat(glyph(top,"back","Delete",BlueKeyboardTheme.ENTER,h,normal(),fg(),19,this::erase));
        boolean number=padShortcut(), quick=quickSwitch();
        if(number)pageKey(bottom,Page.NUMBERS,BlueKeyboardTheme.NUMBER,h);
        character(key(bottom,fa?"،":",","Comma",BlueKeyboardTheme.COMMA,h,normal(),20,()->text(fa?"،":",")));
        float space=BlueKeyboardTheme.SPACE+(number?0:BlueKeyboardTheme.NUMBER)
                +(quick?0:BlueKeyboardTheme.SWITCH);
        TextView spaceKey=key(bottom,"Space","Insert space • swipe horizontally to move the cursor",
                space,h,normal(),16,()->text(" "));
        spaceGestures(spaceKey);
        if(quick)pageKey(bottom,Page.TYPING,BlueKeyboardTheme.SWITCH,h);
        character(key(bottom,".","Full stop",BlueKeyboardTheme.PERIOD,h,normal(),20,()->text(".")));
        glyph(bottom,"enter","Enter or editor action",BlueKeyboardTheme.ENTER,h,
                primary(),onPrimary(),20,this::enter);
    }
    private void voiceKeys(){
        if(blue()){blueVoiceKeys();return;}
        int h=48;
        int direction=pref("mirrorVoice",false)?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR;
        LinearLayout top=row(),bottom=row();
        top.setLayoutDirection(direction);bottom.setLayoutDirection(direction);
        if(padShortcut())pageKey(top,Page.NUMBERS,1,h);
        glyph(top,"left","Move cursor left",padShortcut()?1:2,h,mod(),fg(),19,()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));
        LinearLayout compose=new LinearLayout(this);
        compose.setGravity(Gravity.CENTER);
        plate(compose,dark()?0xff544975:0xffddd4ff,10,2,3,borders());
        compose.addView(new Glyph(this,"compose",fg(),23),dp(30),dp(38));
        TextView title=new TextView(this);
        title.setText("Compose");title.setGravity(Gravity.CENTER);title.setTextColor(fg());fit(title,11,16);
        title.setMaxLines(1);compose.addView(title,dp(67),dp(36));
        compose.setTag(COMPOSE_KEY);
        action(compose,"Voice Compose",this::compose);
        if(voiceBlocked()||terminalConnection()||(inputType()&15)!=1)disable(compose);
        add(top,compose,2.7f,h,0);
        glyph(top,"right","Move cursor right",1,h,mod(),fg(),19,()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
        repeat(glyph(top,"back","Delete",1,h,mod(),fg(),19,this::erase));
        character(key(bottom,fa?"،":",","Comma",quickSwitch()?1:2,h,mod(),22,()->text(fa?"،":",")));
        if(quickSwitch())pageKey(bottom,Page.TYPING,1,h);
        TextView space=key(bottom,"Space","Insert space • swipe horizontally to move the cursor",2.7f,h,normal(),16,()->text(" "));
        spaceGestures(space);
        character(key(bottom,".","Full stop",1,h,mod(),22,()->text(".")));
        glyph(bottom,"enter","Enter or editor action",1,h,primary(),onPrimary(),20,this::enter);
    }
    private void padSymbol(LinearLayout row,String symbols,int index,int h){
        if(index>=symbols.length()){pad(row,1);return;}
        String value=symbols.substring(index,index+1);
        TextView key = key(row,value.equals(" ")?"Space":value,value.equals(" ")?"Insert space":value,
                1,h,normal(),value.equals(" ")?14:22,()->text(value));
        if (!value.equals(" ")) character(key);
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
                character(key(cells,digit,digit,1,h,normal(),23,()->text(digit)));
            }
            if(i==0)repeat(glyph(cells,"back","Delete",1,h,mod(),fg(),23,this::erase));
            if(i==1)glyph(cells,"left","Move cursor left",1,h,mod(),fg(),22,()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));
            if(i==2)glyph(cells,"right","Move cursor right",1,h,mod(),fg(),22,()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
            if(i==3)glyph(cells,"enter","Enter or editor action",1,h,primary(),onPrimary(),22,this::enter);
        }
    }
    private void spaceGestures(View space){
        space.setOnTouchListener(new View.OnTouchListener(){
            private int pointer=MotionEvent.INVALID_POINTER_ID;
            private float originX,originY,anchor;
            private boolean moving,cancelled;

            private void suppressTap(View view){
                view.cancelLongPress();
                view.setPressed(false);
            }

            @Override public boolean onTouch(View view,MotionEvent event){
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    pointer=event.getPointerId(0);
                    anchor=originX=event.getX();
                    originY=event.getY();
                    moving=cancelled=false;
                    return false;
                }
                if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN){
                    cancelled=true;
                    suppressTap(view);
                    return true;
                }
                int index=event.findPointerIndex(pointer);
                if(index<0||!view.isEnabled()||!moving
                        &&event.getEventTime()-event.getDownTime()>=ViewConfiguration.getLongPressTimeout()){
                    cancelled=true;
                    suppressTap(view);
                }
                if(cancelled)return true;
                if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
                    float x=event.getX(index),y=event.getY(index);
                    int slop=ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
                    int distance=Math.max(dp(14),slop+1);
                    float dx=Math.abs(x-originX),dy=Math.abs(y-originY);
                    if(!moving&&dy>slop&&dy>=dx){
                        cancelled=true;
                        suppressTap(view);
                        return true;
                    }
                    if(!moving&&dx>=distance&&dx>dy)moving=true;
                    if(moving){
                        suppressTap(view);
                        int steps=(int)((x-anchor)/distance);
                        if(steps!=0){
                            anchor+=steps*distance;
                            int key=steps<0?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT;
                            afterDictation(()->cursorSteps(key,Math.min(20,Math.abs(steps))));
                        }
                        return true;
                    }
                    if(action==MotionEvent.ACTION_UP){
                        if(dx>slop||dy>slop){
                            suppressTap(view);
                            return true;
                        }
                        return LetterRow.release(view,event);
                    }
                }
                return false;
            }
        });
    }
    private LinearLayout letterRow(LetterRow.Pattern pattern){
        KeyboardDesign.Geometry geometry=typingGeometry();
        LetterRow row=new LetterRow(this,pattern,dp(geometry.letterGutter()),dark(),borders(),blue(),geometry,keyStyle());
        surface.addView(row);
        return row;
    }
    private void dismissAlternates(){
        if(alternateKeys!=null)alternateKeys.dismiss();
    }

    private void openAlternates(View anchor,String variants,EditorInfo editor,InputConnection connection){
        dismissAlternates();
        boolean rtl=android.text.TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(typing))
                ==View.LAYOUT_DIRECTION_RTL;
        AlternateKeys menu=new AlternateKeys(anchor,variants,rtl,dp(48),dp(4),shape(board(),9),
                normal(),mod(),fg(),value->{
                    if(!visible()||editor!=getCurrentInputEditorInfo()||connection!=getCurrentInputConnection())
                        return;
                    text(TypingLayouts.key(value,shift,typing));
                });
        alternateKeys=menu;
        menu.window.setOnDismissListener(()->{
            if(alternateKeys==menu)alternateKeys=null;
            if(clipRefreshDeferred){
                clipRefreshDeferred=false;
                main.post(pendingClipRefresh);
            }
        });
        if(!menu.show())alternateKeys=null;
    }

    private final class LetterTap implements View.OnTouchListener {
        final boolean immediate;
        float downX,downY;
        boolean moved, held;
        int pointer = -1;
        float startX,startY;
        MotionEvent release;
        LetterTap(boolean immediate){this.immediate=immediate;}

        @Override public boolean onTouch(View key,MotionEvent event){
            int phase=event.getActionMasked();
            if(phase==MotionEvent.ACTION_DOWN){
                pointer=event.getPointerId(0);
                startX=event.getRawX();
                startY=event.getRawY();
                held=false;
            }
            if(held){
                int index=event.findPointerIndex(pointer);
                if(index<0||phase==MotionEvent.ACTION_CANCEL||phase==MotionEvent.ACTION_POINTER_DOWN){
                    dismissAlternates();
                    pointer=-1;
                    return true;
                }
                if((phase==MotionEvent.ACTION_MOVE||phase==MotionEvent.ACTION_UP)&&alternateKeys!=null
                        &&alternateKeys.anchor==key){
                    float x=event.getRawX(index),y=event.getRawY(index);
                    boolean beyondSlop=Math.hypot(x-startX,y-startY)>
                            ViewConfiguration.get(KeyboardService.this).getScaledTouchSlop();
                    alternateKeys.track(x,y,beyondSlop,phase==MotionEvent.ACTION_UP);
                }
                if(phase==MotionEvent.ACTION_UP)pointer=-1;
                return true;
            }
            if(phase==MotionEvent.ACTION_UP||phase==MotionEvent.ACTION_CANCEL)pointer=-1;
            boolean correction=typingField()&&language.enabled(LanguageSettings.TOUCH);
            if(!correction)return immediate&&LetterRow.release(key,event);
            float x=event.getX(),y=event.getY();
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:downX=x;downY=y;moved=false;break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    float shortSide=Math.min(key.getWidth(),key.getHeight());
                    float systemSlop=ViewConfiguration.get(key.getContext()).getScaledTouchSlop();
                    // On narrow keys, a drag of a large fraction of the key is still deliberate.
                    float tapSlop=Math.min(Math.max(systemSlop,shortSide*.18f),shortSide*.40f);
                    moved|=Math.hypot(x-downX,y-downY)>tapSlop;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:moved=true;break;
                default:break;
            }
            if(event.getActionMasked()!=MotionEvent.ACTION_UP)return false;
            if(!moved&&event.getPointerCount()==1)release=event;
            try{return LetterRow.release(key,event);}
            finally{release=null;}
        }

        void type(View key,String rendered){
            WordTouch edge=release==null?null:nearbyKeys(key,release.getX(),release.getY());
            if (edge!=null && !manualCorrection.active() && correctImmediateTap(edge,rendered)) return;
            text(rendered,edge);
        }
    }

    private WordTouch nearbyKeys(View key,float x,float y){
        if (!typingField() || !language.enabled(LanguageSettings.TOUCH)
                || key.getWidth()<=0 || key.getHeight()<=0
                || x<0 || y<0 || x>=key.getWidth() || y>=key.getHeight()) return null;
        TouchStrictness strictness=language.strictness();
        double edge=Math.min(Math.min(x,key.getWidth()-x)/key.getWidth(),
                             Math.min(y,key.getHeight()-y)/key.getHeight());
        LanguageEditor editor=typingEditor();
        if (editor==null || editor.start!=editor.end || editor.endsInsideWord()) return null;
        String prefix=editor.currentWord();
        if (!prefix.isEmpty() && !prefix.equals(editor.correctionWord(false))) return null;
        Rect hit=new Rect();
        key.getDrawingRect(hit);
        surface.offsetDescendantRectToMyCoords(key,hit);
        float px=hit.left+x,py=hit.top+y;
        Rect neighbor=new Rect();
        List<String> neighbors=new ArrayList<>(),edgeKeys=new ArrayList<>();
        for(int i=1;i<surface.getChildCount();i++){
            if(!(surface.getChildAt(i) instanceof LinearLayout))continue;
            LinearLayout cells=(LinearLayout)surface.getChildAt(i);
            for(int index=0;index<cells.getChildCount();index++){
                View candidate=cells.getChildAt(index);
                if(candidate==key||!(candidate.getTag() instanceof LetterTap)||!candidate.isShown())continue;
                candidate.getDrawingRect(neighbor);
                surface.offsetDescendantRectToMyCoords(candidate,neighbor);
                if(!physicalNeighbors(hit,neighbor))continue;
                String letter=((TextView)candidate).getText().toString();
                neighbors.add(letter);
                if(edge<=strictness.edge&&adjacentAtTouch(hit,neighbor,px,py,strictness.distance))edgeKeys.add(letter);
            }
        }
        return neighbors.isEmpty()?null:new WordTouch(editor,prefix.length(),neighbors,edgeKeys);
    }

    private boolean correctImmediateTap(WordTouch edge, String literal) {
        TypingLexicon table=activeLexicon();
        if(table==null||edge.edgeKeys.isEmpty())return false;
        String prefix=edge.anchor.correctionWord(false);
        if (!table.mayCorrectTap(prefix,literal)
                ||canLearn()&&personal.protectedSpelling(typing,prefix+literal)) return false;
        String corrected=null;
        for (String letter : edge.edgeKeys) {
            if (!table.strongTapWord(prefix,letter)||language.strictness()==TouchStrictness.HIGH
                    &&table.frequency(prefix+letter)<TouchStrictness.HIGH.frequency) continue;
            if (corrected!=null && !corrected.equals(letter)) return false;
            corrected=letter;
        }
        if(corrected==null)return false;
        if(!applyKeyCorrection(edge.anchor,"",corrected,literal))return !matches(edge.anchor);
        wordTouches.clear();
        resetLearning();
        edited();
        return true;
    }

    static boolean physicalNeighbors(Rect a,Rect b){
        int w=Math.min(a.width(),b.width()),h=Math.min(a.height(),b.height());
        if(w<=0||h<=0)return false;
        int x=Math.min(a.right,b.right)-Math.max(a.left,b.left);
        int y=Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top);
        return (x>=w*.3f&&y>=-h*.15f)||(y>=h*.3f&&x>=-w*.15f);
    }

    static boolean adjacentAtTouch(Rect a,Rect b,float x,float y){
        return adjacentAtTouch(a,b,x,y,TouchStrictness.BALANCED.distance);
    }

    private static boolean adjacentAtTouch(Rect a,Rect b,float x,float y,float limit){
        if(a.width()<=0||a.height()<=0||b.width()<=0||b.height()<=0)return false;
        float gapX=Math.max(0,Math.max(a.left,b.left)-Math.min(a.right,b.right));
        float gapY=Math.max(0,Math.max(a.top,b.top)-Math.min(a.bottom,b.bottom));
        if(gapX>Math.min(a.width(),b.width())*.15f||gapY>Math.min(a.height(),b.height())*.15f)return false;
        float dx=Math.max(0,Math.max(b.left-x,x-b.right))/Math.min(a.width(),b.width());
        float dy=Math.max(0,Math.max(b.top-y,y-b.bottom))/Math.min(a.height(),b.height());
        // Prefer a shared edge over a corner where multiple neighbors are plausible.
        return dx+dy<=limit&&(dx==0||dy==0);
    }

    private void typingRows(int h,boolean numbers){
        boolean english=mode==0&&typing.equals("en");
        boolean persian=mode==0&&typing.equals("fa");
        if(mode==0&&numbers){
            LinearLayout nums=english||persian?letterRow(LetterRow.Pattern.EVEN):row();
            String seq=fa?"۱۲۳۴۵۶۷۸۹۰":"1234567890";
            for(char ch:seq.toCharArray())character(key(nums,""+ch,""+ch,1,h-8,board(),17,()->text(""+ch)));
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
            if(i==2&&mode==0&&!persian&&!typing.equals("he")){
                Glyph modifier=(Glyph)glyph(r,caps?"caps":"shift",shiftLabel(),side,h,mod(),shiftInk(),24,this::shift);
                if(english)((LetterRow)r).onShift(()->{
                    modifier.updateShift(caps,shiftInk());
                    modifier.setContentDescription(shiftLabel());
                });
            }
            for(int j=0;j<letters[i].length;j++){
                String raw=letters[i][j];
                String s=mode==0?TypingLayouts.key(raw,shift,typing):
                        "fa".equals(typing)&&"?".equals(raw)?"؟":raw;
                String variants=mode==0?layout.variants(raw):"";
                String digit=hints&&i==0&&j<digits.length()?digits.substring(j,j+1):null;
                String extra=digit==null?variants:variants+digit;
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
                } else character(v);
                if(english)((LetterRow)r).onShift(()->{
                    String label=TypingLayouts.key(raw,shift,"en");
                    v.setText(label);
                    v.setContentDescription(label+suffix);
                });
                if(!extra.isEmpty())v.setOnLongClickListener(anchor->{
                    clearKeyPreview();
                    touch.held=true;
                    anchor.setPressed(false);
                    if(!anchor.isEnabled()||!anchor.isShown()||!showing)return true;
                    EditorInfo editor=getCurrentInputEditorInfo();
                    InputConnection connection=getCurrentInputConnection();
                    afterDictation(()->{
                        if(!visible()||editor!=getCurrentInputEditorInfo()||connection==null||
                                connection!=getCurrentInputConnection()||!anchor.isShown())return;
                        if(variants.isEmpty())text(digit);
                        else openAlternates(anchor,extra,editor,connection);
                    });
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
        TextView symbols=key(bot,abc?"ABC":fa?"؟۱۲۳":"?123",abc?"Return to letters":
                padShortcut()?"Numbers and symbols • hold for number pad":"Numbers and symbols",1.5f,h,mod(),14,()->{
            if(abc)typingKeyboard();else{mode=1;render();}
        });
        if(!abc&&padShortcut())symbols.setOnLongClickListener(v->{
            if(v.isShown()&&v.isEnabled()&&padShortcut())afterDictation(()->navigate(Page.NUMBERS));
            return true;
        });
        if(mode==1||mode==2){
            key(bot,mode==1?"=\\<":"123","Switch symbol page",1.1f,h,board(),14,()->{mode=mode==1?2:1;render();});
        }else{
            TextView comma=key(bot,fa?"،":",","Comma • hold for emoji",.9f,h,board(),21,()->text(fa?"،":","));
            character(comma);
            if(english||persian)comma.setOnTouchListener(LetterRow::release);
            comma.setOnLongClickListener(v->{clearKeyPreview();afterDictation(()->{mode=3;render();});return true;});
        }
        View globe=glyph(bot,"globe","Switch typing language • hold for Android keyboard picker",1,h,board(),fg(),21,this::changeLayout);
        globe.setOnLongClickListener(v->{
            v.setPressed(false);
            if(v.isEnabled()&&v.isShown()&&visible())afterDictation(this::picker);
            return true;
        });
        TextView space=key(bot,TypingLayouts.by(typing).label.split(" · ")[0],
            "Space • swipe horizontally to move the cursor",quickSwitch()||NumberPad.requested(inputType())?2.84f:4.2f,h,mod(),14,null,KeyFace.SPACE,()->text(" "));
        spaceGestures(space);
        // Together with Space this uses the original 4.2 units. Period and Enter stay put.
        if(quickSwitch()||NumberPad.requested(inputType()))pageKey(bot,NumberPad.requested(inputType())?Page.NUMBERS:Page.VOICE,1.36f,h);
        TextView period=key(bot,".",fa?"Period • hold for Persian half space":"Period • hold for question mark",
                .9f,h,board(),21,()->text("."));
        character(period);
        if(english||persian)period.setOnTouchListener(LetterRow::release);
        period.setOnLongClickListener(v->{
            clearKeyPreview();
            if(english||persian)v.setPressed(false);
            String held=fa?"\u200c":"?";
            afterDictation(()->text(held));
            return true;
        });
        glyph(bot,"enter","Enter or editor action",1.5f,h,primary(),onPrimary(),22,this::enter);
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
        clearKeyPreview();
        dismissAlternates();
        clearHistoryLabels();
        clearClipParts();
        // Keep the same attached recording bar, including its live PCM history and controls.
        View header=review==null?recording:review;
        boolean keep=live==null?keepToolbar:surface.getChildAt(0)==header;
        if(keep)surface.removeViews(1,surface.getChildCount()-1);
        else surface.removeAllViews();
        int width=surface.getWidth()>0?Math.round(surface.getWidth()/getResources().getDisplayMetrics().density):
                getResources().getConfiguration().screenWidthDp;
        int hand=store==null?0:store.prefs.getInt("hand",0);
        int inset=hand==0?0:Math.max(0,Math.min(width-304,width/7));
        KeyboardDesign.Geometry geometry=typingGeometry();
        int side=geometry.side;
        surface.setPadding(dp(side+(hand==2?inset:0)),0,dp(side+(hand==1?inset:0)),dp(4));
        surface.setBackgroundColor(board());
        int normalH=store==null?48:store.prefs.getInt("height",48);
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        int h=geometry.height(normalH,landscape);
        boolean numbers=store!=null&&store.prefs.getBoolean("numberRow",false);
        int panelH=(4*h+(numbers?h-8:0))/3;
        boolean autoPad=page==Page.NUMBERS&&NumberPad.requested(inputType());
        if(autoPad&&suggestion!=null&&canSuggest()&&!clipboard)clipboardOnlyRow();
        if(autoPad&&clipboard){
            LinearLayout top=row();
            icon(top,"return","Close panel",primary(),()->{closePanels();render();});
            pad(top,1);
        }
        if(!keep&&!autoPad){
            if(live!=null)surface.addView(header,new LinearLayout.LayoutParams(-1,review==null?recordingHeight():-2));
            else toolbar(width-inset-2*side);
        }
        if(chooseLayout){
            LinearLayout list=null;
            int idx=0;
            List<String> choices=layouts();
            int pages=(choices.size()+8)/9;
            layoutPage=Math.min(layoutPage,pages-1);
            for(String code:choices.subList(9*layoutPage,Math.min(choices.size(),9*layoutPage+9))){
                if(idx++%(h<40?4:3)==0)list=row();
                String label=TypingLayouts.by(code).label;
                tool(list,label.split(" · ")[0],"Use "+label,Math.min(h,48),code.equals(typing)?normal():mod(),
                    true,()->useLayout(code));
            }
            LinearLayout r=row();
            if(pages>1)tool(r,"‹","Previous layouts",Math.min(h,48),mod(),true,()->{layoutPage=(layoutPage+pages-1)%pages;render();});
            if(pages>1)tool(r,(layoutPage+1)+"/"+pages+" ›","More layouts",Math.min(h,48),mod(),true,()->{layoutPage=(layoutPage+1)%pages;render();});
            tool(r,"System","Choose system keyboard",Math.min(h,48),mod(),true,this::picker);
        }else if(writing!=null)writing.draw(panelH);
        else if(tools&&preview!=null)transcriptPanel(4*h+(numbers?h-8:0));
        else if(tools){
            boolean ai=languageAllowed(LanguageSettings.ENABLE);
            int columns=width-inset<320?3:4;
            int height=4*h+(numbers?h-8:0);
            String key=height+":"+columns+":"+theme()+":"+dark()+":"+page+":"+clipboardBlocked()+":"+toolPage+":"+ai+
                    ":"+(ai&&language.ready(language.selected()))+":"+fileField()+":"+FileTranscript.ready();
            cachedRows(grid,key,()->expandedTools(height,columns,ai));
        }
        else if(clipboard)clipboardPanel();
        else if(editing)editPanel(panelH);
        else if(resizing)resizePanel(normalH);
        else if(theming)themePanel();
        else if(page==Page.NUMBERS&&mode!=3)numberPad(landscape?h:Math.max(h,48));
        else if(page==Page.VOICE&&mode!=3)cachedRows(rows,"voice:"+fa+":"+theme()+":"+dark()+":"+borders(),this::voiceKeys);
        else if(mode==0)cachedRows(rows,typing+":"+shift+":"+caps+":"+h+":"+numbers+":"+theme()+":"+dark()+":"+borders(),
                ()->typingRows(h,numbers));
        else typingRows(h,numbers);
        if(review!=null){
            for(int row=1;row<surface.getChildCount();row++){
                if(surface.getChildAt(row) instanceof ViewGroup){
                    ViewGroup group=(ViewGroup)surface.getChildAt(row);
                    for(int key=0;key<group.getChildCount();key++)group.getChildAt(key).setEnabled(false);
                }
            }
        }
        if(live==null){loadTypingData();queueWords();}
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
        if (action == android.R.id.paste) clipboardEdit();
        else resetLearning();
        InputConnection c=getCurrentInputConnection();
        if(c==null||!c.performContextMenuAction(action))message("Action unavailable in this editor");
    }
    private void repeat(View b){
        class DeletePress implements View.OnTouchListener,Runnable {
            boolean repeated;
            @Override public void run(){
                if(!b.isPressed()||!b.isEnabled()||!b.isShown()||!visible())return;
                repeated=true;
                if(live!=null){afterDictation(KeyboardService.this::erase);return;}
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
