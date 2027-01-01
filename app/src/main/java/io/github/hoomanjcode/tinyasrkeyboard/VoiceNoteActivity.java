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
        requested=record?++sequence:0;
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
    private VoiceNote note;
    private ModelStore store;
    private String saved="";
    private VoiceNote.Snapshot snapshot;
    // A reopened panel must see all previously queued explicit saves and clears.
    private static final java.util.concurrent.ExecutorService files=
            java.util.concurrent.Executors.newSingleThreadExecutor(r->new Thread(r,"TinyASR-note-io"));
    private LiveDictation take;
    private boolean resumed,automatic,waitingPermission,loaded,busy,watching;
    private int epoch;
    private boolean fromOrb;
    private long tappedAt;
    void orbStopped(){if(fromOrb)leave();}
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){leave();}
    };
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){
        TextView v=new TextView(this);
        v.setText(text);v.setTextSize(size);v.setTextColor(0xff1d3246);
        v.setSaveEnabled(false);
        v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        v.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        return v;
    }
    private Button action(String title,Runnable run){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);
        b.setMinHeight(dp(48));b.setMinWidth(0);b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(v->run.run());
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
                && onScreen(toggle)
                && (!fromOrb||VoiceOrbService.running()) && unlocked(this);
    }

    @Override public void onCreate(Bundle state){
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
        root.setPadding(dp(16),dp(12),dp(16),dp(12));root.setBackgroundColor(0xfff4f7fb);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        LinearLayout title=new LinearLayout(this);title.setGravity(Gravity.CENTER_VERTICAL);
        title.addView(label("Voice note",20),new LinearLayout.LayoutParams(0,-2,1));
        close=action("Close",this::leave);
        title.addView(close);
        root.addView(title,-1,-2);
        status=label("Opening note…",14);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status,-1,-2);
        scroll=new ScrollView(this);scroll.setSaveEnabled(false);
        body=label("",17);body.setTextIsSelectable(false);body.setPadding(0,dp(8),0,dp(8));
        body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);scroll.addView(body,-1,-2);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(this);
        toggle=action("Record",this::press);
        toggle.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(automatic)v.post(this::maybeStart);
        });
        clear=action("Clear",this::confirmClear);
        actions.addView(toggle,new LinearLayout.LayoutParams(0,-2,1.4f));
        actions.addView(clear,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(actions,-1,-2);
        setContentView(root);
        android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
        getWindow().setLayout(Math.min(dp(410),metrics.widthPixels-dp(18)),
                Math.min(dp(370),Math.round(metrics.heightPixels*.88f)));
        refresh();
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff,filter);
        watching=true;
        files.execute(()->{
            try{
                VoiceNote.Snapshot loadedNote=note.snapshot();
                main.post(()->{
                    if(isFinishing()||isDestroyed()||!unlocked(this))return;
                    loaded=true;snapshot=loadedNote;saved=loadedNote.text;showSaved();maybeStart();
                });
            }catch(IOException|RuntimeException unreadable){
                main.post(()->{if(!isFinishing()&&!isDestroyed())status.setText("Unable to read the saved note.");});
            }
        });
    }
    private void refresh(){
        boolean listening=take!=null && !take.state.finishing();
        close.setText(take==null?"Close":"Discard");
        toggle.setText(listening?"■ Stop and save":take!=null?"Finishing…":"Record");
        toggle.setEnabled(!busy && loaded && (listening || take==null && enabled() && VoiceNote.room(saved)));
        clear.setEnabled(!busy && loaded && (take!=null || !saved.isEmpty()));
        status.setTextColor(listening?0xff9e2423:0xff36546e);
    }
    private void showSaved(){
        body.setText(saved.isEmpty()?"No saved text":saved);
        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
        status.setText(!enabled()?"Enable Voice note orb in Voice typing to record."
                :!VoiceNote.room(saved)?"Note is nearly full. Paste it elsewhere before clearing."
                :"Saved on this device · "+saved.length()+" / "+VoiceNote.LIMIT);
        refresh();
    }
    private void maybeStart(){
        if(automatic && loaded && visible()){
            automatic=false;
            if(enabled() && VoiceNote.room(saved) && SystemClock.elapsedRealtime()-tappedAt<3000)press();
        }
    }
    private void press(){
        if(!visible()||!loaded||busy||!enabled())return;
        automatic=false;
        if(take!=null){
            if(take.state.accept())finishingNote();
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
        if(mode.automatic() && ParallelSpeech.supported(mode.routes()) && store.prefs.getBoolean(ParallelSpeech.PREF,false))
            policy=new ParallelPolicy(this,new LanguageSettings(this,store.prefs),mode.routes().size());
        int id=++epoch;
        LiveDictation active=new LiveDictation(store,plan,false,policy,new Listener(id));
        if(!CaptureOwner.shared.claim(active)){status.setText("Finish the other recording first.");return;}
        take=active;
        status.setText("● Listening · up to 2 minutes. Closing discards this take.");
        body.setText(saved);refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try{
            active.start(CaptureOwner.shared.hardware);
            new Thread(()->{
                try(NativeSpeech.Model model=new NativeSpeech.Model()){active.run(model);}
                catch(RuntimeException|LinkageError failure){main.post(()->failed(id));}
            },"TinyASR-note-decode").start();
            main.post(guard);
        }catch(RuntimeException unavailable){failed(id);}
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
                if(!visible()||!allowed()||!enabled()){leave();return;}
                body.setText(saved.isEmpty()?draft:saved+"\n"+draft);
                scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
            });
        }
        public void done(String finalText,String error,String ignored){
            main.post(()->{
                if(!current(id))return;
                if(!visible()||!enabled()||!allowed()){leave();return;}
                if(error!=null||!take.state.complete()){failed(id);return;}
                release();
                if(finalText.trim().isEmpty()){finish();return;}
                persist(finalText);
            });
        }
    }
    private boolean current(int id){
        return take!=null && id==epoch && CaptureOwner.shared.owns(take);
    }
    private void finishingNote(){
        status.setText("Microphone stopped · finalizing…");refresh();
        main.removeCallbacks(timeout);main.postDelayed(timeout,12000);
    }
    private final Runnable timeout=()->failed(epoch);
    private final Runnable guard=new Runnable(){
        public void run(){
            if(take==null)return;
            if(!visible()||!enabled()||!allowed()){leave();return;}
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
    private void failed(int id){
        if(!current(id))return;
        release();showSaved();status.setText("Recording failed. Saved note unchanged.");
    }
    private void persist(String suffix){
        VoiceNote.Snapshot before=snapshot;
        busy=true;refresh();status.setText(suffix==null?"Clearing…":"Saving…");
        files.execute(()->{
            try{
                if(suffix==null)note.clear(before);else note.append(before,suffix);
                main.post(()->{if(!isDestroyed())finish();});
            }catch(IOException|RuntimeException e){
                main.post(()->{
                    if(isDestroyed()||isFinishing())return;
                    busy=false;refresh();
                    status.setText(e instanceof VoiceNote.Full?"Take too long. Saved note unchanged. Try a shorter take."
                            :"Could not save. Reopen the note and try again.");
                });
            }
        });
    }
    private void confirmClear(){
        if(busy||!loaded||!visible()||(take==null && saved.isEmpty()))return;
        // Disarm before showing a modal window. Its focus change must never
        // leave capture running, nor can a queued final beat the confirmation.
        boolean interrupted=take!=null;
        automatic=false;
        release();
        showSaved();
        final int request=epoch;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Clear voice note?")
                .setMessage((interrupted?"Recording stopped. The unfinished take was discarded. ":"")
                        +"Clear the entire saved note from this device?")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Clear",(d,i)->{
                    if(resumed && !isFinishing() && !isDestroyed() && !busy && request==epoch
                            && take==null && unlocked(this) && (!fromOrb || VoiceOrbService.running())){
                        ++epoch;
                        persist(null);
                    }
                }).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private void leave(){
        automatic=false;release();
        if(body!=null)body.setText("");
        saved="";snapshot=null;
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
        release();
        if(watching)unregisterReceiver(screenOff);
        main.removeCallbacksAndMessages(null);
        VoiceOrbService.panelVisible(this,false);
        super.onDestroy();
    }
}
