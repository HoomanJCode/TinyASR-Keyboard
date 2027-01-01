package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/** A user-visible, non-exported dialog. Only this focused panel may start note capture. */
public final class VoiceNoteActivity extends Activity {
    private static final int MIC=71;
    private static long requestedAt;
    private static int sequence,requested;
    static boolean unlocked(Context c){
        PowerManager power=c.getSystemService(PowerManager.class);
        KeyguardManager lock=c.getSystemService(KeyguardManager.class);
        return power!=null && power.isInteractive() && lock!=null && !lock.isKeyguardLocked()
                && !lock.isDeviceLocked() && KeyboardService.noteContextSafe();
    }
    static void open(Activity host,boolean record){
        if(!host.hasWindowFocus()||host.isFinishing()||!unlocked(host))return;
        launch(host,record,false);
    }
    static void disarm(){requested=0;}
    static void openFromOrb(VoiceOrbService host){
        if(!VoiceOrbService.running()||!unlocked(host))return;
        launch(host,true,true);
    }
    private static void launch(Context host,boolean record,boolean external){
        Intent launch=new Intent(host,VoiceNoteActivity.class);
        if(external)launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("orb",true);
        // Both orb entry points honor an explicit Stop. A collapse never sets this flag.
        boolean review=host.getSharedPreferences("keyboard",MODE_PRIVATE).getBoolean(VoiceNote.REVIEW_ONLY,false);
        requested=record&&!review?++sequence:0;
        requestedAt=SystemClock.elapsedRealtime();
        launch.putExtra("tap",requested);
        try{host.startActivity(launch);}
        catch(RuntimeException unavailable){
            requested=0;
            Toast.makeText(host,external?"Tap the TinyASR notification to open the note."
                    :"Open Voice typing to try again.",Toast.LENGTH_SHORT).show();
        }
    }

    private final Handler main=new Handler(Looper.getMainLooper());
    private TextView status,body;
    private ScrollView scroll;
    private Button toggle,clear,close;
    private NoteStyle style;
    private boolean wasListening;
    private VoiceNote note;
    private ModelStore store;
    private String saved="";
    private VoiceNote.Snapshot snapshot;
    // A reopened panel must see all previously queued explicit saves and clears.
    private static final java.util.concurrent.ExecutorService files=
            java.util.concurrent.Executors.newSingleThreadExecutor(r->new Thread(r,"TinyASR-note-io"));
    // Serialize re-open behind final decode and the atomic save, never behind capture.
    // Only the main thread changes this gate. Timeout completes it even if native code hangs.
    private static java.util.concurrent.CompletableFuture<Void> pending=
            java.util.concurrent.CompletableFuture.completedFuture(null);
    private java.util.concurrent.CompletableFuture<Void> drain;
    private VoiceNote.Draft writer;
    private String preview="";
    private long lastWrite;
    private LiveDictation take;
    private boolean resumed,automatic,waitingPermission,loaded,busy,watching;
    private int epoch;
    private boolean fromOrb,waitingForPrior;
    private final java.util.function.BiConsumer<LiveDictation,Integer> capture=this::startNative;
    private long tappedAt;
    void orbStopped(){if(fromOrb)leave();}
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){if(drain==null)interruptTake();else leave();}
    };
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){
        TextView v=new TextView(this);
        v.setText(text);v.setTextSize(size);v.setTextColor(style.ink);
        v.setSaveEnabled(false);
        v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        v.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        return v;
    }
    private Button action(String title,Runnable run){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);
        b.setFilterTouchesWhenObscured(true);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setStateListAnimator(null);b.setBackgroundTintList(null);
        b.setPadding(dp(16),dp(6),dp(16),dp(6));
        b.setOnClickListener(v->{if(v.isEnabled())run.run();});
        return b;
    }
    private Button icon(String symbol,String description,Runnable run){
        Button b=action("",run);
        b.setContentDescription(description);b.setPadding(dp(13),0,dp(13),0);
        b.setBackground(style.button(style.surface));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(style.icon(symbol,style.ink,22),null,null,null);
        return b;
    }
    private boolean enabled(){return store!=null && store.prefs.getBoolean(VoiceNote.ENABLED,false);}
    private boolean allowed(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    // This is the visibility reported to the app. Android can additionally
    // suppress third-party overlays without reporting the other app's state.
    static boolean onScreen(View view){
        if(view==null||!view.isAttachedToWindow()||!view.isShown()
                ||view.getWindowVisibility()!=View.VISIBLE)return false;
        for(View node=view;node!=null;){
            if(node.getAlpha()<=0f)return false;
            ViewParent parent=node.getParent();
            node=parent instanceof View?(View)parent:null;
        }
        return view.getGlobalVisibleRect(new android.graphics.Rect());
    }
    private boolean visible(){
        return resumed && !isFinishing() && !isDestroyed() && hasWindowFocus()
                && onScreen(enabled()?toggle:clear)
                && (!fromOrb||VoiceOrbService.running()) && unlocked(this);
    }

    @Override public void onCreate(Bundle state){
        style=new NoteStyle(this,getSharedPreferences("keyboard",MODE_PRIVATE));
        setTheme(style.dark?android.R.style.Theme_Material_Dialog_NoActionBar:
                android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setShowWhenLocked(false);
        setFinishOnTouchOutside(true);
        fromOrb=getIntent().getBooleanExtra("orb",false);
        if(fromOrb&&!VoiceOrbService.running()){finish();return;}
        tappedAt=requestedAt;
        int tap=getIntent().getIntExtra("tap",0);
        automatic=state==null && tap!=0 && requested==tap && SystemClock.elapsedRealtime()-requestedAt<3000;
        requested=0;
        if(!unlocked(this)){finish();return;}
        VoiceOrbService.panelVisible(this,true);
        if(isFinishing())return;
        note=new VoiceNote(getNoBackupFilesDir());
        try{store=new ModelStore(this);}catch(Exception unavailable){store=null;}
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(8),dp(14),dp(14));
        root.setBackground(style.shape(style.surface,24));
        root.setClipToOutline(true);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        LinearLayout title=new LinearLayout(this);title.setGravity(Gravity.CENTER_VERTICAL);
        Glyph logo=new Glyph(this,"wave",style.accent,24);
        title.addView(logo,dp(34),dp(40));
        TextView heading=label("Voice note",19);
        heading.setAccessibilityHeading(true);heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        heading.setPaddingRelative(dp(6),0,0,0);
        title.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        close=icon("close","Close voice note",this::leave);

        root.addView(title,-1,-2);
        scroll=new ScrollView(this);scroll.setSaveEnabled(false);
        scroll.setBackground(style.shape(style.card,16));scroll.setClipToOutline(true);
        body=label("",17);body.setTextIsSelectable(false);
        body.setPadding(dp(14),dp(12),dp(14),dp(12));body.setLineSpacing(dp(2),1.05f);
        body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);scroll.addView(body,-1,-2);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        status=label("Opening note…",13);
        status.setPaddingRelative(dp(5),dp(9),dp(5),dp(9));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout actions=new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        toggle=action("Record",this::press);
        toggle.setCompoundDrawablePadding(dp(6));
        toggle.setTextSize(16);toggle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        toggle.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(automatic)v.post(this::maybeStart);
        });
        clear=icon("trash","Clear voice note",this::confirmClear);
        clear.setBackground(style.button(style.card));
        LinearLayout.LayoutParams primary=new LinearLayout.LayoutParams(0,-2,1);
        primary.setMarginEnd(dp(10));
        title.addView(toggle,dp(48),dp(48));
        title.addView(close,dp(48),dp(48));
        actions.addView(status,primary);
        actions.addView(clear,dp(48),dp(48));
        root.addView(actions,-1,-2);
        setContentView(root);
        Window window=getWindow();
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.22f);
        android.content.res.Configuration config=getResources().getConfiguration();
        int w=dp(config.screenWidthDp),h=dp(config.screenHeightDp);
        if(Build.VERSION.SDK_INT>=30){
            WindowMetrics metrics=getWindowManager().getCurrentWindowMetrics();
            android.graphics.Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            w=Math.min(w,metrics.getBounds().width()-bars.left-bars.right);
            h=Math.min(h,metrics.getBounds().height()-bars.top-bars.bottom);
        }
        int height=Math.min(dp(248),Math.max(1,h-dp(16)));
        window.setLayout(Math.min(dp(320),Math.max(1,w-dp(20))),height);
        window.setGravity(Gravity.TOP|Gravity.RIGHT);
        WindowManager.LayoutParams attrs=window.getAttributes();
        attrs.x=dp(10);
        attrs.y=VoiceNote.dockY(h,height,dp(8),getSharedPreferences("keyboard",0)
                .getFloat(VoiceNoteOrb.POSITION,.70f));
        window.setAttributes(attrs);
        refresh();
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff,filter);
        watching=true;
        load();
    }
    private void load(){
        loaded=false;
        pending.thenRunAsync(()->{
            try{
                VoiceNote.Snapshot loadedNote=note.snapshot();
                main.post(()->{
                    if(isFinishing()||isDestroyed()||!unlocked(this))return;
                    loaded=true;snapshot=loadedNote;saved=loadedNote.text;
                    writer=note.new Draft(snapshot);preview="";lastWrite=0;
                    showSaved();maybeStart();
                });
            }catch(IOException|RuntimeException unreadable){
                main.post(()->{if(!isFinishing()&&!isDestroyed())status.setText("Unable to read the saved note.");});
            }
        },files);
    }
    private void refresh(){
        boolean listening=take!=null&&!take.state.finishing();
        close.setContentDescription(listening?"Pause and close voice note":"Close voice note");
        boolean recordable=enabled()&&VoiceNote.room(saved);
        toggle.setText("");
        toggle.setPadding(dp(13),0,dp(13),0);
        toggle.setContentDescription(listening?"Stop and save":take!=null?"Finishing recording":
                saved.isEmpty()?"Record":"Resume recording");
        toggle.setEnabled(!busy&&loaded&&(listening||take==null&&recordable));
        toggle.setVisibility(take==null&&!enabled()?View.GONE:View.VISIBLE);
        clear.setEnabled(!busy&&loaded&&(take!=null||!saved.isEmpty()));
        clear.setAlpha(clear.isEnabled()?1f:.45f);
        toggle.setTextColor(listening?style.onStop:style.onAccent);
        toggle.setBackground(style.button(listening?style.accent:style.card));
        toggle.setAlpha(toggle.isEnabled()?1f:.55f);
        toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                style.icon(listening?"stop":"mic",listening?style.onAccent:style.ink,21),null,null,null);
        status.setTextColor(listening?style.accent:style.quiet);
        if(listening!=wasListening&&toggle.isShown()&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            toggle.animate().cancel();
            toggle.setScaleX(.97f);toggle.setScaleY(.97f);
            toggle.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
        }
        wasListening=listening;
    }
    private void showSaved(){
        body.setHint("Your voice note will appear here");
        body.setHintTextColor(style.quiet);
        body.setText(saved);
        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
        status.setText(!enabled()?"Enable Voice note orb in Voice typing to record."
                :!VoiceNote.room(saved)?"Note is nearly full. Paste it elsewhere before clearing."
                :saved.isEmpty()?"Ready · saved on this device":"Saved on this device · "+saved.length()+" / "+VoiceNote.LIMIT);
        refresh();
    }
    private void maybeStart(){
        if(!automatic||!visible())return;
        long age=SystemClock.elapsedRealtime()-tappedAt;
        // A fresh tap can reach a focused panel before the previous suffix has
        // finished saving. Keep that intent only while this panel stays in focus.
        if(!loaded){
            if(age<3000&&!pending.isDone()&&allowed()){
                waitingForPrior=true;
                status.setText("Finishing previous speech · listening will resume");
            }
            return;
        }
        automatic=false;
        if(enabled()&&VoiceNote.room(saved)&&!store.prefs.getBoolean(VoiceNote.REVIEW_ONLY,false)
                &&(age<3000||waitingForPrior&&age<15000&&allowed()))press();
    }
    private void press(){
        if(!visible()||!loaded||busy||!enabled())return;
        automatic=false;
        if(take!=null){
            if(take.state.accept()){
                store.prefs.edit().putBoolean(VoiceNote.REVIEW_ONLY,true).apply();
                finishingNote();
            }
            return;
        }
        if(!VoiceNote.room(saved))return;
        if(!allowed()){
            waitingPermission=true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);
            return;
        }
        SpeechMode mode=store.speechMode();
        ModelStore.Plan plan=store.plan(mode.routes());
        if(plan.routes.isEmpty()||!store.ready(plan)){
            status.setText("Download a speech language in Languages, then try again.");return;
        }
        ParallelSpeech.Policy policy=null;
        LanguageSettings language=new LanguageSettings(this,store.prefs);
        if(mode.automatic() && ParallelSpeech.supported(mode.routes()) && ParallelPolicy.enabled(store))
            policy=new ParallelPolicy(this,language,mode.routes().size());
        int id=++epoch;
        LiveDictation active=new LiveDictation(store,plan,false,policy,new Listener(id));
        if(!CaptureOwner.shared.claim(active)){status.setText("Finish the other recording first.");return;}
        take=active;
        status.setText("Listening · up to 2 minutes");
        body.setText(saved);refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try{
            capture.accept(active,id);
            store.prefs.edit().remove(VoiceNote.REVIEW_ONLY).apply();
            main.post(guard);
        }catch(RuntimeException unavailable){failed(id);}
    }
    private void startNative(LiveDictation active,int id){
        active.start(CaptureOwner.shared.hardware);
        new Thread(()->{
            try(NativeSpeech.Model model=new NativeSpeech.Model()){active.run(model);}
            catch(RuntimeException|LinkageError failure){main.post(()->failed(id));}
        },"TinyASR-note-decode").start();
    }
    private final class Listener implements LiveDictation.Listener {
        final int id;
        final AtomicReference<String> latest=new AtomicReference<>();
        Listener(int id){this.id=id;}
        public void level(int ticket,double value){}
        public void stopped(){main.post(()->{if(current(id))finishingNote();});}
        public void limit(){stopped();}
        public void segment(int i,String lang,String text,long end)throws IOException{
            throw new IOException("Unexpected rolling session");
        }
        public void partial(int i,String lang,String text){
            if(latest.getAndSet(text)!=null)return;
            main.post(()->{
                String draft=latest.getAndSet(null);
                if(draft==null || !current(id)||take.state.finishing())return;
                if(!visible()||!allowed()||!enabled()){interruptTake();return;}
                if(draft.trim().isEmpty())return;
                preview=draft;
                if(lastWrite==0||SystemClock.elapsedRealtime()-lastWrite>=750)checkpoint();
                body.setText(saved.isEmpty()?draft:saved+"\n"+draft);
                scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
            });
        }
        public void done(String finalText,String error,String ignored){
            main.post(()->{
                if(!current(id))return;
                if(!enabled()||!allowed()){failed(id);return;}
                if(error!=null||!take.state.complete()){failed(id);return;}
                release();
                persist(finalText==null||finalText.trim().isEmpty()?preview:finalText);
            });
        }
    }
    private boolean current(int id){
        return take!=null && id==epoch && CaptureOwner.shared.owns(take);
    }
    private void finishingNote(){
        if(drain!=null)return;
        drain=new java.util.concurrent.CompletableFuture<>();
        pending=drain;
        main.removeCallbacks(guard);
        checkpoint();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText("Microphone stopped · finalizing…");refresh();
        main.postDelayed(timeout,12000);
    }
    private final Runnable timeout=()->failed(epoch);
    private final Runnable guard=new Runnable(){
        public void run(){
            if(take==null||drain!=null)return;
            if(!visible()||!enabled()||!allowed()){interruptTake();return;}
            main.postDelayed(this,150);
        }
    };
    private void release(){
        main.removeCallbacks(guard);main.removeCallbacks(timeout);epoch++;
        if(take!=null){
            take.cancel();
            CaptureOwner.shared.release(take);take=null;
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void checkpoint(){
        if(preview.isEmpty()||writer==null)return;
        VoiceNote.Draft target=writer;
        String text=preview;
        lastWrite=SystemClock.elapsedRealtime();
        files.execute(()->{
            try{target.update(text);}
            catch(IOException|RuntimeException failure){
                main.post(()->{
                    if(writer==target&&take!=null&&!isDestroyed()&&!isFinishing())
                        status.setText("Could not save live text. Stop and check your note.");
                });
            }
        });
    }
    private void drained(){
        if(drain!=null){drain.complete(null);drain=null;}
    }
    private void failed(int id){
        if(!current(id))return;
        checkpoint();release();drained();
        if(!isDestroyed()&&!isFinishing()){
            Toast.makeText(this,"Recording interrupted. Check the last saved text.",Toast.LENGTH_SHORT).show();
            load();refresh();
        }
    }
    private void persist(String suffix){
        VoiceNote.Draft target=writer;
        busy=true;
        if(!isFinishing()&&!isDestroyed()){
            refresh();status.setText(suffix==null?"Clearing…":"Saving…");
        }
        files.execute(()->{
            try{
                if(suffix==null){
                    target.clear();
                    getSharedPreferences("keyboard",MODE_PRIVATE).edit().remove(VoiceNote.REVIEW_ONLY).apply();
                }else target.update(suffix);
                main.post(()->{drained();if(!isDestroyed()&&!isFinishing())finish();});
            }catch(IOException|RuntimeException e){
                main.post(()->{
                    drained();
                    Toast.makeText(getApplicationContext(),e instanceof VoiceNote.Full?
                            "Voice note full. Check the last saved text.":"Unable to save voice note.",
                            Toast.LENGTH_LONG).show();
                    if(isDestroyed()||isFinishing())return;
                    busy=false;load();refresh();
                });
            }
        });
    }
    private void confirmClear(){
        if(busy||!loaded||!visible()||(take==null && saved.isEmpty()))return;
        // Disarm before showing a modal window. Its focus change must never
        // leave capture running, nor can a queued final beat the confirmation.
        automatic=false;
        checkpoint();release();drained();
        refresh();
        final int request=epoch;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Clear voice note?")
                .setMessage("Delete the entire voice note from this device?")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Clear",(d,i)->{
                    if(resumed && !isFinishing() && !isDestroyed() && !busy && request==epoch
                            && take==null && unlocked(this) && (!fromOrb || VoiceOrbService.running())){
                        ++epoch;
                        persist(null);
                    }
                }).create();
        dialog.setOnDismissListener(d->{
            if(request==epoch&&!busy&&!isFinishing()&&!isDestroyed()){load();refresh();}
        });
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private void interruptTake(){
        checkpoint();release();drained();leave();
    }
    private void leave(){
        automatic=false;
        if(take!=null&&drain==null){
            if(loaded&&enabled()&&allowed()&&unlocked(this)
                    &&(take.state.accept()||take.state.finishing())){
                finishingNote();
            }else{
                checkpoint();release();
            }
        }
        if(body!=null)body.setText("");
        finish();
    }
    @Override public void onRequestPermissionsResult(int id,String[] names,int[] results){
        super.onRequestPermissionsResult(id,names,results);
        if(id==MIC){
            waitingPermission=false;automatic=false;
            if(status!=null)status.setText(allowed()?"Ready. Tap Record to begin.":"Microphone access is off. No recording started.");
        }
    }
    @Override public void onResume(){
        super.onResume();resumed=true;
        if(!unlocked(this)||fromOrb&&!VoiceOrbService.running()){leave();return;}
        maybeStart();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused){automatic=false;if(take!=null)leave();}
        else if(focused)maybeStart();
    }
    @Override public void onPause(){
        resumed=false;automatic=false;
        if(!waitingPermission)leave();
        super.onPause();
    }
    @Override public void onStop(){
        if(!waitingPermission && !isFinishing())leave();
        super.onStop();
    }
    @Override public void onDestroy(){
        if(take!=null&&drain==null)leave();
        if(watching)unregisterReceiver(screenOff);
        if(drain==null)main.removeCallbacksAndMessages(null);
        VoiceOrbService.panelVisible(this,false);
        super.onDestroy();
    }
}
