package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.Activity;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.AudioRecord;
import android.os.SystemClock;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAudioRecord;
import org.robolectric.shadows.ShadowInputMethodManager;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Android framework and native Skia on the host JVM. Only the test process supplies public PCM. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w360dp-h800dp-xhdpi",shadows=ViewsTest.PickerShadow.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ViewsTest {
    // Robolectric 4.14 does not track requests to show Android's input-method picker.
    @Implements(InputMethodManager.class)
    public static class PickerShadow extends ShadowInputMethodManager {
        int requests;
        @Implementation protected void showInputMethodPicker(){requests++;}
    }
    private PickerShadow picker;
    private KeyboardService ime;
    private ModelStore store;
    private EditorInfo info;
    private ViewGroup view;
    private final Editable field=new SpannableStringBuilder("existing");
    private int commits, sends, lastAction, cursor, width=360;
    private static final Path ROOT=Paths.get(".deps/smoke");
    private static final Path SHOTS=Paths.get(System.getProperty("shots"));
    private static final class Clip implements ShadowAudioRecord.AudioRecordSource {
        final ShortBuffer pcm;
        volatile int reads, samples;
        volatile AudioRecord device;
        long next;
        volatile long firstSample;
        Clip(String name)throws IOException{
            pcm=ByteBuffer.wrap(Files.readAllBytes(ROOT.resolve(name))).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        }
        @Override public int readInShortArray(short[] dest,int offset,int size,boolean blocking){
            reads++;
            if(System.nanoTime()<next)return 0;
            int n=Math.min(size,pcm.remaining());
            pcm.get(dest,offset,n);
            if(n>0&&firstSample==0)firstSample=System.nanoTime();
            samples+=n;
            next=System.nanoTime()+n*62500L;
            return n;
        }
    }
    private Clip source(String name)throws Exception{
        Clip clip=new Clip(name);
        ShadowAudioRecord.setSourceProvider(rec->{clip.device=rec;return clip;});
        return clip;
    }
    @Before public void open()throws Exception{
        Files.createDirectories(SHOTS);
        org.robolectric.shadows.ShadowApplication.getInstance().grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        picker=org.robolectric.shadow.api.Shadow.extract(ime.getSystemService(Context.INPUT_METHOD_SERVICE));
        store=new ModelStore(ime);
        store.selectSpeech(Arrays.asList("en","fa"));
        for(ModelStore.Pack file:store.plan().files){
            Files.copy(ROOT.resolve(file.local()),store.path(file).toPath(),StandardCopyOption.REPLACE_EXISTING);
            store.verify(file);
        }
        view=(ViewGroup)ime.onCreateInputView();
        info=new EditorInfo();
        info.inputType=1;info.imeOptions=EditorInfo.IME_ACTION_SEND;info.packageName="test";
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        Selection.setSelection(field,field.length());
        InputConnection ic=new BaseInputConnection(view,true){
            @Override public Editable getEditable(){return field;}
            @Override public boolean commitText(CharSequence value,int position){commits++;return super.commitText(value,position);}
            @Override public boolean performEditorAction(int action){sends++;return true;}
            @Override public boolean performContextMenuAction(int action){lastAction=action;return true;}
            @Override public boolean sendKeyEvent(KeyEvent key){cursor=key.getKeyCode();return true;}
        };
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        host.setContentView(view,new ViewGroup.LayoutParams(-1,-2));
        start();
        assertTrue(view.isShown());
        assertFalse(view.getKeepScreenOn());
    }
    private void start(){
        ime.onStartInput(info,false);
        ime.onStartInputView(info,false);
        idle(350);
    }
    @After public void close(){
        if(ime!=null)ime.onDestroy();
        ShadowAudioRecord.clearSource();
    }
    private static void idle(int ms){org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);}
    private View find(View v,String name){
        if(v.getContentDescription()!=null&&v.getContentDescription().toString().startsWith(name))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                if(g.getChildAt(i).getVisibility()!=View.VISIBLE)continue;
                View found=find(g.getChildAt(i),name);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private View button(String name){
        View b=find(view,name);
        assertNotNull("Missing "+name,b);
        return b;
    }
    private void tap(String name){
        View v=button(name);assertTrue(name,v.isEnabled());assertTrue(name,v.performClick());
    }
    private void layout(){
        view.measure(View.MeasureSpec.makeMeasureSpec(width*2,View.MeasureSpec.EXACTLY),0);
        view.layout(0,0,width*2,view.getMeasuredHeight());
    }
    private void shot(String name)throws Exception{
        idle(32);
        layout();
        Bitmap image=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));
        try(OutputStream out=Files.newOutputStream(SHOTS.resolve(name+".png"))){
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));
        }
        image.recycle();
    }
    @Test public void keyboard()throws Exception{
        for(int w:new int[]{360,393,432}){
            width=w;
            for(String language:new String[]{"en","fa"}){
                for(int theme:new int[]{1,2}){
                    store.prefs.edit().putString("typingActive",language).putInt("theme",theme).apply();
                    start();
                    String suffix=w+"-"+language+"-"+(theme==1?"light":"dark");
                    shot("type-"+suffix);
                    assertEquals(488,view.getHeight());
                    assertTrue(button("Speech,").getWidth()>=96);
                    assertTrue(button("Start dictation").getHeight()>=96);
                    tap("Open tools");
                    shot("tools-"+suffix);
                    assertEquals(488,view.getHeight());
                    assertNull(find(view,"Delete"));
                    assertEquals(4,view.getChildCount());
                    tap("Voice only");
                    shot("voice-"+suffix);
                    assertEquals(200,view.getHeight());
                    tap("Show typing keyboard");
                }
            }
        }
    }
    private static void waitFor(BooleanSupplier predicate)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        while(!predicate.getAsBoolean()){
            if(System.nanoTime()>end)fail("Timed out");
            Thread.sleep(20);
            idle(20);
        }
    }
    @Test public void dragTargets(){
        tap("Open tools");
        idle(32);
        View target=button("Emoji");
        for(int action:new int[]{DragEvent.ACTION_DRAG_STARTED,DragEvent.ACTION_DRAG_ENTERED,
                DragEvent.ACTION_DROP,DragEvent.ACTION_DRAG_ENDED}){
            DragEvent event=ReflectionHelpers.callStaticMethod(DragEvent.class,"obtain");
            ReflectionHelpers.setField(event,"mLocalState",Shortcut.THEME);
            ReflectionHelpers.setField(event,"mAction",action);
            assertTrue(target.dispatchDragEvent(event));
        }
        idle(32);
        assertEquals(Shortcut.THEME,Shortcut.pins(store.prefs.getString("pins","")).get(0));
        start();
        assertNotNull(button("Change keyboard theme"));
        assertNull(find(view,"Emoji"));
    }
    private long down;
    private void touch(View key,int action,float offset,int delay){
        idle(delay);
        long now=SystemClock.uptimeMillis();
        if(action==MotionEvent.ACTION_DOWN)down=now;
        MotionEvent event=MotionEvent.obtain(down,now,action,key.getWidth()/2f+offset,key.getHeight()/2f,0);
        try{key.dispatchTouchEvent(event);}finally{event.recycle();}
    }
    private void spaceTapCancelHold(String name){
        idle(32);
        View space=button(name);
        assertTrue(space.getContentDescription().toString().contains("hold for Android keyboard picker"));
        int timeout=ViewConfiguration.getLongPressTimeout()+50;
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        touch(space,MotionEvent.ACTION_UP,0,40);
        idle(100);
        assertEquals("existing ",field.toString());
        assertEquals(1,commits);
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        touch(space,MotionEvent.ACTION_CANCEL,0,40);
        idle(timeout);
        assertEquals(0,picker.requests);
        assertEquals(1,commits);
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        idle(timeout);
        assertEquals(1,picker.requests);
        assertNull(find(view,"Use English"));
        touch(space,MotionEvent.ACTION_MOVE,34,20);
        touch(space,MotionEvent.ACTION_UP,34,20);
        idle(100);
        assertEquals(1,picker.requests);
        assertEquals(0,cursor);
        assertEquals(1,commits);
        assertEquals("existing ",field.toString());
        assertFalse(view.getKeepScreenOn());
    }
    @Test public void typingSpace(){
        spaceTapCancelHold("Space •");
        View space=button("Space •");
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        touch(space,MotionEvent.ACTION_MOVE,60,40);
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT,cursor);
        touch(space,MotionEvent.ACTION_MOVE,0,40);
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT,cursor);
        touch(space,MotionEvent.ACTION_UP,0,ViewConfiguration.getLongPressTimeout()+50);
        idle(100);
        assertEquals(1,picker.requests);
        assertEquals(1,commits);
        assertTrue(button("Switch typing language").performLongClick());
        assertEquals(2,picker.requests);
    }
    @Test public void voiceSpace(){
        tap("Open tools");tap("Voice only");
        spaceTapCancelHold("Insert space");
        assertTrue(button("Show typing keyboard").performLongClick());
        assertEquals(2,picker.requests);
    }
    @Test public void hiddenBeforeSpaceHold()throws Exception{
        Clip clip=source("jfk.pcm");
        View space=button("Space •");
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        ime.onWindowHidden();
        touch(space,MotionEvent.ACTION_UP,0,ViewConfiguration.getLongPressTimeout()+50);
        idle(100);
        assertEquals(0,picker.requests);
        assertEquals(0,clip.reads);
        assertFalse(view.getKeepScreenOn());
        assertEquals(0,commits);
    }
    @Test public void tools()throws Exception{
        tap("Open tools");
        assertEquals(0,lastAction);
        assertTrue(button("Change keyboard theme").performAccessibilityAction(android.R.id.button1,null));
        assertEquals(Shortcut.THEME,Shortcut.pins(store.prefs.getString("pins","")).get(0));
        assertTrue(button("Text editing").performAccessibilityAction(android.R.id.button1,null));
        assertEquals(Shortcut.THEME,Shortcut.pins(store.prefs.getString("pins","")).get(2));
        tap("Close panel");
        tap("Text editing");
        shot("editing");
        tap("Move cursor right");assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT,cursor);
        for(String action:new String[]{"Select all","Copy","Cut","Paste into editor","Undo","Redo"}){
            lastAction=0;tap(action);assertTrue(action,lastAction!=0);
        }
        tap("Return to letters");
        lastAction=0;
        tap("Paste from clipboard");
        assertEquals(android.R.id.paste,lastAction);
        tap("Numbers and symbols");tap("Switch symbol page");
        tap("Return to letters");
        tap("Open tools");tap("Emoji");
        shot("emoji");
        tap("😀");assertEquals("existing😀",field.toString());
        tap("Delete");assertEquals("existing",field.toString());
        tap("Return to letters");
        assertTrue(button("Comma").performLongClick());
        tap("Return to letters");
        tap("Open tools");tap("Resize keyboard");tap("Decrease key height");tap("Finish resizing");
        layout();assertEquals(456,view.getHeight());
        tap("Open tools");tap("One-handed");assertTrue(view.getPaddingRight()>view.getPaddingLeft());
        tap("Open tools");tap("One-handed");assertTrue(view.getPaddingRight()<view.getPaddingLeft());
        tap("Open tools");tap("One-handed");assertEquals(view.getPaddingRight(),view.getPaddingLeft());
        tap("Change keyboard theme");assertEquals(1,store.prefs.getInt("theme",0));
        tap("Speech,");assertEquals("en",store.speechMode().id);
        tap("Speech,");assertEquals("fa",store.speechMode().id);
        tap("Speech,");assertTrue(store.speechMode().automatic());
        tap("Switch typing language");assertTrue(store.speechMode().automatic());
        tap("Open tools");tap("Layouts");tap("Use English");
        tap("Speech,");tap("Switch typing language");assertEquals("fa",store.speechMode().id);
        tap("Open tools");tap("Next language");assertEquals("en",store.speechMode().id);
        tap("Open tools");tap("Voice only");
        tap("Insert space");tap("Comma");tap("Full stop");tap("Delete");
        assertEquals("existing ,",field.toString());
        tap("Show typing keyboard");
        lastAction=0;
        info.inputType=0x81;
        start();
        assertFalse(button("Microphone disabled").isEnabled());
        assertFalse(button("Paste from clipboard").isEnabled());
        tap("Text editing");
        assertFalse(button("Copy").isEnabled());
        assertFalse(button("Cut").isEnabled());
        assertFalse(button("Paste into editor").isEnabled());
        assertEquals(0,lastAction);
        info.inputType=1;info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start();
        assertFalse(button("Microphone disabled").isEnabled());
        assertFalse(button("Paste from clipboard").isEnabled());
    }

    @Test public void interruptions()throws Exception{
        store.setMode(new SpeechMode(store.speech(),"en"));
        for(int i=0;i<13;i++){
            Clip clip=source("jfk.pcm");
            start();
            tap("Start dictation");
            assertTrue("active "+i,view.getKeepScreenOn());
            waitFor(()->clip.samples>=1280);
            AudioRecord device=clip.device;
            switch(i){
                case 0:tap("Cancel dictation");break;
                case 1:tap("Pause dictation");tap("Cancel dictation");break;
                case 2:ime.onWindowHidden();break;
                case 3:ime.onFinishInputView(true);break;
                case 4:ime.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);break;
                case 5:ime.onUpdateSelection(8,8,1,1,-1,-1);break;
                case 6:ime.onStartInput(info,true);break;
                case 7:store.prefs.edit().putBoolean("recognitionMic",true).apply();break;
                case 8:ime.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));idle(20);break;
                case 9:ime.onUnbindInput();break;
                case 10:
                    view.setVisibility(View.GONE);
                    idle(48);
                    view.setVisibility(View.VISIBLE);
                    break;
                case 11:
                    org.robolectric.shadows.ShadowKeyguardManager lock=org.robolectric.shadow.api.Shadow.extract(
                            ime.getSystemService(android.app.KeyguardManager.class));
                    lock.setKeyguardLocked(true);
                    idle(220);
                    lock.setKeyguardLocked(false);
                    break;
                case 12:
                    ReflectionHelpers.setField(ime,"mStartedInputConnection",new BaseInputConnection(view,true));
                    idle(220);
                    break;
            }
            assertFalse("cleanup "+i,view.getKeepScreenOn());
            int total=clip.reads;
            waitFor(()->device.getState()==AudioRecord.STATE_UNINITIALIZED);
            Thread.sleep(40);
            assertEquals("late audio "+i,total,clip.reads);
            assertEquals(0,commits);
            assertEquals("existing",field.toString());
        }
    }
    @Test public void cancelWhileFinishing()throws Exception{
        store.prefs.edit().putString("typingActive","fa").putInt("theme",2).putBoolean("voiceOnly",true).apply();
        store.setMode(new SpeechMode(store.speech(),"fa"));
        start();
        Clip clip=source("fa-sample.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=84800);
        shot("voice-listening-fa-dark");
        blockedSpace("Insert space");
        tap("Pause dictation");
        blockedSpace("Insert space");
        shot("voice-paused-fa-dark");
        tap("Accept dictation");
        tap("Cancel dictation");
        assertFalse(view.getKeepScreenOn());
        java.util.concurrent.ExecutorService worker=ReflectionHelpers.getField(ime,"worker");
        worker.submit(()->{}).get(20,TimeUnit.SECONDS);
        idle(500);
        assertEquals(0,commits);
        assertEquals("existing",field.toString());
    }

    private void blockedSpace(String name){
        View space=button(name);
        assertFalse(space.isEnabled());
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        touch(space,MotionEvent.ACTION_UP,0,ViewConfiguration.getLongPressTimeout()+50);
        idle(32);
        assertEquals(0,picker.requests);
        assertEquals(0,commits);
        assertEquals("existing",field.toString());
    }

    // System.nanoTime measures host wall time, separate from Robolectric's virtual clock.
    private long measure(String action,String next){
        View b=button(action);
        long start=System.nanoTime();
        b.performClick();
        long click=System.nanoTime();
        assertNotNull(button(next));
        layout();
        Bitmap frame=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(frame));
        long drawn=System.nanoTime();
        frame.recycle();
        System.out.printf(Locale.ROOT,"%s state %.3fms through synchronous draw %.3fms%n",action,
                (click-start)/1e6,(drawn-start)/1e6);
        return start;
    }
    @Test public void dictation()throws Exception{
        store.setMode(new SpeechMode(store.speech(),"en"));
        start();
        Clip clip=source("jfk.pcm");
        long cold=measure("Start dictation","Pause dictation");
        assertTrue(view.getKeepScreenOn());
        waitFor(()->clip.samples>=56000||!view.getKeepScreenOn());
        assertTrue("audio "+clip.samples+" "+org.robolectric.shadows.ShadowToast.getTextOfLatestToast(),clip.samples>=56000);
        shot("listening-en-light");
        System.out.printf(Locale.ROOT,"start to first test PCM %.3fms%n",(clip.firstSample-cold)/1e6);
        measure("Pause dictation","Resume dictation");
        assertFalse(view.getKeepScreenOn());
        int reads=clip.reads;
        AudioRecord device=clip.device;
        waitFor(()->device.getState()==AudioRecord.STATE_UNINITIALIZED);
        Thread.sleep(120);idle(120);
        assertEquals(reads,clip.reads);
        shot("paused-en-light");
        blockedSpace("Space •");
        // The test sandbox now has no pack at the original location. Warm resume
        // must use the live native session. The real fixture directory is untouched.
        Path pack=store.path(store.plan().routes.get("en")).toPath();
        Files.move(pack,pack.resolveSibling("temporarily-unavailable"));
        clip.firstSample=0;
        long warm=measure("Resume dictation","Pause dictation");
        waitFor(()->clip.samples>=112000);
        assertNotSame(device,clip.device);
        assertTrue(view.getKeepScreenOn());
        assertEquals("existing",field.toString());
        System.out.printf(Locale.ROOT,"resume to first test PCM %.3fms%n",(clip.firstSample-warm)/1e6);
        View accept=button("Accept dictation");
        measure("Accept dictation","Finishing");
        accept.performClick();
        assertFalse(view.getKeepScreenOn());
        waitFor(()->find(view,"Accept dictation")==null);
        assertEquals(1,commits);
        assertEquals(0,sends);
        assertTrue(field.toString(),field.toString().startsWith("existing ")&&field.toString().contains("country"));
    }
    @Test public void configuration()throws Exception{
        Clip clip=source("jfk.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>0);
        android.content.res.Configuration landscape=new android.content.res.Configuration(ime.getResources().getConfiguration());
        landscape.orientation=android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        ime.onConfigurationChanged(landscape);
        assertFalse(view.getKeepScreenOn());
        int reads=clip.reads;
        waitFor(()->clip.device.getState()==AudioRecord.STATE_UNINITIALIZED);
        assertEquals(reads,clip.reads);
        assertEquals(0,commits);
    }
    @Test public void microphoneError()throws Exception{
        ShadowAudioRecord.setSourceProvider(rec->new ShadowAudioRecord.AudioRecordSource(){
            @Override public int readInShortArray(short[] a,int start,int length,boolean wait){
                return AudioRecord.ERROR_INVALID_OPERATION;
            }
        });
        tap("Start dictation");
        waitFor(()->!view.getKeepScreenOn());
        assertEquals(0,commits);
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().toString().contains("read failed"));
        org.robolectric.shadows.ShadowApplication.getInstance().denyPermissions(android.Manifest.permission.RECORD_AUDIO);
        start();
        tap("Open settings to allow microphone");
        assertFalse(view.getKeepScreenOn());
        assertNull(find(view,"Pause dictation"));
    }

    @Test @Config(qualifiers="fa-rIR-ldrtl-w393dp-h850dp-xhdpi")
    public void rtl()throws Exception{
        width=393;
        store.prefs.edit().putString("typingActive","fa").putInt("theme",1).apply();
        store.setMode(new SpeechMode(store.speech(),"fa"));
        start();
        assertEquals(View.LAYOUT_DIRECTION_LTR,view.getLayoutDirection());
        assertEquals(View.LAYOUT_DIRECTION_RTL,ime.getResources().getConfiguration().getLayoutDirection());
        shot("rtl-fa");
        Clip clip=source("fa-sample.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=75200);
        shot("listening-fa-light");
        tap("Pause dictation");
        assertFalse(view.getKeepScreenOn());
        shot("paused-fa-light");
        tap("Cancel dictation");
        assertEquals("existing",field.toString());
        assertEquals(0,commits);
    }

    @Test @Config(qualifiers="w432dp-h900dp-xhdpi")
    public void rapidResume()throws Exception{
        width=432;
        store.prefs.edit().putInt("theme",2).apply();
        store.setMode(new SpeechMode(store.speech(),"en"));
        start();
        Clip clip=source("jfk.pcm");
        tap("Start dictation");
        // Non-aligned stops leave data in the production capture accumulator.
        for(int target:new int[]{7040,18560,32640}){
            waitFor(()->clip.samples>=target);
            AudioRecord previous=clip.device;
            tap("Pause dictation");
            tap("Resume dictation");
            waitFor(()->clip.device!=previous);
            assertEquals(AudioRecord.STATE_UNINITIALIZED,previous.getState());
        }
        waitFor(()->clip.samples>=42240);
        shot("listening-en-dark");
        tap("Pause dictation");
        shot("paused-en-dark");
        ime.onFinishInput();
        assertFalse(view.getKeepScreenOn());
        assertEquals(0,commits);
    }
}
