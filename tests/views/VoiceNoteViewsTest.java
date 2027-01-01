package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk={34,35},qualifiers="w360dp-h720dp-xhdpi")
public class VoiceNoteViewsTest {
    private static void idle(){ShadowLooper.idleMainLooper(60,TimeUnit.MILLISECONDS);}
    private static View find(View view,String label){
        if(view.getContentDescription()!=null&&view.getContentDescription().toString().startsWith(label))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View hit=find(group.getChildAt(i),label);
                if(hit!=null)return hit;
            }
        }
        return null;
    }
    @Test public void toggleAndDrag(){
        Application app=RuntimeEnvironment.getApplication();
        Intent intent=new Intent(app,SettingsActivity.class).putExtra("page","voice");
        var controller=Robolectric.buildActivity(SettingsActivity.class,intent).setup();
        controller.windowFocusChanged(true);
        Activity a=controller.get();
        View root=a.getWindow().getDecorView();
        View option=find(root,"Voice note orb.");
        assertNotNull(option);
        assertNull(find(root,"Record a voice note."));
        option.performClick();idle();
        View orb=find(root,"Record a voice note.");
        assertNotNull(orb);
        long down=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(down,down+5,action,20,action==0?20:-120,0);
            orb.dispatchTouchEvent(event);event.recycle();
        }
        idle();
        assertTrue(app.getSharedPreferences("keyboard",0).contains("note.orb.y"));
        assertNull(Shadows.shadowOf(app).getNextStartedActivity());
        orb.performClick();idle();
        Intent tap=Shadows.shadowOf(app).getNextStartedActivity();
        assertEquals(VoiceNoteActivity.class.getName(),tap.getComponent().getClassName());
        option.performClick();idle();
        assertNull(find(root,"Record a voice note."));
        controller.pause().stop().destroy();
    }
    @Test public void reviewAndMissingModels()throws Exception{
        Application app=RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        app.getSharedPreferences("keyboard",0).edit().putBoolean(VoiceNote.ENABLED,true).commit();
        VoiceNote store=new VoiceNote(app.getNoBackupFilesDir());
        store.append(store.snapshot(),"آزمایش");
        var c=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
        c.windowFocusChanged(true);
        VoiceNoteActivity a=c.get();
        for(int i=0;i<50 && !Boolean.TRUE.equals(ReflectionHelpers.getField(a,"loaded"));i++){
            Thread.sleep(5);idle();
        }
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        TextView body=ReflectionHelpers.getField(a,"body");
        assertEquals("آزمایش",body.getText().toString());
        assertNull(ReflectionHelpers.getField(a,"take"));
        Button record=ReflectionHelpers.getField(a,"toggle");
        record.performClick();idle();
        TextView status=ReflectionHelpers.getField(a,"status");
        assertTrue(status.getText().toString(),status.getText().toString().contains("Download"));
        assertNull(ReflectionHelpers.getField(a,"take"));
        c.pause().stop().destroy();
        assertEquals("آزمایش",store.read());
    }
    @Test public void denyAndConfirmClear()throws Exception{
        Application app=RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
        app.getSharedPreferences("keyboard",0).edit().putBoolean(VoiceNote.ENABLED,true).commit();
        VoiceNote file=new VoiceNote(app.getNoBackupFilesDir());
        String text="آزمایش".repeat(80);
        file.append(file.snapshot(),text);
        var c=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
        c.windowFocusChanged(true);
        VoiceNoteActivity a=c.get();
        for(int i=0;i<50 && !Boolean.TRUE.equals(ReflectionHelpers.getField(a,"loaded"));i++){
            Thread.sleep(5);idle();
        }
        Button record=ReflectionHelpers.getField(a,"toggle");
        record.performClick();idle();
        a.onRequestPermissionsResult(71,new String[]{Manifest.permission.RECORD_AUDIO},
                new int[]{android.content.pm.PackageManager.PERMISSION_DENIED});
        assertNull(ReflectionHelpers.getField(a,"take"));
        assertEquals(text,file.read());
        Button clear=ReflectionHelpers.getField(a,"clear");
        for(int action:new int[]{DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_POSITIVE}){
            assertEquals(text,file.read());
            c.windowFocusChanged(true);
            clear.performClick();idle();
            AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            dialog.getButton(action).performClick();idle();
        }
        for(int i=0;i<50 && !file.read().isEmpty();i++){Thread.sleep(5);idle();}
        assertEquals("",file.read());
        c.pause().stop().destroy();
    }
    @Test public void lockedPanelDoesNotLoad() {
        Application app=RuntimeEnvironment.getApplication();
        var keyguard=Shadows.shadowOf(app.getSystemService(KeyguardManager.class));
        keyguard.setKeyguardLocked(true);
        try{
            var c=Robolectric.buildActivity(VoiceNoteActivity.class).create();
            assertTrue(c.get().isFinishing());
            assertNull(ReflectionHelpers.getField(c.get(),"take"));
            assertNull(ReflectionHelpers.getField(c.get(),"body"));
            c.destroy();
        }finally{keyguard.setKeyguardLocked(false);}
    }
    @Test public void pasteIsExplicitAndPrivate()throws Exception{
        var c=Robolectric.buildService(VoiceTypingService.class).create();
        KeyboardService ime=c.get();
        try{
            var prefs=ime.getSharedPreferences("keyboard",0);
            prefs.edit().putBoolean(VoiceNote.ENABLED,true).commit();
            String secret="نمونهٔ ذخیره شده";
            VoiceNote local=new VoiceNote(ime.getNoBackupFilesDir());
            local.append(local.snapshot(),secret);
            View root=ime.onCreateInputView();
            var screen=Robolectric.buildActivity(Activity.class).setup();
            screen.get().setContentView(root,new ViewGroup.LayoutParams(-1,-2));
            screen.visible().windowFocusChanged(true);
            EditorInfo info=new EditorInfo();info.inputType=1;info.packageName="local.test";
            Editable target=new SpannableStringBuilder();Selection.setSelection(target,0);
            BaseInputConnection ic=new BaseInputConnection(root,true){
                @Override public Editable getEditable(){return target;}
            };
            ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
            ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
            ime.onStartInput(info,false);ime.onStartInputView(info,false);ShadowLooper.idleMainLooper(350,TimeUnit.MILLISECONDS);
            Runnable chip=ime.voiceNotePasteAction();
            assertNotNull(chip);
            info.fieldId=191;
            chip.run();assertEquals("",target.toString());
            info.fieldId=0;
            View button=find(root,"Clipboard");
            assertTrue("clipboard enabled",button.isEnabled());
            assertTrue("clipboard visible",button.isShown());
            assertTrue("clipboard click",button.performClick());idle();
            assertTrue("panel open",Boolean.TRUE.equals(ReflectionHelpers.getField(ime,"clipboard")));
            assertTrue("showing", Boolean.TRUE.equals(ReflectionHelpers.getField(ime,"showing")));
            assertSame("surface",root,ReflectionHelpers.getField(ime,"surface"));
            assertTrue("attached",root.isAttachedToWindow());
            assertTrue("shown",root.isShown());
            assertEquals("visibility",View.VISIBLE,root.getWindowVisibility());
            assertTrue("interactive",ime.getSystemService(PowerManager.class).isInteractive());
            assertFalse("keyguard",ime.getSystemService(KeyguardManager.class).isKeyguardLocked());
            for(String method:new String[]{"visible","canSuggest","proseField","canPasteNote"})
                assertTrue(method,Boolean.TRUE.equals(ReflectionHelpers.callInstanceMethod(ime,method)));
            View paste=find(root,"Paste saved voice note");assertNotNull(paste);
            assertEquals("",target.toString());
            assertNull(find(root,secret));
            android.content.ClipboardManager manager=ime.getSystemService(android.content.ClipboardManager.class);
            ClipData before=manager.getPrimaryClip();
            chip.run();assertEquals("old strip action","",target.toString());
            paste.performClick();idle();
            assertEquals(secret,target.toString());
            assertSame(before,manager.getPrimaryClip());
            android.util.LruCache<String,Boolean> protectedEdits=ReflectionHelpers.getField(ime,"pastedFields");
            assertEquals(Boolean.TRUE,protectedEdits.get("local.test/0"));
            assertNull(ReflectionHelpers.callInstanceMethod(ime,"correctionSnapshot"));
            info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            paste.performClick();idle();
            assertEquals(secret,target.toString());
            info.imeOptions=0;
            info.inputType=0x81;paste.performClick();idle();
            assertNull(ime.voiceNotePasteAction());
            assertEquals(secret,target.toString());
            ime.onStartInput(info,false);ime.onStartInputView(info,false);idle();
            assertNull(find(root,"Paste saved voice note"));
            ime.onFinishInputView(true);screen.pause().stop().destroy();
        }finally{c.destroy();}
    }
    private static final String PREF="keyboard";
    private static void optIn(Application app){
        app.getSharedPreferences(PREF,0).edit().putBoolean(VoiceNote.ENABLED,true).commit();
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    }
    @Test public void permissionsAreIndependentAndNeverStartFromResume(){
        Application app=RuntimeEnvironment.getApplication();
        Intent intent=new Intent(app,SettingsActivity.class).putExtra("page","voice");
        var settings=Robolectric.buildActivity(SettingsActivity.class,intent).setup();
        settings.windowFocusChanged(true);
        SettingsActivity a=settings.get();
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        ReflectionHelpers.callInstanceMethod(a,"toggleOverlay");
        assertNull(Shadows.shadowOf(app).getNextStartedActivity());
        app.getSharedPreferences(PREF,0).edit().putBoolean(VoiceNote.ENABLED,true).commit();
        ReflectionHelpers.callInstanceMethod(a,"toggleOverlay");
        Intent permission=Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(permission);
        assertEquals(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,permission.getAction());
        assertEquals("package:"+a.getPackageName(),permission.getDataString());
        assertNull(Shadows.shadowOf(app).getNextStartedService());
        settings.windowFocusChanged(false);
        optIn(app);
        assertFalse(VoiceOrbService.start(a));
        settings.windowFocusChanged(true);
        assertNull(Shadows.shadowOf(app).getNextStartedService());
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
        assertFalse(VoiceOrbService.start(a));
        assertFalse(VoiceOrbService.active());
        settings.pause().stop().destroy();
    }
    @Test public void displaySessionAndDirectNotification()throws Exception{
        Application app=RuntimeEnvironment.getApplication();
        optIn(app);
        var settings=Robolectric.buildActivity(SettingsActivity.class,new Intent(app,SettingsActivity.class)
                .putExtra("page","voice")).setup();
        settings.windowFocusChanged(true);
        var service=Robolectric.buildService(VoiceOrbService.class).create();
        VoiceOrbService s=service.get();
        try{
            ReflectionHelpers.callInstanceMethod(settings.get(),"toggleOverlay");
            Intent start=Shadows.shadowOf(app).getNextStartedService();
            assertNotNull(start);
            assertEquals(VoiceOrbService.class.getName(),start.getComponent().getClassName());
            assertEquals(Service.START_NOT_STICKY,s.onStartCommand(start,0,1));
            assertTrue("active",VoiceOrbService.running());
            assertNull("in-app control only",ReflectionHelpers.getField(s,"orb"));
            var fg=Shadows.shadowOf(s);
            Notification n=fg.getLastForegroundNotification();
            assertNotNull(n);
            assertEquals(Notification.VISIBILITY_SECRET,n.visibility);
            assertEquals(android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,s.getForegroundServiceType());
            assertTrue(Shadows.shadowOf(n.contentIntent).isImmutable());
            assertTrue(Shadows.shadowOf(n.contentIntent).isActivity());
            assertFalse(Shadows.shadowOf(n.contentIntent).getSavedIntent().hasExtra("tap"));
            assertEquals("Stop orb",n.actions[0].title.toString());
            assertTrue(Shadows.shadowOf(n.actions[0].actionIntent).isImmutable());
            settings.windowFocusChanged(false);idle();
            OverlayOrb orb=ReflectionHelpers.getField(s,"orb");
            assertNotNull("external orb",orb);
            View button=ReflectionHelpers.getField(orb,"button");
            WindowManager.LayoutParams lp=ReflectionHelpers.getField(orb,"attrs");
            assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,lp.type);
            assertEquals(lp.width,lp.height);
            assertEquals(60,Math.round(lp.width/button.getResources().getDisplayMetrics().density));
            assertTrue((lp.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0);
            assertTrue((lp.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)!=0);
            assertEquals(0,lp.flags&WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
            assertTrue(VoiceNoteActivity.onScreen(button));
            button.setVisibility(View.INVISIBLE);
            button.performClick();idle();
            assertNull(Shadows.shadowOf(app).getNextStartedActivity());
            button.setVisibility(View.VISIBLE);button.setAlpha(0f);
            button.performClick();idle();
            assertNull(Shadows.shadowOf(app).getNextStartedActivity());
            button.setAlpha(1f);idle();
            int before=lp.y,oldX=lp.x;
            long time=SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}){
                MotionEvent event=MotionEvent.obtain(time,time+5,action,20,action==0?20:-100,0);
                button.dispatchTouchEvent(event);event.recycle();
            }
            assertTrue(lp.y<before);assertEquals(oldX,lp.x);
            assertNull(Shadows.shadowOf(app).getNextStartedActivity());
            button.performClick();idle();
            Intent launch=Shadows.shadowOf(app).getNextStartedActivity();
            assertNotNull("direct activity",launch);
            assertTrue(launch.getBooleanExtra("orb",false));
            assertTrue(launch.getIntExtra("tap",0)!=0);
            assertEquals(VoiceNoteActivity.class.getName(),launch.getComponent().getClassName());
            ShadowLooper.idleMainLooper(3100,TimeUnit.MILLISECONDS);
            var dialog=Robolectric.buildActivity(VoiceNoteActivity.class,launch).setup();
            dialog.windowFocusChanged(true);
            assertFalse("stale tap",Boolean.TRUE.equals(ReflectionHelpers.getField(dialog.get(),"automatic")));
            assertNull(ReflectionHelpers.getField(dialog.get(),"take"));
            assertNull(ReflectionHelpers.getField(s,"orb"));
            dialog.pause().stop().destroy();idle();
            assertNotNull(ReflectionHelpers.getField(s,"orb"));
            BroadcastReceiver events=ReflectionHelpers.getField(s,"events");
            events.onReceive(s,new Intent(Intent.ACTION_SCREEN_OFF));idle();
            assertNull(ReflectionHelpers.getField(s,"orb"));
            var keyguard=Shadows.shadowOf(app.getSystemService(KeyguardManager.class));
            keyguard.setKeyguardLocked(true);
            events.onReceive(s,new Intent(Intent.ACTION_SCREEN_ON));
            assertNull(ReflectionHelpers.getField(s,"orb"));
            keyguard.setKeyguardLocked(false);
            events.onReceive(s,new Intent(Intent.ACTION_USER_PRESENT));idle();
            assertNotNull(ReflectionHelpers.getField(s,"orb"));
            s.onStartCommand(Shadows.shadowOf(n.actions[0].actionIntent).getSavedIntent(),0,2);
            assertFalse(VoiceOrbService.active());
            assertNull(ReflectionHelpers.getField(s,"orb"));
            assertTrue(fg.isForegroundStopped());
            s.onStartCommand(start,0,3);
            assertFalse("no stale restart",VoiceOrbService.active());
        }finally{
            VoiceOrbService.stop();service.destroy();settings.pause().stop().destroy();
        }
    }
    @Test public void revocationRemovesOrb(){
        Application app=RuntimeEnvironment.getApplication();optIn(app);
        var settings=Robolectric.buildActivity(SettingsActivity.class).setup();
        settings.windowFocusChanged(true);
        var service=Robolectric.buildService(VoiceOrbService.class).create();
        VoiceOrbService s=service.get();
        try{
            assertTrue(VoiceOrbService.start(settings.get()));
            s.onStartCommand(Shadows.shadowOf(app).getNextStartedService(),0,1);
            settings.windowFocusChanged(false);idle();
            assertNotNull(ReflectionHelpers.getField(s,"orb"));
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
            AppOpsManager.OnOpChangedListener listener=ReflectionHelpers.getField(s,"changed");
            listener.onOpChanged(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,s.getPackageName());idle();
            assertFalse(VoiceOrbService.active());
            assertTrue(Shadows.shadowOf(s).isStoppedBySelf());
            assertNull(ReflectionHelpers.getField(s,"orb"));
        }finally{
            VoiceOrbService.stop();service.destroy();settings.pause().stop().destroy();
        }
    }
    @Test public void interruptedPanelCancelsAnUnfinishedTicket()throws Exception{
        Application app=RuntimeEnvironment.getApplication();optIn(app);
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        VoiceNote file=new VoiceNote(app.getNoBackupFilesDir());file.append(file.snapshot(),"پیشین");
        for(String event:new String[]{"pause","focus","lock","revoke"}){
            Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
            var screen=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
            screen.windowFocusChanged(true);
            VoiceNoteActivity a=screen.get();
            ModelStore store=ReflectionHelpers.getField(a,"store");
            // Exercise actual lifecycle and ticket cancellation without opening a microphone.
            LiveDictation take=new LiveDictation(store,store.plan(),false,null,null);
            assertTrue(CaptureOwner.shared.claim(take));
            assertTrue(take.state.start());
            ReflectionHelpers.setField(a,"take",take);
            if("pause".equals(event))screen.pause();
            else if("focus".equals(event))screen.windowFocusChanged(false);
            else if("lock".equals(event)){
                BroadcastReceiver screenOff=ReflectionHelpers.getField(a,"screenOff");
                screenOff.onReceive(a,new Intent(Intent.ACTION_SCREEN_OFF));
            }else{
                Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
                Runnable guard=ReflectionHelpers.getField(a,"guard");guard.run();
            }
            assertTrue(event,a.isFinishing());
            assertTrue(event,take.state.idle());
            assertFalse(event,CaptureOwner.shared.owns(take));
            assertEquals("پیشین",file.read());
            if(!"pause".equals(event))screen.pause();
            screen.stop().destroy();
        }
    }
    @Test public void freshTapNeedsVisiblePanelAndIsConsumedOnce()throws Exception{
        Application app=RuntimeEnvironment.getApplication();optIn(app);
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        var settings=Robolectric.buildActivity(SettingsActivity.class).setup();
        settings.windowFocusChanged(true);
        var service=Robolectric.buildService(VoiceOrbService.class).create();
        VoiceOrbService s=service.get();
        try{
            assertTrue(VoiceOrbService.start(settings.get()));
            s.onStartCommand(Shadows.shadowOf(app).getNextStartedService(),0,1);
            settings.windowFocusChanged(false);idle();
            OverlayOrb orb=ReflectionHelpers.getField(s,"orb");
            View button=ReflectionHelpers.getField(orb,"button");
            button.performClick();
            Intent tap=Shadows.shadowOf(app).getNextStartedActivity();assertNotNull(tap);
            var screen=Robolectric.buildActivity(VoiceNoteActivity.class,tap).create().start().resume();
            VoiceNoteActivity dialog=screen.get();
            for(int i=0;i<40&&!Boolean.TRUE.equals(ReflectionHelpers.getField(dialog,"loaded"));i++){
                Thread.sleep(5);idle();
            }
            assertTrue(Boolean.TRUE.equals(ReflectionHelpers.getField(dialog,"automatic")));
            assertNull(ReflectionHelpers.getField(dialog,"take"));
            screen.visible().windowFocusChanged(true);idle();
            assertFalse(Boolean.TRUE.equals(ReflectionHelpers.getField(dialog,"automatic")));
            TextView status=ReflectionHelpers.getField(dialog,"status");
            assertTrue(status.getText().toString(),status.getText().toString().contains("Download"));
            assertNull(ReflectionHelpers.getField(dialog,"take"));
            screen.pause().stop().destroy();
            var replay=Robolectric.buildActivity(VoiceNoteActivity.class,tap).create();
            assertFalse(Boolean.TRUE.equals(ReflectionHelpers.getField(replay.get(),"automatic")));
            VoiceOrbService.stop();
            assertTrue(replay.get().isFinishing());
            replay.destroy();
        }finally{VoiceOrbService.stop();service.destroy();settings.pause().stop().destroy();}
    }
    private static void awaitNote(VoiceNoteActivity a)throws Exception{
        for(int i=0;i<80&&!Boolean.TRUE.equals(ReflectionHelpers.getField(a,"loaded"));i++){
            Thread.sleep(4);idle();
        }
        assertTrue(Boolean.TRUE.equals(ReflectionHelpers.getField(a,"loaded")));
        idle();
    }
    // Create an actual listener and an active state ticket without starting AudioRecord.
    private static LiveDictation.Listener attachTake(VoiceNoteActivity a)throws Exception{
        ModelStore store=ReflectionHelpers.getField(a,"store");
        int epoch=(Integer)ReflectionHelpers.getField(a,"epoch")+1;
        ReflectionHelpers.setField(a,"epoch",epoch);
        var ctor=Class.forName(VoiceNoteActivity.class.getName()+"$Listener")
                .getDeclaredConstructor(VoiceNoteActivity.class,int.class);
        ctor.setAccessible(true);
        LiveDictation.Listener listener=(LiveDictation.Listener)ctor.newInstance(a,epoch);
        LiveDictation take=new LiveDictation(store,store.plan(),false,null,listener);
        assertTrue(CaptureOwner.shared.claim(take));assertTrue(take.state.start());
        ReflectionHelpers.setField(a,"take",take);
        ReflectionHelpers.callInstanceMethod(a,"refresh");
        return listener;
    }
    @Test public void clearDuringCaptureOrFlushRejectsQueuedAndLateResults()throws Exception{
        Application app=RuntimeEnvironment.getApplication();optIn(app);
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        VoiceNote file=new VoiceNote(app.getNoBackupFilesDir());
        for(boolean flushing:new boolean[]{false,true}){
            if(!flushing)file.append(file.snapshot(),"قبل");
            var screen=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
            screen.windowFocusChanged(true);
            VoiceNoteActivity a=screen.get();awaitNote(a);
            var old=attachTake(a);
            old.partial(0,"fa","پیش‌نویس");idle();
            TextView body=ReflectionHelpers.getField(a,"body");
            assertTrue(body.getText().toString().contains("پیش‌نویس"));
            LiveDictation take=ReflectionHelpers.getField(a,"take");
            if(flushing){
                Button stop=ReflectionHelpers.getField(a,"toggle");
                stop.performClick();assertTrue(take.state.finishing());
            }
            old.partial(0,"fa","queued");old.done("queued",null,"");
            Button clear=ReflectionHelpers.getField(a,"clear");
            assertTrue(clear.isEnabled());clear.performClick();
            assertTrue(take.state.idle());
            assertFalse(CaptureOwner.shared.owns(take));
            idle();
            AlertDialog confirm=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(confirm.isShowing());
            assertEquals(flushing?"":"قبل",file.read());
            confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
            for(int i=0;i<80&&!a.isFinishing();i++){Thread.sleep(4);idle();}
            assertTrue(a.isFinishing());
            assertEquals("",file.read());
            screen.pause().stop().destroy();
            var reopen=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
            reopen.windowFocusChanged(true);
            VoiceNoteActivity b=reopen.get();awaitNote(b);
            var active=attachTake(b);active.partial(0,"fa","جدید");idle();
            old.partial(0,"fa","late");old.stopped();old.limit();old.done("late",null,"");idle();
            TextView newBody=ReflectionHelpers.getField(b,"body");
            assertEquals("جدید",newBody.getText().toString());
            LiveDictation fresh=ReflectionHelpers.getField(b,"take");
            assertTrue(CaptureOwner.shared.owns(fresh));
            assertFalse(fresh.state.finishing());
            assertEquals("",file.read());
            reopen.pause().stop().destroy();
        }
    }
    @Test public void hideDisableAndRevocationKeepSavedTextAndInvalidateOldTake()throws Exception{
        Application app=RuntimeEnvironment.getApplication();
        VoiceNote file=new VoiceNote(app.getNoBackupFilesDir());
        file.append(file.snapshot(),"ماندگار");
        for(String event:new String[]{"hidden","revoke","disable","close"}){
            optIn(app);Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
            var screen=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
            screen.windowFocusChanged(true);
            VoiceNoteActivity a=screen.get();awaitNote(a);
            var listener=attachTake(a);
            Button toggle=ReflectionHelpers.getField(a,"toggle");
            assertTrue(VoiceNoteActivity.onScreen(toggle));
            if("hidden".equals(event)){
                toggle.setVisibility(View.INVISIBLE);
                assertFalse(VoiceNoteActivity.onScreen(toggle));
            }else if("revoke".equals(event))Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
            else if("disable".equals(event))app.getSharedPreferences(PREF,0).edit().putBoolean(VoiceNote.ENABLED,false).commit();
            else screen.windowFocusChanged(false);
            listener.partial(0,"fa","old");idle();
            assertTrue(event,a.isFinishing());
            assertNull(ReflectionHelpers.getField(a,"take"));
            screen.pause().stop().destroy();
            var reopen=Robolectric.buildActivity(VoiceNoteActivity.class).setup();
            reopen.windowFocusChanged(true);awaitNote(reopen.get());
            listener.done("late",null,"");listener.partial(0,"fa","late");idle();
            TextView body=ReflectionHelpers.getField(reopen.get(),"body");
            assertEquals("ماندگار",body.getText().toString());
            assertEquals("ماندگار",file.read());
            reopen.pause().stop().destroy();
        }
    }
}
