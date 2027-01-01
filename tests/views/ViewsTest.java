package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.Activity;
import android.content.*;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.AudioRecord;
import android.os.SystemClock;
import android.text.*;
import android.text.InputFilter;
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
    private WritingService writingService;
    @Before public void connectWritingService(){
        android.app.Application app=RuntimeEnvironment.getApplication();
        writingService=Robolectric.buildService(WritingService.class).create().get();
        Intent intent=new Intent(app,WritingService.class);
        Shadows.shadowOf(app).setComponentNameAndServiceForBindServiceForIntent(intent,
                intent.getComponent(),writingService.onBind(intent));
    }
    @After public void disconnectWritingService(){writingService.onDestroy();}
    // Robolectric 4.14 does not track requests to show Android's input-method picker.
    @Implements(InputMethodManager.class)
    public static class PickerShadow extends ShadowInputMethodManager {
        int requests;
        @Implementation protected void showInputMethodPicker(){requests++;}
    }
    @Implements(ClipboardManager.class)
    public static class CountingClipboard extends org.robolectric.shadows.ShadowClipboardManager {
        int reads;
        boolean descriptionUnavailable;
        @Implementation @Override protected ClipData getPrimaryClip(){reads++;return super.getPrimaryClip();}
        @Implementation @Override protected ClipDescription getPrimaryClipDescription(){
            return descriptionUnavailable?null:super.getPrimaryClipDescription();
        }
    }
    private PickerShadow picker;
    private KeyboardService ime;
    private ModelStore store;
    private EditorInfo info;
    private ViewGroup view;
    private Editable field=new SpannableStringBuilder("existing");
    private int commits, sends, lastAction, cursor, width=360;
    private static final Path ROOT=Paths.get(".deps/smoke");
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
    private Clip activeClip;
    private Clip source(String name)throws Exception{
        Clip clip=new Clip(name);
        activeClip=clip;
        ShadowAudioRecord.setSourceProvider(rec->{clip.device=rec;return clip;});
        return clip;
    }
    @Before public void open()throws Exception{
        org.robolectric.shadows.ShadowApplication.getInstance().grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        openWith(VoiceTypingService.class);
    }
    private void openWith(Class<? extends KeyboardService> component)throws Exception{
        ime=Robolectric.buildService(component).create().get();
        picker=org.robolectric.shadow.api.Shadow.extract(ime.getSystemService(Context.INPUT_METHOD_SERVICE));
        store=new ModelStore(ime);
        store.prefs.edit().putString("typingLayouts","en,fa").apply();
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
        if(name.startsWith("Tools page"))idle(500);
    }
    private void layout(){
        view.measure(View.MeasureSpec.makeMeasureSpec(width*2,View.MeasureSpec.EXACTLY),0);
        view.layout(0,0,width*2,view.getMeasuredHeight());
    }
    private void shot(String name)throws Exception{
        idle(32);
        layout();
        capture(view,name);
    }
    private void capture(View target,String name)throws IOException{
        Bitmap image=Bitmap.createBitmap(target.getWidth(),target.getHeight(),Bitmap.Config.ARGB_8888);
        try{
            target.draw(new Canvas(image));
            // Only host-generated fixtures can reach this optional, local, memory-only viewer.
            String pipe=System.getenv("TINYASR_QA_PIPE");
            if(pipe==null||pipe.isEmpty())return;
            Path fifo=Paths.get(pipe);
            int mode=(Integer)Files.getAttribute(fifo,"unix:mode",LinkOption.NOFOLLOW_LINKS);
            if((mode&0170000)!=0010000)throw new IOException("The QA viewer requires a named pipe");
            ByteArrayOutputStream png=new ByteArrayOutputStream();
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,png));
            try(DataOutputStream out=new DataOutputStream(Files.newOutputStream(fifo,
                    StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS))){
                out.writeUTF(name);
                out.writeInt(png.size());
                png.writeTo(out);
            }
        }finally{
            image.recycle();
        }
    }
    @Test public void keyboard()throws Exception{
        for(int w:new int[]{360,393,432}){
            width=w;
            for(String language:new String[]{"en","fa"}){
                for(int theme:new int[]{1,2}){
                    store.prefs.edit().putString("typingActive",language).putInt("theme",theme).apply();
                    start();
                    String suffix=w+"-"+language+"-"+(theme==1?"light":"dark");
                    shot("voice-"+suffix);
                    assertEquals(312,view.getHeight());
                    View bar=view.getChildAt(0);
                    tap("Show typing keyboard");
                    assertSame(bar,view.getChildAt(0));
                    shot("type-"+suffix);
                    assertTrue(button("Show voice pad").getWidth()>=96);
                    assertTrue(button("Space •").getWidth()>=198);
                    assertEquals(488,view.getHeight());
                    assertTrue(button("Speech,").getWidth()>=96);
                    assertTrue(button("Start dictation").getHeight()>=96);
                    tap("Open tools");
                    shot("tools-"+suffix);
                    assertEquals(488,view.getHeight());
                    assertNull(find(view,"Delete"));
                    assertEquals(2,view.getChildCount());
                    tap("Voice pad");
                    assertNotNull(button("Show typing keyboard"));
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
    private int revisions;
    private LinearLayout scene;
    // A real Android EditText, including its EditableInputConnection and composing spans.
    private void editor(boolean rtl){
        Activity screen=Robolectric.buildActivity(Activity.class).setup().get();
        scene=new LinearLayout(screen);
        scene.setOrientation(LinearLayout.VERTICAL);
        scene.setBackgroundColor(android.graphics.Color.WHITE);
        EditText input=new EditText(screen);
        input.setText(rtl?"متن قبلی":"existing");
        input.setTextDirection(rtl?View.TEXT_DIRECTION_RTL:View.TEXT_DIRECTION_LTR);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setSelection(input.length());
        input.setMinLines(2);
        input.setPadding(24,20,24,20);
        scene.addView(input,new LinearLayout.LayoutParams(-1,-2));
        ((ViewGroup)view.getParent()).removeView(view);
        scene.addView(view,new LinearLayout.LayoutParams(-1,-2));
        screen.setContentView(scene);
        connect(input);
    }
    private void connect(EditText input){
        input.requestFocus();
        field=input.getText();
        info=new EditorInfo();
        InputConnection base=input.onCreateInputConnection(info);
        InputConnection ic=new InputConnectionWrapper(base,false){
            @Override public boolean commitText(CharSequence value,int position){
                commits++;return super.commitText(value,position);
            }
            @Override public boolean performEditorAction(int action){sends++;return true;}
            @Override public boolean setComposingText(CharSequence value,int position){
                revisions++;return super.setComposingText(value,position);
            }
            @Override public boolean endBatchEdit(){
                boolean result=super.endBatchEdit();
                int cursor=Selection.getSelectionEnd(field);
                ime.onUpdateSelection(-1,-1,cursor,cursor,
                        BaseInputConnection.getComposingSpanStart(field),
                        BaseInputConnection.getComposingSpanEnd(field));
                return result;
            }
        };
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
    }
    private void editorShot(String name)throws Exception{
        idle(32);
        scene.measure(View.MeasureSpec.makeMeasureSpec(width*2,View.MeasureSpec.EXACTLY),0);
        scene.layout(0,0,width*2,scene.getMeasuredHeight());
        capture(scene,name);
    }
    private void swipeTools(int sign,boolean canceled){
        layout();
        long t=SystemClock.uptimeMillis();
        for(int i=0;i<4;i++){
            int action=i==0?0:i==3?(canceled?3:1):2;
            float x=view.getWidth()*(.5f+sign*(i-1.5f)*.2f);
            MotionEvent e=MotionEvent.obtain(t,t+i*30,action,x,155,0);
            assertTrue(view.dispatchTouchEvent(e));e.recycle();
        }
        idle(400);layout();
    }
    private ViewGroup firstToolRow(){
        ViewGroup viewport=(ViewGroup)((ViewGroup)view.getChildAt(1)).getChildAt(0);
        return (ViewGroup)((ViewGroup)viewport.getChildAt(0)).getChildAt(0);
    }
    private void exercisePages(boolean rtl)throws Exception{
        int next=rtl?1:-1;
        tap("Open tools");shot(rtl?"tools-rtl":"tools-first");
        ViewGroup first=firstToolRow();
        assertEquals(4,first.getChildCount());
        assertTrue((first.getChildAt(0).getLeft()>first.getChildAt(1).getLeft())==rtl);
        for(int i=0;i<4;i++){
            View tile=first.getChildAt(i);
            assertTrue(tile.getWidth()>=150&&tile.getHeight()>=140);
            assertTrue(Math.abs(first.getChildAt(0).getWidth()-tile.getWidth())<=1);
        }
        swipeTools(next,true);assertTrue(button("Tools page 1").isSelected());
        swipeTools(next,false);assertTrue(button("Tools page 2").isSelected());
        shot(rtl?"tools-rtl-second":"tools-second");
        assertNull(find(view,"Resize keyboard"));assertNotNull(button("One-handed"));
        swipeTools(next,false);assertTrue(button("Tools page 2").isSelected());
        swipeTools(-next,false);assertTrue(button("Tools page 1").isSelected());
        assertEquals(0,commits);assertEquals(0,sends);
    }
    @Test @Config(qualifiers="w300dp-h630dp-xhdpi")
    public void narrowTools()throws Exception{
        width=300;layout();tap("Open tools");shot("tools-narrow");
        assertEquals(3,firstToolRow().getChildCount());
        tap("Tools page 2");assertNotNull(button("Resize keyboard"));
    }
    @Test public void snappedTools()throws Exception{exercisePages(false);}
    @Test @Config(qualifiers="fa-rIR-ldrtl-w393dp-h850dp-xhdpi")
    public void snappedToolsRtl()throws Exception{exercisePages(true);}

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
        assertTrue(space.getContentDescription().toString().contains("swipe horizontally"));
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
        assertEquals(0,picker.requests);
        assertNull(find(view,"Use English"));
        touch(space,MotionEvent.ACTION_MOVE,34,20);
        touch(space,MotionEvent.ACTION_UP,34,20);
        idle(100);
        assertEquals(0,picker.requests);
        assertEquals(0,cursor);
        assertEquals(1,commits);
        assertEquals("existing ",field.toString());
        assertFalse(view.getKeepScreenOn());
    }
    @Test public void typingSpace(){
        tap("Show typing keyboard");
        spaceTapCancelHold("Space •");
        View space=button("Space •");
        touch(space,MotionEvent.ACTION_DOWN,0,0);
        touch(space,MotionEvent.ACTION_MOVE,60,40);
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT,cursor);
        touch(space,MotionEvent.ACTION_MOVE,0,40);
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT,cursor);
        touch(space,MotionEvent.ACTION_UP,0,ViewConfiguration.getLongPressTimeout()+50);
        idle(100);
        assertEquals(0,picker.requests);
        assertEquals(1,commits);
        assertTrue(button("Switch typing language").performLongClick());
        assertEquals(1,picker.requests);
    }
    @Test public void voiceSpace(){
        spaceTapCancelHold("Insert space");
        assertFalse(button("Show typing keyboard").isLongClickable());
        tap("Show typing keyboard");
        assertEquals(0,picker.requests);
        tap("Open tools");tap("Tools page 2");tap("Choose system keyboard");
        assertEquals(1,picker.requests);
    }
    @Test public void hiddenBeforeSpaceHold()throws Exception{
        tap("Show typing keyboard");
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
        tap("Clipboard");
        assertEquals(0,lastAction);
        shot("clipboard");
        assertNotNull(button("Enable recent history"));
        assertEquals(0,lastAction);
        tap("Close panel");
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
        tap("Open tools");tap("Tools page 2");tap("One-handed");assertTrue(view.getPaddingRight()>view.getPaddingLeft());
        tap("Open tools");tap("Tools page 2");tap("One-handed");assertTrue(view.getPaddingRight()<view.getPaddingLeft());
        tap("Open tools");tap("Tools page 2");tap("One-handed");assertEquals(view.getPaddingRight(),view.getPaddingLeft());
        tap("Change keyboard theme");tap("Light theme");tap("Finish theme");assertEquals(1,store.prefs.getInt("theme",0));
        tap("Speech,");assertEquals("en",store.speechMode().id);
        tap("Speech,");assertEquals("fa",store.speechMode().id);
        tap("Speech,");assertTrue(store.speechMode().automatic());
        tap("Switch typing language");assertTrue(store.speechMode().automatic());
        tap("Open tools");tap("Layouts");tap("Use English");
        tap("Speech,");tap("Switch typing language");assertEquals("fa",store.speechMode().id);
        tap("Open tools");tap("Tools page 2");tap("Next language");assertEquals("en",store.speechMode().id);
        tap("Open tools");tap("Voice pad");
        tap("Insert space");tap("Comma");tap("Full stop");tap("Delete");
        assertEquals("existing ,",field.toString());
        tap("Show typing keyboard");
        lastAction=0;
        info.inputType=0x81;
        start();
        assertFalse(button("Microphone disabled").isEnabled());
        assertFalse(button("Clipboard").isEnabled());
        for(int i=0;i<2;i++){
            tap("Open tools");
            assertFalse(find(view.getChildAt(1),"Clipboard").isEnabled());
            tap("Close panel");
        }
        tap("Text editing");
        assertFalse(button("Copy").isEnabled());
        assertFalse(button("Cut").isEnabled());
        assertFalse(button("Paste into editor").isEnabled());
        assertEquals(0,lastAction);
        info.inputType=1;info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start();
        assertFalse(button("Microphone disabled").isEnabled());
        assertFalse(button("Clipboard").isEnabled());
    }

    @Test public void interruptions()throws Exception{
        store.prefs.edit().putBoolean("liveTyping",false).apply();
        store.setMode(new SpeechMode(store.speech(),"en"));
        for(int i=0;i<13;i++){
            Clip clip=source("jfk.pcm");
            start();
            tap("Start dictation");
            assertTrue("active "+i,view.getKeepScreenOn());
            waitFor(()->clip.samples>=1280);
            AudioRecord device=clip.device;
            switch(i){
                case 0:assertTrue(button("Stop dictation").performLongClick());break;
                case 1:tap("Stop dictation");ime.onWindowHidden();break;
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
        store.prefs.edit().putBoolean("liveTyping",false).apply();
        store.prefs.edit().putString("typingActive","fa").putInt("theme",2).apply();
        store.setMode(new SpeechMode(store.speech(),"fa"));
        start();
        Clip clip=source("fa-sample.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=84800);
        shot("voice-listening-fa-dark");
        tap("Insert space");
        ime.onWindowHidden();
        assertFalse(view.getKeepScreenOn());
        java.util.concurrent.ExecutorService worker=ReflectionHelpers.getField(ime,"worker");
        worker.submit(()->{}).get(20,TimeUnit.SECONDS);
        idle(500);
        assertEquals(0,commits);
        assertEquals("existing",field.toString());
    }


    private long timed(String action,String next){
        idle(100);
        layout();
        View b=button(action);
        int[] root=new int[2],point=new int[2];
        view.getLocationInWindow(root);b.getLocationInWindow(point);
        int x=point[0]-root[0],y=point[1]-root[1],w=b.getWidth(),h=b.getHeight();
        // The voice pad may grow into the full keyboard on UP. Allocate outside the timing.
        Bitmap frame=Bitmap.createBitmap(view.getWidth(),Math.max(view.getHeight(),900),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(frame);
        view.draw(canvas);
        int[] before=new int[w*h],pressed=new int[w*h];
        frame.getPixels(before,0,w,x,y,w,h);
        long t=SystemClock.uptimeMillis();
        MotionEvent downEvent=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x+w/2f,y+h/2f,0);
        long start=System.nanoTime();
        assertTrue(view.dispatchTouchEvent(downEvent));
        long state=System.nanoTime();
        assertTrue(action,b.isPressed());
        view.draw(canvas);
        long paint=System.nanoTime();
        frame.getPixels(pressed,0,w,x,y,w,h);
        boolean changed=!Arrays.equals(before,pressed);
        assertTrue("No pressed pixels for "+action,changed);
        idle(40);
        assertTrue("Unexpected long hold on "+action+" "+(SystemClock.uptimeMillis()-t),
                SystemClock.uptimeMillis()-t<ViewConfiguration.getLongPressTimeout());
        MotionEvent upEvent=MotionEvent.obtain(t,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,x+w/2f,y+h/2f,0);
        long up=System.nanoTime();
        assertTrue(view.dispatchTouchEvent(upEvent));
        idle(0);
        long click=System.nanoTime();
        assertNotNull(button(next));
        layout();
        assertTrue(view.getHeight()<=frame.getHeight());
        view.draw(canvas);
        long drawn=System.nanoTime();
        downEvent.recycle();upEvent.recycle();frame.recycle();
        System.out.printf(Locale.ROOT,"touch %s %.3f %.3f %s %.3f %.3f%n",action,
                (state-start)/1e6,(paint-start)/1e6,changed,(click-up)/1e6,(drawn-up)/1e6);
        return up;
    }
    @Test public void touchResponse(){
        tap("Show typing keyboard");
        View tile=null;
        for(int i=0;i<7;i++){
            timed("q","q");assertEquals(i+1,commits);
            View key=button("q");
            String expected=store.speechMode().next().id;
            timed("Speech,","Speech,");
            assertSame(key,button("q"));
            assertEquals(expected,store.speechMode().id);
            timed("Open tools","Close panel");
            if(tile!=null)assertSame(tile,button("Resize keyboard"));
            tile=button("Resize keyboard");
            timed("Close panel","Open tools");
            assertSame(key,button("q"));
            timed("Switch typing language","ظ");
            timed("Switch typing language","Shift");
            assertSame(key,button("q"));
        }
    }

    @Test public void fastTyping(){
        tap("Show typing keyboard");
        layout();
        String sequence="quickqwertyquickqwerty";
        for(char c:sequence.toCharArray()){
            View key=button(String.valueOf(c));
            touch(key,MotionEvent.ACTION_DOWN,0,6);
            touch(key,MotionEvent.ACTION_UP,0,12);
        }
        idle(20);
        assertEquals("existing"+sequence,field.toString());
        assertEquals(sequence.length(),commits);
    }
    @Test public void finalCorrectionBeforeAction()throws Exception{
        List<String> events=new ArrayList<>();
        InputConnection original=ime.getCurrentInputConnection();
        InputConnection watched=new InputConnectionWrapper(original,false){
            @Override public boolean commitText(CharSequence value,int position){
                events.add(value.toString());
                return super.commitText(value,position);
            }
            @Override public boolean performEditorAction(int action){
                events.add("action "+action);
                return true;
            }
        };
        ReflectionHelpers.setField(ime,"mStartedInputConnection",watched);
        java.util.concurrent.CountDownLatch gate=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService worker=ReflectionHelpers.getField(ime,"worker");
        worker.submit(()->{gate.await();return null;});
        try{
            for(boolean enter:new boolean[]{false,true}){
                start();
                source("jfk.pcm");
                tap("Start dictation");
                LiveDictation take=ReflectionHelpers.getField(ime,"live");
                LiveDictation.Listener listener=ReflectionHelpers.getField(take,"listener");
                listener.partial(0,"en","rough draft");idle(20);
                View key=button("Enter or editor action");
                tap(enter?"Enter or editor action":"Stop dictation");
                if(enter)key.performClick();
                assertEquals(0,events.size());
                listener.partial(0,"en","late revision");
                listener.done("Final wording.",null,"");
                listener.done("duplicate",null,"");
                idle(20);
                assertEquals(enter?Arrays.asList(" Final wording.","action "+EditorInfo.IME_ACTION_SEND):
                        Collections.singletonList(" Final wording."),events);
                events.clear();
            }
            assertEquals("existing Final wording. Final wording.",field.toString());
        }finally{gate.countDown();}
    }
    private AutoCloseable holdDecode() {
        java.util.concurrent.CountDownLatch gate=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService worker=ReflectionHelpers.getField(ime,"worker");
        worker.submit(()->{gate.await();return null;});
        return ()->{ime.onWindowHidden();gate.countDown();};
    }
    private LiveDictation.Listener updates() {
        LiveDictation take=ReflectionHelpers.getField(ime,"live");
        return ReflectionHelpers.getField(take,"listener");
    }

    @Test public void keysAfterFinalCommitAndTimeout()throws Exception{
        editor(false);
        info.imeOptions=EditorInfo.IME_ACTION_SEND;
        start();tap("Show typing keyboard");
        try(AutoCloseable unused=holdDecode()){
            source("jfk.pcm");tap("Start dictation");
            LiveDictation.Listener events=updates();
            events.partial(0,"en","Draft");idle(40);
            assertEquals("existing Draft",field.toString());
            tap("q");tap("Space •");tap("Period");tap("Delete");
            tap("Enter or editor action");tap("Enter or editor action");
            assertEquals("existing Draft",field.toString());
            assertEquals(0,sends);assertEquals(0,commits);
            events.segment(0,"en","Final",0);
            events.done("",null,"");events.done("duplicate",null,"");
            idle(60);
            assertEquals("existing Finalq ",field.toString());
            assertEquals(1,sends);
            assertEquals(-1,BaseInputConnection.getComposingSpanStart(field));

            source("jfk.pcm");tap("Start dictation");
            events=updates();
            events.partial(0,"en","reliable");idle(40);
            tap("Period");
            idle(5000);
            assertEquals("existing Finalq reliable.",field.toString());
            assertNull(ReflectionHelpers.getField(ime,"live"));
            events.done("late completion",null,"");idle(80);
            assertEquals("existing Finalq reliable.",field.toString());
        }
    }

    @Test public void rollingCompositionAndEditorRejection()throws Exception{
        editor(false);
        start();
        try(AutoCloseable unused=holdDecode()){
            source("jfk.pcm");tap("Start dictation");
            LiveDictation.Listener events=updates();
            String prefix="existing";
            for(int part=0;part<25;part++){
                String lang=part%2==0?"en":"fa";
                String segment=part%2==0?"stable chunk "+part+".":"بخش پایدار "+part+"،";
                events.partial(part,lang,"transient draft");idle(25);
                assertEquals(prefix.length(),BaseInputConnection.getComposingSpanStart(field));
                assertTrue(field.length()-prefix.length()<30);
                events.segment(part,lang,segment,0);idle(25);
                prefix+=" "+segment;
                assertEquals(prefix,field.toString());
                assertEquals(-1,BaseInputConnection.getComposingSpanStart(field));
                events.partial(part,lang,"late");idle(25);
                assertEquals(prefix,field.toString());
            }

            // The receiving app accepts commitText but truncates the characters.
            field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(field.length()+2)});
            tap("Full stop");
            events.segment(25,"en","Too much",0);
            idle(80);
            assertEquals(prefix+" T",field.toString());
            assertNull(ReflectionHelpers.getField(ime,"live"));
            assertEquals(0,sends);
            assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("editor"));

            field.setFilters(new InputFilter[0]);
            source("jfk.pcm");tap("Start dictation");
            events=updates();
            tap("Full stop");
            info.fieldId++;
            start();
            events.segment(0,"en","Stale",0);events.done("",null,"");idle(60);
            assertEquals(prefix+" T",field.toString());
        }
    }

    @Test public void legacyAcronymPreferenceDoesNotAlterSpeech()throws Exception{
        editor(false);
        store.setMode(new SpeechMode(store.speech(),"auto"));
        try(AutoCloseable unused=holdDecode()){
            for(boolean inline:new boolean[]{false,true}){
                for(boolean enabled:new boolean[]{false,true}){
                    field.replace(0,field.length(),"existing");
                    Selection.setSelection(field,field.length());
                    store.prefs.edit().putBoolean("liveTyping",inline).putBoolean("persianSpeechAcronyms",enabled).apply();
                    start();source("jfk.pcm");tap("Start dictation");
                    LiveDictation.Listener events=updates();
                    String alias="یوآی را عوض کن";
                    String expected="existing "+alias;
                    if(inline){
                        events.segment(0,"en",alias,0);idle(30);
                        assertEquals(expected,field.toString());
                    }else{
                        events.partial(0,"fa",alias);idle(30);
                        assertEquals("existing",field.toString());
                    }
                    tap("Stop dictation");
                    events.done(inline?"":alias,null,"");idle(30);
                    assertEquals(expected,field.toString());
                    assertEquals(0,sends);
                }
            }
        }
    }

    @Test public void continuousNativeReplayBeyondTwoMinutes()throws Exception{
        rollingNativeReplay(false);
    }

    @Test public void termuxNativeReplayBeyondTwoMinutes()throws Exception{
        rollingNativeReplay(true);
    }

    private void rollingNativeReplay(boolean termux)throws Exception{
        boolean bilingual=Files.exists(ROOT.resolve("163.pcm"));
        store.setMode(new SpeechMode(store.speech(),bilingual?"auto":"en"));
        Pty pty=null;
        if(termux){
            store.prefs.edit().putBoolean(TermuxInput.PREFERENCE,true).apply();
            pty=terminal(InputType.TYPE_NULL);
        }else{
            editor(false);
            start();
        }
        ShortBuffer sample=ByteBuffer.wrap(Files.readAllBytes(ROOT.resolve(bilingual?"163.pcm":"jfk.pcm")))
                .order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        final int speech=sample.limit();
        final int cycle=speech+(bilingual?0:24000);
        final int rounds=(130*16000+cycle-1)/cycle;
        final int output=termux?126*16000:rounds*cycle+18*16000;
        java.util.concurrent.atomic.AtomicInteger frames=new java.util.concurrent.atomic.AtomicInteger();
        Set<AudioRecord> recorders=Collections.synchronizedSet(
                Collections.newSetFromMap(new IdentityHashMap<>()));

        java.util.concurrent.atomic.AtomicBoolean dead=new java.util.concurrent.atomic.AtomicBoolean();
        ShadowAudioRecord.setSourceProvider(rec->{
            recorders.add(rec);
            return new ShadowAudioRecord.AudioRecordSource(){
                public int readInShortArray(short[] dst,int offset,int size,boolean blocking){
                    if(frames.get()>48000&&dead.compareAndSet(false,true))return AudioRecord.ERROR_DEAD_OBJECT;
                    int first=frames.getAndAdd(size);
                    for(int i=0;i<size;i++){
                        int frame=first+i, within=frame%cycle;
                        dst[offset+i]=frame<rounds*cycle&&within<speech?sample.get(within):0;
                    }
                    // Let native verification/load catch up during the first real-time seconds.
                    boolean spoken=first<rounds*cycle&&first%cycle<speech;
                    long nanosPerSample=first<56000?62500L:spoken?46000L:10500L;
                    try{Thread.sleep(Math.max(1,size*nanosPerSample/1000000));}
                    catch(InterruptedException stopped){Thread.currentThread().interrupt();return 0;}
                    return size;
                }
            };
        });
        tap("Start dictation");
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(170);
        int longest=0;
        while(frames.get()<output&&System.nanoTime()<until){
            Thread.sleep(20);idle(20);
            LiveDictation active=ReflectionHelpers.getField(ime,"live");
            String status="Recorder at "+frames.get()+"/"+output+" samples. "+
                    org.robolectric.shadows.ShadowToast.getTextOfLatestToast();
            assertNotNull(status,active);
            assertEquals(status,DictationState.Phase.LISTENING,active.state.phase());
            if(pty!=null)pty.check();
            else{
                int pending=BaseInputConnection.getComposingSpanStart(field);
                if(pending>=0)longest=Math.max(longest,field.length()-pending);
            }
        }
        assertTrue("Timed out at "+frames.get()+"/"+output+" replay samples",frames.get()>=output);
        assertTrue(view.getKeepScreenOn());
        assertEquals(2,recorders.size());
        LiveDictation take=ReflectionHelpers.getField(ime,"live");
        RollingPcm ring=ReflectionHelpers.getField(take,"pcm");
        assertTrue("The PCM ring wrapped repeatedly",ring.wraps()>=4);
        assertTrue("PCM stayed bounded",ring.highWater()<=LanguageRouter.MAX_ROLL
                +2*LanguageRouter.WINDOW+LanguageRouter.HOP+6*AudioPipeline.OUT);
        if(pty!=null){
            tap("Stop dictation");
            waitFor(()->find(view,"Insert one line")!=null);
            String line=review().line();
            assertTrue("Reviewed chunks preserve both languages",bilingual
                    ? line.split("framework",-1).length>=4&&line.matches("(?s).*[آ-ی].*")
                    : line.split("my fellow",-1).length>=8);
            pty.check();
            View confirm=button("Insert one line");
            confirm.performClick();
            confirm.performClick();
            pty.check(line);
            return;
        }
        assertTrue("Composing text stays bounded",longest>0&&longest<420);
        assertTrue("Stable chunks committed while listening",commits>=8);
        String text=field.toString();
        assertTrue("Original text and native recognition retained",text.startsWith("existing "));
        assertTrue("Repeated language content was preserved",bilingual
                ? text.split("framework",-1).length>=4&&text.matches("(?s).*[آ-ی].*")
                : text.split("my fellow",-1).length>=8);
        tap("Full stop");
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertTrue(field.toString().endsWith("."));
        assertEquals(-1,BaseInputConnection.getComposingSpanStart(field));
        assertEquals(0,sends);
    }

    @Test public void enterAfterFinal()throws Exception{
        store.setMode(new SpeechMode(store.speech(),"en"));
        for(boolean newline:new boolean[]{false,true}){
            info.imeOptions=newline?EditorInfo.IME_ACTION_NONE:EditorInfo.IME_ACTION_SEND;
            start();
            layout();
            assertTrue(button("Enter or editor action").getLeft()>button("Show typing keyboard").getLeft());
            Clip clip=source("jfk.pcm");
            int before=commits;
            tap("Start dictation");
            waitFor(()->clip.samples>=56000);
            View enter=button("Enter or editor action");
            enter.performClick();
            int reads=clip.reads;
            enter.performClick();
            assertFalse(view.getKeepScreenOn());
            assertEquals(newline?1:0,sends);
            waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
            assertEquals(reads,clip.reads);
            assertEquals(1,sends);
            assertEquals(before+(newline?2:1),commits);
            assertEquals(newline,field.toString().endsWith("\n"));
            assertEquals(newline?2:1,field.toString().split("my fellow",-1).length-1);
        }
    }
    @Test public void enterInterrupted()throws Exception{
        Clip clip=source("jfk.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=1280);
        tap("Enter or editor action");
        info.fieldId++;
        start();
        waitFor(()->clip.device.getState()==AudioRecord.STATE_UNINITIALIZED);
        idle(250);
        assertEquals(0,sends);
        assertEquals(0,commits);
        tap("Enter or editor action");
        assertEquals(1,sends);
    }
    @Test public void dictation()throws Exception{
        editor(false);
        store.prefs.edit().putBoolean("keyBorders",true).apply();
        store.setMode(new SpeechMode(store.speech(),"en"));
        start();
        Clip clip=source("jfk.pcm");
        long cold=timed("Start dictation","Stop dictation");
        assertTrue(view.getKeepScreenOn());
        waitFor(()->clip.samples>=56000||!view.getKeepScreenOn());
        assertTrue("audio "+clip.samples+" "+org.robolectric.shadows.ShadowToast.getTextOfLatestToast(),clip.samples>=56000);
        assertNull(find(view,"Cancel dictation"));
        assertEquals(0,commits);
        assertTrue("inline revisions "+revisions,revisions>=2);
        assertEquals(8,BaseInputConnection.getComposingSpanStart((Spannable)field));
        shot("voice-live-en-light");
        shot("listening-en-light");
        editorShot("live-en");
        System.out.printf(Locale.ROOT,"start to first test PCM %.3fms%n",(clip.firstSample-cold)/1e6);
        assertNull(find(view,"Pause dictation"));
        assertNull(find(view,"Accept dictation"));
        waitFor(()->clip.samples>=112000);
        assertTrue(view.getKeepScreenOn());
        assertTrue(field.toString().startsWith("existing And"));
        View stop=button("Stop dictation");
        timed("Stop dictation","Finishing dictation");
        int reads=clip.reads;
        stop.performClick();
        assertFalse(view.getKeepScreenOn());
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertEquals(AudioRecord.STATE_UNINITIALIZED,clip.device.getState());
        assertEquals(reads,clip.reads);
        assertEquals(1,commits);
        assertEquals(0,sends);
        assertEquals(-1,BaseInputConnection.getComposingSpanStart((Spannable)field));
        assertTrue(button("Insert space").isEnabled());
        assertEquals(0,picker.requests);
        assertEquals(1,field.toString().split("my fellow",-1).length-1);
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
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertFalse(view.getKeepScreenOn());
        assertEquals(0,commits);
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("read failed"));
        org.robolectric.shadows.ShadowApplication.getInstance().denyPermissions(android.Manifest.permission.RECORD_AUDIO);
        start();
        tap("Open settings to allow microphone");
        Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class,intent).setup().get();
        assertEquals("Voice typing",settings.getTitle().toString());
        assertNotNull(settings.getWindow().getDecorView().findViewWithTag("Allow microphone"));
        assertFalse(view.getKeepScreenOn());
        assertNull(find(view,"Pause dictation"));
    }

    @Test public void missingFilesOpenLanguages()throws Exception{
        Clip clip=source("jfk.pcm");
        store.selectSpeech(Collections.singletonList("de"));
        start();
        tap("Open speech downloads in settings");
        Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class,intent).setup().get();
        assertEquals("Languages",settings.getTitle().toString());
        settingsTap(settings,"Manage model files");
        assertEquals("Model files",settings.getTitle().toString());
        settingsFrame(settings,"settings-missing-files");
        assertFalse(store.ready(store.plan()));
        assertNull(clip.device);
        assertFalse(view.getKeepScreenOn());
    }

    @Test @Config(qualifiers="fa-rIR-ldrtl-w393dp-h850dp-xhdpi")
    public void rtl()throws Exception{
        width=393;editor(true);
        store.prefs.edit().putBoolean("keyBorders",true).apply();
        store.prefs.edit().putString("typingActive","fa").putInt("theme",1).apply();
        store.setMode(new SpeechMode(store.speech(),"fa"));
        start();
        assertEquals(View.LAYOUT_DIRECTION_LTR,view.getLayoutDirection());
        assertEquals(View.LAYOUT_DIRECTION_RTL,ime.getResources().getConfiguration().getLayoutDirection());
        tap("Show typing keyboard");
        shot("rtl-fa");
        Clip clip=source("fa-sample.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=75200);
        waitFor(()->revisions>=2);
        shot("listening-fa-light");
        editorShot("live-fa");
        tap("Stop dictation");
        assertFalse(view.getKeepScreenOn());
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertTrue(field.toString(),field.toString().startsWith("متن قبلی این"));
        assertEquals(1,commits);
        assertEquals(0,sends);
    }

    @Test @Config(qualifiers="w432dp-h900dp-xhdpi")
    public void rapidRestart()throws Exception{
        width=432;
        store.prefs.edit().putInt("theme",2).apply();
        store.setMode(new SpeechMode(store.speech(),"en"));
        start();
        Clip first=source("jfk.pcm");
        tap("Open tools");
        tap("Start dictation");
        waitFor(()->first.samples>=112000);
        shot("listening-en-dark");
        NativeSpeech.Model weights=ReflectionHelpers.getField(ime,"weights");
        long handle=ReflectionHelpers.getField(weights,"weights");
        assertTrue(handle!=0);
        tap("Stop dictation");
        int reads=first.reads;
        Clip second=source("jfk.pcm");
        long warm=System.nanoTime();
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        tap("Start dictation");
        View restarted=button("Stop dictation");
        assertTrue(view.getKeepScreenOn());
        waitFor(()->second.samples>=640);
        assertEquals(AudioRecord.STATE_UNINITIALIZED,first.device.getState());
        assertNotSame(first.device,second.device);
        System.out.printf(Locale.ROOT,"restart to first test PCM %.3fms%n",(second.firstSample-warm)/1e6);
        waitFor(()->second.samples>=112000);
        assertEquals(1,commits);
        assertSame(restarted,button("Stop dictation"));
        assertEquals(reads,first.reads);
        assertEquals(handle,(long)ReflectionHelpers.getField(weights,"weights"));
        tap("Stop dictation");
        int last=second.reads;
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertEquals(last,second.reads);
        assertEquals(2,commits);
        assertEquals(0,sends);
        assertEquals(2,field.toString().split("my fellow",-1).length-1);
        assertEquals(-1,BaseInputConnection.getComposingSpanStart(field));
        assertEquals(handle,(long)ReflectionHelpers.getField(weights,"weights"));
        idle(31000);
        java.util.concurrent.ExecutorService worker=ReflectionHelpers.getField(ime,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        assertEquals(0L,(long)ReflectionHelpers.getField(weights,"weights"));
    }
    @Test public void immediateStopAndPrivateRestart()throws Exception{
        Clip clip=source("jfk.pcm");
        tap("Start dictation");
        tap("Stop dictation");
        assertFalse(view.getKeepScreenOn());
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        tap("Start dictation");
        waitFor(()->clip.samples>0);
        info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        start();
        int reads=clip.reads;
        waitFor(()->clip.device.getState()==AudioRecord.STATE_UNINITIALIZED);
        idle(300);
        assertEquals(reads,clip.reads);
        assertNull(ReflectionHelpers.getField(ime,"live"));
        assertEquals("existing",field.toString());
        assertEquals(0,commits);
    }
    private Switch option(View v,String label){
        if(v instanceof Switch&&label.contentEquals(((Switch)v).getText()))return (Switch)v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                Switch s=option(g.getChildAt(i),label);
                if(s!=null)return s;
            }
        }
        return null;
    }
    private void settingsTap(SettingsActivity page,String title){
        View row=page.getWindow().getDecorView().findViewWithTag(title);
        assertNotNull(title,row);
        assertTrue(title,row.isShown()&&row.performClick());
        idle(32);
    }
    private Switch setting(String label){
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,label.equals("Key borders")?"Theme":"Voice typing");
        Switch control=option(page.getWindow().getDecorView(),label);
        assertNotNull(label,control);
        return control;
    }
    @Test public void deferredFromSettings()throws Exception{
        timed("Keyboard settings","Open tools");
        Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(),intent.getComponent().getClassName());
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class,intent).setup().get();
        settingsTap(settings,"Voice typing");
        Switch live=option(settings.getWindow().getDecorView(),"Live typing");
        assertTrue(live.isChecked());
        live.performClick();
        assertFalse(setting("Live typing").isChecked());
        editor(false);
        store.setMode(new SpeechMode(store.speech(),"en"));
        start();
        Clip clip=source("jfk.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=56000);
        assertTrue(button("Stop dictation").isLongClickable());
        assertEquals(0,revisions);
        assertEquals("existing",field.toString());
        tap("Stop dictation");
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertTrue(field.toString().startsWith("existing And"));
        assertEquals(1,commits);assertEquals(0,sends);
    }
    @Test public void ownership(){
        InputConnection ic=ime.getCurrentInputConnection();
        field.append(" suffix");
        Selection.setSelection(field,8);
        EditorDraft d=EditorDraft.begin(ic,"en",()->true);
        assertTrue(d.update("want",false));
        assertTrue(d.update("won",false));
        assertTrue(d.update("one",false));
        assertEquals("existing one suffix",field.toString());
        assertTrue(d.update("one.",true));
        assertFalse(d.update("again",true));
        assertEquals("existing one. suffix",field.toString());
        assertEquals(1,commits);
        Selection.setSelection(field,1,3);
        assertNull(EditorDraft.begin(ic,"en",()->true));
        Selection.setSelection(field,8);
        d=EditorDraft.begin(ic,"fa",()->true);
        assertTrue(d.update("سلام",false));
        field.replace(9,13,"کارب");
        String user=field.toString();
        assertFalse(d.update("سلام دوست",true));
        assertEquals(user,field.toString());
        d.release();
        Selection.setSelection(field,8);
        d=EditorDraft.begin(ic,"en",()->true);
        assertTrue(d.update("two",false));
        ic.finishComposingText();
        user=field.toString();
        assertFalse(d.update("three",true));
        assertEquals(user,field.toString());
        assertEquals(1,commits);
        assertEquals(0,sends);
    }
    @Test public void interruptedLiveEditor()throws Exception{
        editor(false);
        store.setMode(new SpeechMode(store.speech(),"en"));
        for(int i=0;i<5;i++){
            start();
            Clip clip=source("jfk.pcm");
            int count=revisions;
            tap("Start dictation");
            waitFor(()->revisions>count);

            tap("Show typing keyboard");
            int n=field.length();
            InputConnection original=ime.getCurrentInputConnection();
            switch(i){
                case 0:
                    field.replace(n-1,n,"!");
                    tap("Stop dictation");
                    break;
                case 1:
                    Selection.setSelection(field,0);
                    ime.onUpdateSelection(n,n,0,0,BaseInputConnection.getComposingSpanStart(field),n);
                    break;
                case 2:
                    ReflectionHelpers.setField(ime,"mStartedInputConnection",new BaseInputConnection(view,true));
                    idle(250);break;
                case 3:
                    ime.onWindowHidden();break;
                default:
                    info.imeOptions|=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
                    idle(250);break;
            }
            String after=field.toString();
            waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
            int reads=clip.reads;
            waitFor(()->clip.device.getState()==AudioRecord.STATE_UNINITIALIZED);
            assertFalse(view.getKeepScreenOn());
            idle(100);
            assertEquals(reads,clip.reads);assertEquals(after,field.toString());
            assertEquals(0,commits);assertEquals(0,sends);
            info.imeOptions=EditorInfo.IME_ACTION_SEND;
            ReflectionHelpers.setField(ime,"mStartedInputConnection",original);
            original.finishComposingText();
            Selection.setSelection(field,field.length());
        }
    }
    @Test public void multilingualLive()throws Exception{
        editor(false);
        start();
        assertTrue(store.speechMode().automatic());
        Clip clip=source("163.pcm");
        tap("Start dictation");
        waitFor(()->clip.samples>=48000);
        waitFor(()->clip.samples>=128000);
        assertTrue(store.speechMode().automatic());
        waitFor(()->clip.samples>=clip.pcm.limit());
        assertTrue(revisions>1);
        tap("Stop dictation");
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertTrue(commits>=1);assertEquals(0,sends);
        String value=field.toString();
        assertTrue(value,value.startsWith("existing ")&&value.contains("framework")&&value.matches(".*[آ-ی].*"));
    }
    @Test public void blueThemeFollowsApprovedLayout()throws Exception {
        editor(false);
        start();
        tap("Open tools");tap("Change keyboard theme");tap("Blue theme");tap("Finish theme");
        assertEquals(BlueKeyboardTheme.ID,store.prefs.getInt("theme",0));
        assertFalse(store.prefs.getBoolean("keyBorders",false));
        layout();
        View back=button("Delete"), enter=button("Enter or editor action");
        assertEquals(enter.getLeft(),back.getLeft(),1);
        assertEquals(enter.getWidth(),back.getWidth(),1);
        assertTrue(button("Speech,").getWidth()<=140);
        assertTrue(button("Speech,").getContentDescription().toString().contains("English"));
        assertTrue(button("Voice Compose").isEnabled());
        assertTrue(button("Insert space").getWidth()>button("Show typing keyboard").getWidth()*2);
        shot("blue-voice");

        store.prefs.edit().putBoolean("keyBorders",true).apply();
        tap("Show typing keyboard");
        store.prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        tap("Space •");tap("h");tap("e");tap("l");
        waitFor(()->find(view,"Complete word help")!=null);
        shot("blue-qwerty");
        assertEquals("existing hel",field.toString());
        tap("Show voice pad");
        Clip clip=source("jfk.pcm");tap("Start dictation");
        waitFor(()->clip.samples>=52000);
        shot("blue-listening");
        tap("Stop dictation");
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        assertEquals(0,sends);

        layout();
        int wider=button("Insert space").getWidth();
        store.prefs.edit().putBoolean(NumberPad.SHORTCUT,false).putBoolean("quickSwitch",false).apply();
        layout();
        assertNull(find(view,"Show number pad"));
        assertNull(find(view,"Show typing keyboard"));
        assertTrue(button("Insert space").getWidth()>wider);
        store.prefs.edit().putBoolean("mirrorVoice",true).apply();
        layout();
        assertEquals(button("Enter or editor action").getLeft(),button("Delete").getLeft(),1);
        assertTrue(button("Full stop").getLeft()>button("Enter or editor action").getLeft());

        info.inputType=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        start();
        assertNull(find(view,"Voice Compose"));
        assertNull(find(view,"Switch speech language"));
        assertTrue(button("1").isEnabled());
        store.prefs.edit().putInt("theme",2).apply();
        assertTrue(store.prefs.getBoolean("keyBorders",false));
        assertTrue(button("1").isEnabled());
    }
    @Test public void keyBorders()throws Exception{
        Switch borders=setting("Key borders");
        assertFalse(borders.isChecked());
        borders.performClick();
        assertTrue(setting("Key borders").isChecked());
        for(int theme:new int[]{1,2}){
            for(String language:new String[]{"en","fa"}){
                store.prefs.edit().putInt("theme",theme).putString("typingActive",language).apply();
                start();
                String suffix=language+(theme==1?"-light":"-dark");
                tap("Show typing keyboard");
                shot("borders-"+suffix);
                assertEquals(488,view.getHeight());
                tap("Open tools");tap("Voice pad");
                shot("voice-borders-"+suffix);
                assertEquals(312,view.getHeight());
                tap("Show typing keyboard");
            }
        }
        tap("Open tools");tap("Change keyboard theme");shot("theme-panel");tap("Key borders · On");
        tap("Finish theme");
        assertFalse(setting("Key borders").isChecked());
        shot("plain-fa-dark");
    }
    private EditText testField(View view){
        if(view instanceof EditText&&"Try your keyboard".contentEquals(((EditText)view).getHint()))
            return (EditText)view;
        if(view instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)view;
            for(int i=0;i<parent.getChildCount();i++){
                EditText input=testField(parent.getChildAt(i));
                if(input!=null)return input;
            }
        }
        return null;
    }
    @Test public void liveSettingsPreview()throws Exception{
        Clip clip=source("jfk.pcm");
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,"Preferences");
        View root=page.getWindow().getDecorView();
        KeyboardPreview preview=ReflectionHelpers.getField(page,"example");
        assertEquals(6,preview.getChildCount());
        assertEquals(5,((ViewGroup)preview.getChildAt(4)).getChildCount());
        option(root,"Number row").performClick();
        assertEquals(7,preview.getChildCount());
        option(root,"Number pad shortcut").performClick();
        assertEquals(4,((ViewGroup)preview.getChildAt(5)).getChildCount());
        store.prefs.edit().putString("typingActive","fa").putInt("height",56).apply();
        assertEquals(11,((ViewGroup)preview.getChildAt(1)).getChildCount());
        assertTrue(preview.getContentDescription().toString().contains("56 dp"));
        settingsFrame(page,"preview-preferences-fa");
        page.onBackPressed();settingsTap(page,"Theme");
        preview=ReflectionHelpers.getField(page,"example");
        option(page.getWindow().getDecorView(),"Key borders").performClick();
        store.prefs.edit().putInt("theme",2).apply();
        assertTrue(preview.getContentDescription().toString().contains("dark"));
        assertTrue(preview.getContentDescription().toString().contains("borders on"));
        assertNull(testField(preview));
        for(int i=0;i<preview.getChildCount();i++){
            ViewGroup row=(ViewGroup)preview.getChildAt(i);
            for(int j=0;j<row.getChildCount();j++)assertFalse(row.getChildAt(j).isClickable());
        }
        assertNull(clip.device);assertEquals(0,commits);
    }
    @Test public void dedicatedKeyboardTestUsesActualIme()throws Exception {
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,"Try your keyboard");
        View root=page.getWindow().getDecorView();
        EditText fieldView=root.findViewWithTag("Try your keyboard input");
        assertNotNull(fieldView);
        assertFalse(fieldView.isSaveEnabled());
        assertEquals(SettingsActivity.KEYBOARD_TEST_EDITOR,fieldView.getPrivateImeOptions());
        assertTrue(fieldView.performClick()||fieldView.requestFocus());
        connect(fieldView);
        info.packageName=ime.getPackageName();
        store.prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        start();tap("Show typing keyboard");
        for(char ch:"hello world ".toCharArray())tap(ch==' '?"Space •":String.valueOf(ch));
        assertEquals("hello world ",fieldView.getText().toString());
        assertFalse(store.prefs.contains(PersonalWords.DATA));
        tap("h");tap("e");tap("l");
        waitFor(()->find(view,"Complete word help")!=null);
        tap("Complete word help");
        assertEquals("hello world help",fieldView.getText().toString());
        View clear=root.findViewWithTag("Clear");
        assertNotNull(clear);assertTrue(clear.performClick());
        assertEquals(0,fieldView.length());
        page.onBackPressed();settingsTap(page,"Try your keyboard");
        assertEquals(0,((EditText)page.getWindow().getDecorView()
                .findViewWithTag("Try your keyboard input")).length());
    }

    @Test public void launcherIconRendersAtHomeScreenSizes()throws Exception {
        int id=ime.getResources().getIdentifier("launcher","mipmap",ime.getPackageName());
        assertTrue(id!=0);
        android.graphics.drawable.Drawable loaded=ime.getDrawable(id);
        assertTrue(loaded instanceof android.graphics.drawable.AdaptiveIconDrawable);
        android.graphics.drawable.AdaptiveIconDrawable icon=(android.graphics.drawable.AdaptiveIconDrawable)loaded;
        assertNotNull(icon.getMonochrome());
        for(int size:new int[]{40,48,72}){
            Bitmap image=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
            try{
                icon.setBounds(0,0,size,size);
                icon.draw(new Canvas(image));
                int white=0,blue=0;
                for(int y=0;y<size;y++)for(int x=0;x<size;x++){
                    int value=image.getPixel(x,y);
                    if(value==android.graphics.Color.WHITE)white++;
                    if(value==0xff1385df)blue++;
                }
                assertTrue("Recognizable mark at "+size,white>size*size/8);
                assertTrue("Visible blue surround at "+size,blue>size*size/4);
            }finally{image.recycle();}
        }
    }

    @Test public void settingsTestField()throws Exception{
        Clip clip=source("jfk.pcm");
        tap("Keyboard settings");
        Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class,intent).setup().get();
        settingsTap(settings,"Theme");
        View root=settings.getWindow().getDecorView();
        Switch toggle=option(root,"Key borders");
        EditText input=testField(root);
        assertNotNull(input);
        connect(input);
        start();
        tap("Open tools");tap("Change keyboard theme");
        tap("Key borders · Off");
        assertTrue(toggle.isChecked());
        toggle.performClick();
        assertNotNull(button("Key borders · Off"));
        tap("Finish theme");
        tap("Show typing keyboard");tap("q");tap("Show voice pad");tap("Full stop");
        assertEquals("q.",input.getText().toString());
        assertEquals(2,commits);assertEquals(0,sends);assertNull(clip.device);
    }
    @Test public void borderControls()throws Exception{
        for(String theme:new String[]{"Light","Dark"}){
            for(boolean enable:new boolean[]{true,false}){
                timed("Open tools","Close panel");
                timed("Change keyboard theme and key borders","Finish theme");
                tap(theme+" theme");
                timed("Key borders · "+(enable?"Off":"On"),"Key borders · "+(enable?"On":"Off"));
                String suffix=theme.toLowerCase(Locale.ROOT)+(enable?"-on":"-off");
                shot("theme-"+suffix);
                tap("Finish theme");
                ime.onWindowHidden();
                start();
                shot("pad-"+suffix);
                assertEquals(theme.equals("Light")?1:2,store.prefs.getInt("theme",0));
                // The launcher and keyboard share the same persistent preference.
                Switch toggle=setting("Key borders");
                android.view.accessibility.AccessibilityNodeInfo node=toggle.createAccessibilityNodeInfo();
                assertTrue(node.isCheckable());
                assertEquals(enable,node.isChecked());
                assertNotNull(button("Show typing keyboard"));
            }
        }
        assertEquals(0,commits);assertEquals(0,sends);
    }

    @Test public void voiceFirstLifecycle()throws Exception{
        Clip clip=source("jfk.pcm");
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,"Voice typing");
        assertNotNull(option(page.getWindow().getDecorView(),"Live typing"));
        assertNull(option(page.getWindow().getDecorView(),"Voice only · hide letter keys"));
        for(boolean old:new boolean[]{true,false}){
            store.prefs.edit().putBoolean("voiceOnly",old).putInt("theme",2).apply();
            start();
            assertNotNull(button("Show typing keyboard"));
            assertNull(find(view,"Show voice pad"));
            tap("Show typing keyboard");
            assertNotNull(button("q"));
            tap("Speech,");tap("Open tools");tap("Close panel");
            assertNotNull(button("Show voice pad"));
            // A width change and an in-place input restart both keep manual navigation.
            width=393;layout();idle(64);
            assertNotNull(button("Show voice pad"));
            ime.onStartInput(info,true);ime.onStartInputView(info,true);
            assertNotNull(button("Show voice pad"));
            ime.onWindowHidden();
            ime.onStartInputView(info,false);
            assertNotNull(button("Show typing keyboard"));
            tap("Show typing keyboard");
            ime.onFinishInputView(false);
            ime.onStartInputView(info,false);
            assertNotNull(button("Show typing keyboard"));
            tap("Show typing keyboard");
            view.setVisibility(View.GONE);idle(32);view.setVisibility(View.VISIBLE);idle(32);
            assertNotNull(button("Show typing keyboard"));
            tap("Show typing keyboard");
            // Fresh focus even if the IME window stays on screen.
            info=new EditorInfo();info.inputType=1;info.fieldId=49;
            ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
            start();
            assertNotNull(button("Show typing keyboard"));
            assertEquals(old,store.prefs.getBoolean("voiceOnly",!old));
            assertEquals(2,store.prefs.getInt("theme",0));
        }
        assertEquals(0,clip.reads);assertNull(clip.device);
        assertEquals(0,picker.requests);assertEquals(0,commits);assertEquals(0,sends);
        assertFalse(view.getKeepScreenOn());
    }

    @Test public void pageTouchResponse()throws Exception{
        Clip clip=source("jfk.pcm");
        assertFalse(store.prefs.contains("voiceOnly"));
        View bar=view.getChildAt(0);
        System.out.println("idle navigation begin");
        for(int i=0;i<8;i++){
            timed("Show typing keyboard","Show voice pad");
            assertSame(bar,view.getChildAt(0));
            assertEquals(488,view.getHeight());
            assertTrue(button("Space •").isEnabled());
            timed("Show voice pad","Show typing keyboard");
            assertSame(bar,view.getChildAt(0));
            assertEquals(312,view.getHeight());
        }
        System.out.println("idle navigation end");
        View key=button("Show typing keyboard");
        touch(key,MotionEvent.ACTION_DOWN,0,0);
        touch(key,MotionEvent.ACTION_CANCEL,0,11);
        idle(32);
        assertSame(key,button("Show typing keyboard"));
        tap("Show typing keyboard");
        tap("q");tap("Show voice pad");tap("Insert space");
        tap("Show typing keyboard");tap("w");
        assertEquals("existingq w",field.toString());
        assertEquals(3,commits);assertEquals(0,sends);assertEquals(0,picker.requests);
        assertNull(clip.device);assertFalse(view.getKeepScreenOn());
        assertFalse(store.prefs.contains("voiceOnly"));
    }

    @Test public void navigationAlternatives()throws Exception{
        Clip clip=source("jfk.pcm");
        tap("Open tools");
        shot("voice-tools");
        assertTrue(button("Typing keyboard").performAccessibilityAction(android.R.id.button1,null));
        tap("Close panel");
        tap("Typing keyboard");assertNotNull(button("Voice pad"));
        tap("Show voice pad");assertNotNull(button("Typing keyboard"));
        tap("Show typing keyboard");assertNotNull(button("Voice pad"));
        tap("Numbers and symbols");tap("Show voice pad");
        tap("Open tools");tap("Emoji");tap("Show voice pad");
        assertNotNull(button("Open tools"));
        tap("Open tools");tap("Layouts");tap("Use فارسی");
        assertNotNull(button("Insert space"));
        tap("Show typing keyboard");assertNotNull(button("ض"));
        tap("Voice pad");
        assertEquals(0,commits);assertEquals(0,picker.requests);assertNull(clip.device);
    }
    @Test public void termuxRules(){
        EditorInfo e=new EditorInfo();
        e.packageName="com.termux";
        e.imeOptions=EditorInfo.IME_FLAG_NO_FULLSCREEN;
        int legacy=InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        for(int type:new int[]{InputType.TYPE_NULL,legacy}){
            e.inputType=type;
            assertTrue(TermuxInput.eligible(e));
            TermuxInput target=new TermuxInput(e);
            e.fieldId++;
            assertFalse(target.matches(e));
            e.imeOptions|=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            assertFalse(TermuxInput.eligible(e));
            e.imeOptions=EditorInfo.IME_FLAG_NO_FULLSCREEN;
        }
        for(int type:new int[]{0x81,0x91,0xe1,0x12,legacy|1,legacy|0x1000,0x90,1}){
            e.inputType=type;
            assertFalse(TermuxInput.eligible(e));
        }
        e.inputType=legacy;e.imeOptions=0;
        assertFalse(TermuxInput.eligible(e));
        e.packageName="com.termux.other";e.inputType=0;
        assertFalse(TermuxInput.eligible(e));
        for(int cp=0;cp<=159;cp++){
            if(Character.isISOControl(cp))assertEquals("a b",TermuxInput.oneLine("a"+(char)cp+"b"));
        }
        assertEquals("سلام 🙂 Café",TermuxInput.oneLine("\tسلام\n🙂\r\nCafé\u001b"));
        assertEquals("a b c d",TermuxInput.oneLine("a\u2028b\u2029c\u202ed"));
        assertEquals("",TermuxInput.oneLine("\r\t\u0000\u007f\u0085\u001b\ud800"));
    }
    // TerminalView has no reliable surrounding document. Both commit and a composing flush
    // can write immediately. Record even read attempts and forbidden operations.
    private final class Pty extends BaseInputConnection {
        final Editable pending=new SpannableStringBuilder();
        final List<String> writes=new ArrayList<>();
        int unexpected,flushes,failure;
        View repeat;
        Pty(){super(view,true);}
        @Override public Editable getEditable(){unexpected++;return pending;}
        @Override public SurroundingText getSurroundingText(int before,int after,int flags){unexpected++;return null;}
        @Override public ExtractedText getExtractedText(ExtractedTextRequest request,int flags){unexpected++;return null;}
        @Override public CharSequence getTextBeforeCursor(int length,int flags){unexpected++;return null;}
        @Override public CharSequence getTextAfterCursor(int length,int flags){unexpected++;return null;}
        @Override public CharSequence getSelectedText(int flags){unexpected++;return null;}
        @Override public boolean setComposingText(CharSequence text,int position){
            unexpected++;pending.replace(0,pending.length(),text);return true;
        }
        @Override public boolean setComposingRegion(int start,int end){unexpected++;return false;}
        @Override public boolean finishComposingText(){
            flushes++;
            if(pending.length()>0)writes.add(pending.toString());
            pending.clear();
            return true;
        }
        @Override public boolean commitText(CharSequence text,int position){
            assertEquals(1,position);
            writes.add(text.toString());
            if(repeat!=null){View again=repeat;repeat=null;again.performClick();}
            if(failure==2)throw new IllegalStateException("Delivery unknown");
            return failure==0;
        }
        @Override public boolean performEditorAction(int action){unexpected++;return false;}
        @Override public boolean performContextMenuAction(int action){unexpected++;return false;}
        @Override public boolean sendKeyEvent(KeyEvent key){unexpected++;return false;}
        @Override public boolean deleteSurroundingText(int before,int after){unexpected++;return false;}
        @Override public boolean deleteSurroundingTextInCodePoints(int before,int after){unexpected++;return false;}
        void check(String... expected){
            assertEquals(Arrays.asList(expected),writes);
            assertEquals(0,unexpected);
            assertEquals(0,flushes);
            for(String line:writes)assertEquals(line,TermuxInput.oneLine(line));
        }
    }
    private static final int LEGACY=InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    private Pty terminal(int type){
        Pty pty=new Pty();
        info=new EditorInfo();
        info.inputType=type;
        info.packageName="com.termux";
        info.imeOptions=EditorInfo.IME_FLAG_NO_FULLSCREEN;
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        ReflectionHelpers.setField(ime,"mStartedInputConnection",pty);
        start();
        return pty;
    }
    private void optIn(boolean captureSettings)throws Exception{
        timed("Keyboard settings","Open tools");
        Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class,intent).setup().get();
        settingsTap(page,"Voice typing");
        Switch toggle=option(page.getWindow().getDecorView(),"Termux voice typing");
        assertFalse(toggle.isChecked());
        if(captureSettings){
            idle(50);
            capture(page.findViewById(android.R.id.content),"termux-setting");
        }
        toggle.performClick();
        assertTrue(setting("Termux voice typing").isChecked());
        assertTrue(setting("Live typing").isChecked());
    }
    @Test public void termuxEligibility()throws Exception{
        Clip clip=source("jfk.pcm");
        Pty pty=terminal(InputType.TYPE_NULL);
        assertFalse(button("Microphone disabled").isEnabled());
        button("Microphone disabled").performClick();
        optIn(true);
        assertTrue(button("Start dictation").isEnabled());
        assertFalse(button("Clipboard").isEnabled());
        tap("Text editing");
        assertFalse(button("Copy").isEnabled());
        assertFalse(button("Cut").isEnabled());
        assertFalse(button("Paste into editor").isEnabled());
        tap("Close panel");
        for(int type:new int[]{InputType.TYPE_NULL,LEGACY}){
            info.inputType=type;
            info.packageName="com.termux.fake";start();
            assertFalse(button("Microphone disabled").isEnabled());
            info.packageName="com.termux";
            info.imeOptions|=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;start();
            assertFalse(button("Microphone disabled").isEnabled());
            info.imeOptions=EditorInfo.IME_FLAG_NO_FULLSCREEN;start();
            assertTrue(button("Start dictation").isEnabled());
        }
        for(int type:new int[]{0x81,0x91,0xe1,0x12,LEGACY|1,0x90,LEGACY|0x1000}){
            info.inputType=type;start();
            if(type==0x12){
                assertNull(find(view,"Start dictation"));
                assertNull(find(view,"Show typing keyboard"));
                continue;
            }
            assertFalse(button("Microphone disabled").isEnabled());
            button("Microphone disabled").performClick();
        }
        info.inputType=InputType.TYPE_NULL;
        setting("Termux voice typing").performClick();
        start();
        assertFalse(button("Microphone disabled").isEnabled());
        assertNull(clip.device);
        pty.check();
    }
    private TextView rolling(){
        return ReflectionHelpers.getField(view.getChildAt(0),"draft");
    }
    private TermuxReview review(){
        return (TermuxReview)view.getChildAt(0);
    }
    @Test public void termuxDictation()throws Exception{
        store.setMode(new SpeechMode(store.speech(),"en"));
        Pty pty=terminal(InputType.TYPE_NULL);
        optIn(false);
        start();
        Clip clip=source("jfk.pcm");
        timed("Start dictation","Stop dictation");
        assertTrue(button("Stop dictation").isLongClickable());
        waitFor(()->clip.samples>=56000&&rolling().length()>0);
        assertTrue(rolling().getText().toString().startsWith("And"));
        shot("termux-listening");
        pty.check();
        waitFor(()->clip.samples>=112000);
        pty.check();
        View finish=button("Stop dictation");
        timed("Stop dictation","Finishing");
        finish.performClick();
        waitFor(()->find(view,"Insert one line")!=null);
        assertFalse(view.getKeepScreenOn());
        assertEquals(AudioRecord.STATE_UNINITIALIZED,clip.device.getState());
        assertFalse(button("Enter or editor action").isEnabled());
        shot("termux-review");
        String line=review().line();
        assertTrue(line,line.contains("country"));
        assertTrue(line.startsWith("And"));
        pty.check();
        View confirm=button("Insert one line");
        timed("Insert one line","Start dictation");
        confirm.performClick();
        finish.performClick();
        idle(250);
        pty.check(line);
        ime.onFinishInputView(false);
        ime.onFinishCandidatesView(false);
        ime.onFinishInput();
        pty.check(line);
    }

    // Hold the real worker behind a gate so we can exercise rare final corrections,
    // invalid text, delivery errors and stale callbacks deterministically.
    private AutoCloseable scriptedTermux(){
        store.prefs.edit().putBoolean(TermuxInput.PREFERENCE,true).apply();
        ShadowAudioRecord.setSourceProvider(rec->new ShadowAudioRecord.AudioRecordSource(){
            public int readInShortArray(short[] dst,int offset,int size,boolean blocking){return 0;}
        });
        java.util.concurrent.CountDownLatch gate=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService worker=ReflectionHelpers.getField(ime,"worker");
        worker.submit(()->{gate.await();return null;});
        return ()->{ime.onWindowHidden();gate.countDown();};
    }
    private LiveDictation.Listener scriptedFinal(String finalText){
        tap("Start dictation");
        LiveDictation take=ReflectionHelpers.getField(ime,"live");
        LiveDictation.Listener updates=ReflectionHelpers.getField(take,"listener");
        updates.partial(0,"en","Draft");idle(20);
        assertEquals("Draft",rolling().getText().toString());
        updates.partial(0,"en","Corrected preview");idle(300);
        assertEquals("Corrected preview",rolling().getText().toString());
        tap("Stop dictation");
        assertFalse(view.getKeepScreenOn());
        updates.partial(0,"en","Late preview");
        updates.done(finalText,null,"");
        idle(50);
        return updates;
    }
    @Test public void termuxReviewLimitPreservesWholeChunks()throws Exception{
        try(AutoCloseable gate=scriptedTermux()){
            Pty pty=terminal(InputType.TYPE_NULL);
            tap("Start dictation");
            LiveDictation take=ReflectionHelpers.getField(ime,"live");
            LiveDictation.Listener updates=ReflectionHelpers.getField(take,"listener");
            String first="word ".repeat(740).trim();
            updates.segment(0,"en",first,0);
            idle(20);
            updates.segment(1,"en","discard ".repeat(100),0);
            idle(20);
            updates.done("late words",null,"");
            idle(20);
            assertEquals(first,review().line());
            pty.check();
            tap("Insert one line");
            pty.check(first);
        }
    }

    @Test public void termuxExactlyOnce()throws Exception{
        try(AutoCloseable gate=scriptedTermux()){
            for(int failure=0;failure<=2;failure++){
                store.prefs.edit().putBoolean("liveTyping",failure==0).apply();
                Pty pty=terminal(LEGACY);
                LiveDictation.Listener updates=scriptedFinal("  سلام\r\nnew\ttext\u0000\u001b\u007f\u0085🙂\u2029");
                String expected="سلام new text 🙂";
                assertEquals(expected,review().line());
                TextView displayed=ReflectionHelpers.getField(review(),"preview");
                assertEquals(expected,displayed.getText().toString());
                updates.done("Changed after review",null,"");
                updates.partial(0,"en","Late");idle(100);
                assertEquals(expected,review().line());
                pty.check();
                pty.failure=failure;
                View insert=button("Insert one line");
                pty.repeat=insert;
                tap("Insert one line");
                insert.performClick();
                updates.done("Stale result",null,"");idle(250);
                pty.check(expected);
                assertNull(find(view,"Insert one line"));
                assertEquals(0,displayed.length());
                if(failure!=0)assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
                        .toString().contains("uncertain"));
            }
            Pty longTake=terminal(0);
            String longLine=String.join(" ",Collections.nCopies(64,"Review this line"));
            scriptedFinal(longLine);
            layout();
            ScrollView scroll=(ScrollView)review().getChildAt(0);
            assertTrue(scroll.canScrollVertically(1));
            scroll.scrollTo(0,scroll.getChildAt(0).getHeight());
            assertTrue(scroll.canScrollVertically(-1));
            assertEquals(longLine,((TextView)scroll.getChildAt(0)).getText().toString());
            tap("Discard Termux preview");
            longTake.check();
            Pty empty=terminal(0);
            scriptedFinal("\r\n\t\u001b\u009b\u2028");
            assertNull(find(view,"Insert one line"));
            assertFalse(view.getKeepScreenOn());
            empty.check();
        }
    }

    @Test public void termuxReviewInterrupted()throws Exception{
        try(AutoCloseable gate=scriptedTermux()){
            for(int scenario=0;scenario<16;scenario++){
                Pty pty=terminal(InputType.TYPE_NULL);
                LiveDictation.Listener stale=scriptedFinal("Review this");
                Pty other=new Pty();
                View insert=button("Insert one line");
                TermuxReview old=review();
                switch(scenario){
                    case 0:tap("Discard Termux preview");break;
                    case 1:ime.onWindowHidden();break;
                    case 2:ime.onFinishInputView(false);break;
                    case 3:ime.onStartInput(info,true);break;
                    case 4:ime.onUnbindInput();break;
                    case 5:ime.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));idle(20);break;
                    case 6:ime.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);break;
                    case 7:ime.onUpdateSelection(0,0,1,1,-1,-1);break;
                    case 8:info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;break;
                    case 9:info.imeOptions|=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;break;
                    case 10:info.fieldId++;break;
                    case 11:info.packageName="com.termux.other";break;
                    case 12:ReflectionHelpers.setField(ime,"mStartedInputConnection",other);break;
                    case 13:
                        EditorInfo replacement=new EditorInfo();
                        replacement.packageName=info.packageName;replacement.imeOptions=info.imeOptions;
                        ReflectionHelpers.setField(ime,"mInputEditorInfo",replacement);
                        break;
                    case 14:setting("Termux voice typing").performClick();break;
                    case 15:org.robolectric.shadows.ShadowApplication.getInstance()
                            .denyPermissions(android.Manifest.permission.RECORD_AUDIO);break;
                }
                // Try before the periodic guard fires. The button must check the target itself.
                insert.performClick();
                assertNull("scenario "+scenario,ReflectionHelpers.getField(ime,"live"));
                assertEquals("",old.line());
                assertFalse(view.getKeepScreenOn());
                store.prefs.edit().putBoolean(TermuxInput.PREFERENCE,true).apply();
                org.robolectric.shadows.ShadowApplication.getInstance()
                        .grantPermissions(android.Manifest.permission.RECORD_AUDIO);
                Pty fresh=terminal(0);
                stale.partial(0,"en","late");stale.done("late",null,"");
                insert.performClick();idle(250);
                assertNull(find(view,"Insert one line"));
                pty.check();other.check();fresh.check();
            }
        }
    }

    @Test public void termuxCaptureInterrupted()throws Exception{
        store.prefs.edit().putBoolean(TermuxInput.PREFERENCE,true).apply();
        for(int scenario=0;scenario<5;scenario++){
            Pty pty=terminal(0);
            Clip clip=source("jfk.pcm");
            tap("Start dictation");
            waitFor(()->clip.samples>=1280);
            switch(scenario){
                case 0:assertTrue(button("Stop dictation").performLongClick());break;
                case 1:ime.onFinishInput();break;
                case 2:
                    org.robolectric.shadows.ShadowKeyguardManager lock=Shadows.shadowOf(
                            ime.getSystemService(android.app.KeyguardManager.class));
                    lock.setKeyguardLocked(true);idle(220);lock.setKeyguardLocked(false);
                    break;
                case 3:
                    org.robolectric.shadows.ShadowApplication.getInstance()
                            .denyPermissions(android.Manifest.permission.RECORD_AUDIO);
                    idle(220);
                    org.robolectric.shadows.ShadowApplication.getInstance()
                            .grantPermissions(android.Manifest.permission.RECORD_AUDIO);
                    break;
                case 4:ReflectionHelpers.setField(ime,"mStartedInputConnection",new Pty());idle(220);break;
            }
            waitFor(()->clip.device.getState()==AudioRecord.STATE_UNINITIALIZED);
            int reads=clip.reads;
            Thread.sleep(50);idle(250);
            assertEquals(reads,clip.reads);
            assertNull(ReflectionHelpers.getField(ime,"live"));
            assertFalse(view.getKeepScreenOn());
            pty.check();
        }
    }

    @Test @Config(qualifiers="fa-rIR-ldrtl-w393dp-h850dp-xhdpi")
    public void termuxPersian()throws Exception{
        width=393;
        store.prefs.edit().putBoolean(TermuxInput.PREFERENCE,true).putString("typingActive","fa")
                .putInt("theme",2).putBoolean("keyBorders",true).apply();
        store.setMode(new SpeechMode(store.speech(),"fa"));
        Pty pty=terminal(LEGACY);
        Clip clip=source("fa-sample.pcm");
        tap("Show typing keyboard");
        tap("Start dictation");
        waitFor(()->clip.samples>=96000&&rolling().length()>0);
        tap("Stop dictation");
        waitFor(()->find(view,"Insert one line")!=null);
        TermuxReview panel=review();
        assertTrue(panel.line(),panel.line().contains("این"));
        shot("termux-review-fa");
        tap("Show voice pad");
        assertSame(panel,review());
        tap("Discard Termux preview");
        assertNotNull(button("Show typing keyboard"));
        pty.check();
    }

    @Test public void pinyinConversion()throws Exception{
        store.prefs.edit().putString("typingLayouts","zh-Hans,en").putString("typingActive","zh-Hans").apply();
        editor(false);field.clear();Selection.setSelection(field,0);start();tap("Show typing keyboard");
        tap("n");tap("i");idle(100);shot("pinyin");
        tap("Convert to 你");tap("h");tap("a");tap("o");idle(100);tap("Convert to 好");
        assertEquals("你好",field.toString());
        tap("n");tap("i");idle(100);tap("More characters");
        View stale=button("Convert to ");Selection.setSelection(field,0);stale.performClick();
        assertEquals("你好ni",field.toString());
        assertFalse(store.prefs.contains(PersonalWords.DATA));
    }
    @Test public void learnedSuggestions()throws Exception{
        store.prefs.edit().putBoolean(LanguageSettings.PREDICT,true).putBoolean("developerMode",true).apply();
        editor(false);field.clear();Selection.setSelection(field,0);start();tap("Show typing keyboard");
        for(char c:"hello world hello".toCharArray())tap(c==' '?"Space":String.valueOf(c));
        idle(80);assertNotNull(button("Insert word world, learned pair"));
        tap("Period");idle(80);shot("memory");
        tap("Insert word world, learned pair");
        assertEquals("hello world hello. world",field.toString());
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(settings,"Preferences");
        View root=settings.getWindow().getDecorView();
        assertTrue(option(root,"Learn word pairs").isChecked());
        option(root,"Learn word pairs").performClick();
        assertTrue(new PersonalWords(store.prefs).next("en","hello").isEmpty());
        root.findViewWithTag("Clear learned words").performClick();
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle(80);
        assertFalse(store.prefs.contains(PersonalWords.DATA));
        option(root,"Learn word pairs").performClick();
        for(int type:new int[]{0x81,0x91,0xe1,1}){
            info.inputType=type;info.imeOptions=type==1?EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING:0;start();
            if(find(view,"Show typing keyboard")!=null)tap("Show typing keyboard");
            for(char c:"hello world ".toCharArray())tap(c==' '?"Space":String.valueOf(c));
            assertFalse(store.prefs.contains(PersonalWords.DATA));
        }
    }
    @Test public void personalizedAcrossServices()throws Exception{
        store.prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        editor(true);field.clear();Selection.setSelection(field,0);
        store.prefs.edit().putString("typingActive","fa").apply();start();tap("Show typing keyboard");
        for(char c:"سلام دوست ".toCharArray())tap(c==' '?"Space":String.valueOf(c));
        KeyboardService previous=ime;
        try{
            openWith(KeyboardService.class);
            assertNull(find(view,"Voice Compose"));
            for(char c:"سلام".toCharArray())tap(String.valueOf(c));
            idle(80);String previousLabel=button("Insert word دوست").getContentDescription().toString();tap("Insert word دوست");
            assertEquals("سلام دوست سلام دوست",field.toString());
            assertEquals("Insert word دوست",previousLabel);
        }finally{previous.onDestroy();}
    }
    @Test public void parallelMicrophoneCommitsWhileRecordingWithoutGemma()throws Exception{
        parallelMicrophone(false);
    }
    @Test public void parallelMicrophoneWithInstalledGemmaPreservesCommittedSegments()throws Exception{
        parallelMicrophone(true);
    }
    private void parallelMicrophone(boolean withGemma)throws Exception{
        Assume.assumeTrue(Files.isRegularFile(ROOT.resolve("parallel-mixed.pcm")));
        Clip clip=source("parallel-mixed.pcm");
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();
        memory.totalMem=8L<<30;memory.availMem=5L<<30;
        Shadows.shadowOf(ime.getSystemService(android.app.ActivityManager.class)).setMemoryInfo(memory);
        if(withGemma){
            LanguageModel model=LanguageModel.GEMMA;
            Path fixture=Paths.get(".deps",model.file);
            Assume.assumeTrue(Files.isRegularFile(fixture));
            LanguageSettings config=new LanguageSettings(ime,store.prefs);
            Files.copy(fixture,config.files.path(model).toPath(),StandardCopyOption.REPLACE_EXISTING);
            config.files.install(model,s->{});
            config.checked(model,true);
            assertTrue(config.activate(model));
        }

        store.setMode(new SpeechMode(store.speech(),SpeechMode.AUTO));
        store.prefs.edit().putBoolean("developerMode",true).putBoolean("liveTyping",true).apply();
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,"Voice typing");
        Switch setting=option(page.getWindow().getDecorView(),"Parallel speech recognition");
        assertFalse(setting.isChecked());
        setting.performClick();
        assertTrue(store.prefs.getBoolean(ParallelSpeech.PREF,false));

        editor(true);
        start();
        String original=field.toString();
        tap("Start dictation");
        long feedDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(38);
        while(clip.samples<clip.pcm.limit() && ReflectionHelpers.getField(ime,"live")!=null
                && System.nanoTime()<feedDeadline){
            Thread.sleep(20);
            idle(20);
        }
        assertEquals(store.prefs.getString("lastCaptureSummary",""),clip.pcm.limit(),clip.samples);
        int liveCommits=commits;
        String livePrefix=field.subSequence(0,BaseInputConnection.getComposingSpanStart(field)<0?
                field.length():BaseInputConnection.getComposingSpanStart(field)).toString();
        assertTrue(livePrefix.startsWith(original));
        long stop=System.nanoTime();
        tap("Stop dictation");
        waitFor(()->ReflectionHelpers.getField(ime,"live")==null);
        long stopMillis=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-stop);
        String summary=store.prefs.getString("lastCaptureSummary","");
        assertTrue(summary,summary.contains("parallel 2"));
        assertTrue(summary,summary.matches("(?s).*alternate sessions [1-9][0-9]*.*"));
        assertTrue(summary,summary.matches("(?s).*alternate samples [1-9][0-9]*.*"));
        if(!withGemma)assertTrue(summary,summary.contains("Gemma 0/0"));
        if(Boolean.getBoolean("tinyasr.syntheticMetrics"))
            System.out.println("Synthetic mic withGemma="+withGemma+" stopMillis="+stopMillis
                    +" liveCommits="+liveCommits+" finalCommits="+commits+" "+summary);
        assertTrue(liveCommits>=1);
        assertTrue(commits>=liveCommits);
        assertTrue(field.toString().startsWith(livePrefix));
        assertTrue(field.length()>original.length());
        assertEquals(-1,BaseInputConnection.getComposingSpanStart(field));
        assertEquals(0,sends);
        assertEquals(AudioRecord.STATE_UNINITIALIZED,clip.device.getState());
    }

    @Test public void developerOrigins()throws Exception{
        Assume.assumeTrue(Files.exists(ROOT.resolve("command.pcm")));
        LanguageSettings config=new LanguageSettings(ime,store.prefs);
        LanguageModel model=LanguageModel.GEMMA;
        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        config.files.install(model,s->{});
        config.checked(model,true);
        android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();
        mem.totalMem=mem.availMem=8L<<30;
        Shadows.shadowOf(ime.getSystemService(android.app.ActivityManager.class)).setMemoryInfo(mem);
        store.prefs.edit().putString(LanguageSettings.SELECT,model.name())
                .putBoolean(LanguageSettings.PREDICT,true).putBoolean("developerMode",true).apply();
        editor(false);field.clear();Selection.setSelection(field,0);start();tap("Show typing keyboard");
        for(char c:"thank alice ".toCharArray())tap(c==' '?"Space":String.valueOf(c));
        field.clear();Selection.setSelection(field,0);start();tap("Show typing keyboard");
        for(char c:"thank ".toCharArray())tap(c==' '?"Space":String.valueOf(c));
        idle(60);View local=button("Insert word alice, learned pair");
        waitFor(()->find(view,"Insert word you, model")!=null);
        assertSame(local,button("Insert word alice, learned pair"));
        shot("sources");
        local.performClick();assertEquals("thank alice ",field.toString());
    }
    @Test public void spokenCommand()throws Exception{
        Assume.assumeTrue(Files.exists(ROOT.resolve("command.pcm")));
        store.setMode(new SpeechMode(store.speech(),"en"));
        Clip audio=source("command.pcm");
        editor(false);start();tap("Voice Compose");assertNull(audio.device);
        LanguageSettings config=new LanguageSettings(ime,store.prefs);
        LanguageModel model=LanguageModel.GEMMA;
        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        config.files.install(model,s->{});
        config.checked(model,true);
        store.prefs.edit().putString(LanguageSettings.SELECT,model.name()).putBoolean(LanguageSettings.ENABLE,true).apply();
        android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();
        mem.totalMem=mem.availMem=8L<<30;
        Shadows.shadowOf(ime.getSystemService(android.app.ActivityManager.class)).setMemoryInfo(mem);
        tap("Voice Compose");waitFor(()->audio.samples>=audio.pcm.limit());
        assertTrue(button("Enter or editor action").isEnabled());
        assertEquals(0,revisions);assertEquals("existing",field.toString());
        tap("Stop dictation");
        waitFor(()->find(view,"Insert composed draft")!=null||
                find(view,"Voice Compose")!=null&&ReflectionHelpers.getField(ime,"live")==null);
        assertNotNull("Compose status: "+org.robolectric.shadows.ShadowToast.getTextOfLatestToast(),find(view,"Insert composed draft"));
        assertEquals("existing",field.toString());shot("compose-draft");
        tap("Insert composed draft");assertTrue(field.length()>8);tap("Undo writing");
        assertEquals("existing",field.toString());assertEquals(0,sends);
        assertFalse(store.prefs.contains(PersonalWords.DATA));
        info.inputType=0x81;start();assertNull(find(view,"Voice Compose"));
        assertEquals(0,sends);
    }
    @Test public void independentSpeechAndLayoutSets()throws Exception{
        List<String> codes=Arrays.asList("en","fa","ar","de");
        store.selectSpeech(codes);
        store.prefs.edit().putString("typingLayouts",String.join(",",TypingLayouts.all.keySet())).apply();
        start();assertEquals(Arrays.asList("en","fa"),store.speechMode().routes());
        tap("Open tools");tap("Layouts");tap("More layouts");tap("Previous layouts");
        tap("Use Polski");
        assertEquals(codes,store.speech());
        assertEquals(Arrays.asList("en","fa"),store.speechMode().routes());
        assertEquals("pl",store.prefs.getString("typingActive",""));
        assertEquals(TypingLayouts.all.size(),TypingLayouts.sanitize(store.prefs.getString("typingLayouts","")).size());
    }
    @Test public void openingAndSymbols()throws Exception{
        Clip clip=source("jfk.pcm");
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(settings,"Preferences");
        View root=settings.getWindow().getDecorView();
        assertNull(option(root,"Open on Keyboard"));
        assertTrue(option(root,"Keep ?123 open").isChecked());
        for(boolean left:new boolean[]{false,true}){
            if(left)option(root,"Left-handed voice panel").performClick();
            shot(left?"voice-left":"voice-right");
            int direction=left?-1:1;
            View del=button("Delete");
            assertTrue((del.getLeft()-button("Full stop").getLeft())*direction>0);
            assertTrue((del.getLeft()-button("Show number pad").getLeft())*direction>0);
            assertEquals(button("Enter or editor").getLeft(),del.getLeft());
            assertTrue(del.getWidth()>=96&&del.getHeight()>=96);
            touch(del,MotionEvent.ACTION_DOWN,0,0);touch(del,MotionEvent.ACTION_UP,0,10);
            idle(40);assertEquals(0,sends);
        }
        assertEquals("existi",field.toString());
        option(root,"Quick switch").performClick();layout();
        assertNull(find(view,"Show typing keyboard"));
        tap("Open tools");tap("Typing keyboard");
        assertNull(find(view,"Show voice pad"));
        option(root,"Quick switch").performClick();
        settingsFrame(settings,"opening-preferences");
        ime.onDestroy();
        openWith(KeyboardService.class);layout();
        assertTrue(button("q").getLeft()<button("p").getLeft());
        tap("Show voice pad");restart();assertNotNull(button("Show typing keyboard"));
        for(int type:new int[]{1,2,3,0x81}){
            info.inputType=type;start();
            if(NumberPad.requested(type))tap("Show typing keyboard");
            tap("Numbers and symbols");tap("1");restart();tap("2");
            tap("Space •");tap("Switch symbol page");restart();
            tap("Open tools");tap("Close panel");tap("~");
            tap("Open tools");tap("Change keyboard theme");tap("Finish theme");
            tap("Return to letters");
            assertNotNull(button("q"));
        }
        info.inputType=1;start();tap("Numbers and symbols");info.fieldId++;restart();
        assertNotNull(button("q"));
        tap("Numbers and symbols");info.inputType=2;restart();assertNull(find(view,"Return to letters"));
        info.inputType=1;start();option(root,"Keep ?123 open").performClick();
        tap("Numbers and symbols");tap("3");tap("Space •");assertNotNull(button("q"));
        assertNull(clip.device);assertEquals(0,sends);
    }
    private void restart(){ime.onStartInput(info,true);ime.onStartInputView(info,true);idle(40);}
    @Test public void numberFields()throws Exception{
        Clip clip=source("jfk.pcm");
        info.hintLocales=new android.os.LocaleList(Locale.GERMANY);
        info.inputType=InputType.TYPE_CLASS_NUMBER;
        start();
        assertNull(find(view,"Start dictation"));
        assertNull(find(view,"-"));
        assertNull(find(view,","));
        tap("1");tap("2");tap("0");tap("Delete");
        assertEquals("existing12",field.toString());
        tap("Move cursor right");assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT,cursor);
        tap("Enter or editor action");assertEquals(1,sends);
        tap("Show typing keyboard");tap("Show number pad");
        info.inputType|=InputType.TYPE_NUMBER_FLAG_SIGNED|InputType.TYPE_NUMBER_FLAG_DECIMAL;
        start();tap("-");tap("4");tap(",");tap("5");
        assertTrue(field.toString().endsWith("-4,5"));
        shot("number-signed");
        for(int w:new int[]{320,360,432}){
            width=w;layout();
            assertTrue(button("1").getWidth()>=96);
            assertTrue(button("0").getHeight()>=96);
        }
        info.inputType=InputType.TYPE_CLASS_PHONE;
        start();tap("+");tap("1");tap("*");tap("#");
        assertTrue(field.toString().endsWith("+1*#"));
        info.inputType=InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_DATE;
        start();tap("/");assertNull(find(view,":"));
        info.inputType=InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME;
        start();tap(":");assertNull(find(view,"/"));
        info.inputType=InputType.TYPE_CLASS_DATETIME;
        start();tap(":");tap("/");
        assertNull(clip.device);
    }
    @Test public void securePadAndShortcut()throws Exception{
        Clip clip=source("jfk.pcm");
        layout();assertTrue(button("Show number pad").getLeft()<button("Show typing keyboard").getLeft());
        tap("Show number pad");tap("Show voice pad");
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,"Preferences");
        Switch toggle=option(page.getWindow().getDecorView(),"Number pad shortcut");
        assertTrue(toggle.isChecked());
        toggle.performClick();
        assertNull(find(view,"Show number pad"));
        info.inputType=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD|
                InputType.TYPE_NUMBER_FLAG_SIGNED|InputType.TYPE_NUMBER_FLAG_DECIMAL;
        start();shot("number-pin");
        for(String label:new String[]{"Show typing keyboard","Show voice pad","Open tools","Clipboard",
                "Start dictation","-","+",".",","})assertNull(label,find(view,label));
        tap("4");tap("0");tap("2");tap("8");tap("Delete");
        assertEquals(KeyEvent.KEYCODE_DEL,cursor);
        assertNull(find(view,"4028"));
        toggle.performClick();assertNull(find(view,"Show typing keyboard"));
        for(int type:new int[]{0x81,0x91,0xe1,1}){
            info.inputType=type;
            info.imeOptions=type==1?EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING:0;
            start();
            tap("Show voice pad");
            tap("Show number pad");tap("Show typing keyboard");
            assertFalse(button("Clipboard").isEnabled());
            assertFalse(button("Microphone disabled").isEnabled());
            button("Microphone disabled").performClick();
        }
        assertNull(clip.device);assertEquals(0,lastAction);
    }

    @Test public void manualNumberHints()throws Exception{
        tap("Show typing keyboard");
        layout();
        assertTrue(button("Shift").getWidth()>=96);
        assertTrue(button("Delete").getWidth()>=96);
        assertTrue(button("q") instanceof KeyFace.Numbered);
        tap("q");
        assertTrue(button("q").performLongClick());
        assertEquals("existingq1",field.toString());
        // The digit and the original letter variants must remain accessible.
        assertTrue(button("e").performLongClick());
        tap("3");
        assertTrue(button("e").performLongClick());
        tap("é");
        assertEquals("existingq13é",field.toString());
        tap("Switch typing language");
        layout();
        assertNull(find(view,"Hamza"));
        assertNull(find(view,"Shift"));
        // ظ owns the left 3 dp gutter. ژ is column ten, with Delete to its right.
        View first=button("ظ"),tenth=button("ژ");
        int gutter=6; // xhdpi
        double pitch=(view.getWidth()-2*gutter)/11.0;
        assertEquals("ظ hit width",gutter+Math.round(pitch),first.getWidth());
        assertEquals("ژ hit width",Math.round(10*pitch)-Math.round(9*pitch),tenth.getWidth());
        assertEquals("ظ extra left inset",gutter,first.getPaddingLeft()-tenth.getPaddingLeft());
        assertEquals("Persian column widths",first.getWidth()-gutter,tenth.getWidth(),1.0);
        assertTrue(button("ض").performLongClick());
        assertTrue(button("ه").performLongClick());
        tap("۸");
        assertEquals("existingq13é۱۸",field.toString());
        store.prefs.edit().putBoolean("numberRow",true).apply();
        start();
        tap("Show typing keyboard");
        assertFalse(button("ض") instanceof KeyFace.Numbered);
        tap("۱");
        assertEquals("existingq13é۱۸۱",field.toString());
        shot("numbers-fa");
        store.prefs.edit().putBoolean("numberRow",false).putInt("height",40).putInt("hand",2).apply();
        start();
        tap("Show typing keyboard");
        shot("compact-fa");
        assertEquals(0,sends);
        assertEquals(0,picker.requests);
    }

    private void copyFixture(ClipData data){
        idle(5);
        ClipboardManager manager=ime.getSystemService(ClipboardManager.class);
        manager.setPrimaryClip(data);
        // Robolectric uses uptime for ClipDescription. Android uses wall clock time.
        ReflectionHelpers.callInstanceMethod(data.getDescription(),"setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class,System.currentTimeMillis()));
        ClipboardManager.OnPrimaryClipChangedListener listener=ReflectionHelpers.getField(ime,"onClip");
        listener.onPrimaryClipChanged();
    }
    @Test public void recentPaste()throws Exception{
        assertFalse(RecentClip.fresh(0,1));
        assertFalse(RecentClip.fresh(100,99));
        assertFalse(RecentClip.fresh(100,60100));
        copyFixture(ClipData.newPlainText("fixture","A short public example"));
        TextView recent=(TextView)button("Paste recent");
        assertEquals("A short public example",recent.getText().toString());
        assertNotNull(button("Open tools"));
        assertNotNull(button("Start dictation"));
        shot("clipboard-recent");
        tap("Dismiss clipboard");
        assertNotNull(button("Open tools"));
        recent.performClick();assertEquals(0,commits);
        editor(false);start();
        copyFixture(ClipData.newPlainText("fixture","528941"));
        assertEquals("528941",((TextView)button("Paste recent")).getText().toString());
        tap("Paste recent");
        assertEquals(0,commits);assertEquals("existing528941",field.toString());
        assertNotNull(button("Open tools"));
        String longClip="Agenda #3!\nسلام 🌱\r\nWednesday " + "long ".repeat(60);
        copyFixture(ClipData.newPlainText("fixture",longClip));
        TextView shortLabel=(TextView)button("Paste recent");
        String preview=shortLabel.getText().toString();
        assertTrue(preview,preview.startsWith("Agenda #3! سلام 🌱 Wednesday "));
        assertTrue(preview,preview.endsWith("…"));
        assertTrue(preview,preview.codePointCount(0,preview.length())<=33);
        assertFalse(preview.contains("\n"));
        layout();
        touch(shortLabel,MotionEvent.ACTION_DOWN,0,0);
        touch(shortLabel,MotionEvent.ACTION_UP,0,0);
        assertEquals("existing528941"+longClip,field.toString());
        assertEquals(0,commits);

        copyFixture(ClipData.newPlainText("fixture","\r\n  \t"));
        assertNull(find(view,"Paste recent"));
        copyFixture(ClipData.newPlainText("fixture","\u200d"));
        assertNull(find(view,"Paste recent"));
        copyFixture(ClipData.newPlainText("fixture","A new preview"));
        idle(61000);
        assertNull(find(view,"Paste recent"));assertNotNull(button("Open tools"));
        assertEquals(0,commits);
    }
    private static ClipData markSensitive(ClipData clip){
        android.os.PersistableBundle extras=new android.os.PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
        clip.getDescription().setExtras(extras);
        return clip;
    }
    @Test @Config(shadows=CountingClipboard.class)
    public void maskedClipboardRoutesWithoutPreviewReads()throws Exception{
        ClipboardManager manager=ime.getSystemService(ClipboardManager.class);
        CountingClipboard clipboard=org.robolectric.shadow.api.Shadow.extract(manager);
        copyFixture(ClipData.newPlainText("example","One visible sample"));
        assertTrue(clipboard.reads>0);
        TextView stale=(TextView)button("Paste recent");
        int before=clipboard.reads;
        for(int type:new int[]{0x81,0x12,0xe1,0x91}){
            info.inputType=type;
            info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            start();
            copyFixture(ClipData.newPlainText("private label",type==0x81?"a":"much longer private text"));
            TextView masked=(TextView)button("Insert masked clipboard");
            assertEquals("••••",masked.getText().toString());
            assertEquals("Insert masked clipboard item",masked.getContentDescription());
            assertNull(find(view,"Paste recent"));
            assertEquals("",stale.getText().toString());
            stale.performClick();
            assertEquals(0,lastAction);
            assertEquals(0,commits);
            assertEquals(before,clipboard.reads);
            layout();
            touch(masked,MotionEvent.ACTION_DOWN,0,0);
            touch(masked,MotionEvent.ACTION_UP,0,0);
            assertEquals(android.R.id.paste,lastAction);
            assertEquals(0,commits);
            assertEquals("existing",field.toString());
            assertEquals(before,clipboard.reads);
            lastAction=0;
        }

        info.inputType=InputType.TYPE_CLASS_NUMBER;info.imeOptions=0;info.hintText="Verification code";
        start();copyFixture(ClipData.newPlainText("example","Not for preview"));
        assertNull(find(view,"Clipboard"));assertNotNull(button("Insert masked clipboard"));
        assertEquals(before,clipboard.reads);
        info.hintText=null;info.inputType=0x81;start();
        clipboard.descriptionUnavailable=true;
        copyFixture(ClipData.newPlainText("unavailable","masked text"));
        assertNull(find(view,"Insert masked clipboard"));
        assertEquals(before,clipboard.reads);
        clipboard.descriptionUnavailable=false;
        copyFixture(new ClipData("non-text",new String[]{"image/png"},
            new ClipData.Item(android.net.Uri.parse("content://fixture/image"))));
        assertNull(find(view,"Insert masked clipboard"));
        assertEquals(before,clipboard.reads);

        info.inputType=1;info.imeOptions=0;start();
        copyFixture(markSensitive(ClipData.newPlainText("sensitive label","synthetic secret")));
        assertEquals("••••",((TextView)button("Insert masked clipboard")).getText().toString());
        assertEquals(before,clipboard.reads);
        tap("Insert masked clipboard");
        assertEquals("existing",field.toString());
        assertEquals(android.R.id.paste,lastAction);
        assertEquals(before,clipboard.reads);
        assertEquals(0,commits);
    }
    @Test public void clipboardChangeWaitsForCandidateTouch()throws Exception{
        ReflectionHelpers.setField(ime,"mStartedInputConnection",new InputConnectionWrapper(ime.getCurrentInputConnection(),false){
            @Override public SurroundingText getSurroundingText(int left,int right,int flags){
                return new SurroundingText(field.toString(),Selection.getSelectionStart(field),
                    Selection.getSelectionEnd(field),0);
            }
        });
        field.replace(0,field.length(),"hel");
        Selection.setSelection(field,field.length());
        store.prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        tap("Show typing keyboard");
        waitFor(()->find(view,"Complete word help")!=null);
        layout();
        View candidate=button("Complete word help");
        touch(candidate,MotionEvent.ACTION_DOWN,0,0);
        assertTrue(candidate.isPressed());
        copyFixture(ClipData.newPlainText("new clip","Synthetic clipboard change"));
        idle(100);
        assertSame(candidate,button("Complete word help"));
        assertNull(find(view,"Paste recent"));
        touch(candidate,MotionEvent.ACTION_UP,0,0);
        assertEquals("help",field.toString());
        idle(100);
        assertEquals("Synthetic clipboard change",((TextView)button("Paste recent")).getText().toString());
        assertEquals(1,commits);
    }
    @Test public void clipPrivacyAndRecording()throws Exception{
        Clip clip=source("jfk.pcm");
        copyFixture(ClipData.newPlainText("fixture","just a test"));
        TextView stale=(TextView)button("Paste recent");
        info.inputType=0x81;start();
        assertEquals("",stale.getText().toString());
        stale.performClick();
        info.inputType=1;info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start();copyFixture(ClipData.newPlainText("fixture","ignored words"));
        assertNull(find(view,"Paste recent"));
        assertNull(find(view,"Insert masked clipboard"));
        assertFalse(ReflectionHelpers.getField(ime,"watching"));
        info.imeOptions=0;info.inputType=2;start();
        copyFixture(ClipData.newPlainText("fixture","189732"));
        assertEquals("••••",((TextView)button("Insert masked clipboard")).getText().toString());
        info.inputType=1;start();
        store.prefs.edit().putBoolean("clipboardActions",false).apply();
        assertNull(find(view,"Paste recent"));
        store.prefs.edit().putBoolean("clipboardActions",true).apply();
        tap("Start dictation");
        waitFor(()->clip.samples>=640);
        copyFixture(ClipData.newPlainText("fixture","while recording"));
        assertNotNull(button("Stop dictation"));
        assertNull(find(view,"Paste recent"));
        ime.onWindowHidden();
        assertFalse(ReflectionHelpers.getField(ime,"watching"));
        assertNull(ReflectionHelpers.getField(ime,"suggestion"));
        assertEquals(0,commits);
    }
    @Test public void imageMimeAndPermission(){
        android.net.Uri uri=android.net.Uri.parse("content://fixture/image");
        ClipData picture=new ClipData("fixture",new String[]{"image/png"},new ClipData.Item(uri));
        int[] calls={0};
        InputConnection wrapper=new InputConnectionWrapper(ime.getCurrentInputConnection(),false){
            @Override public boolean commitContent(InputContentInfo content,int flags,android.os.Bundle options){
                calls[0]++;
                assertEquals(uri,content.getContentUri());
                assertEquals(InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,flags);
                assertTrue(content.getDescription().hasMimeType("image/png"));
                return false;
            }
        };
        ReflectionHelpers.setField(ime,"mStartedInputConnection",wrapper);
        info.contentMimeTypes=new String[]{"image/jpeg"};start();
        copyFixture(picture);
        assertNull(find(view,"Paste recent"));
        info.contentMimeTypes=new String[]{"image/*"};start();
        copyFixture(picture);
        TextView thumbnail=(TextView)button("Paste image");
        assertEquals("",thumbnail.getText().toString());
        assertNotNull(thumbnail.getCompoundDrawablesRelative()[0]);
        assertEquals(0,calls[0]);tap("Paste image");
        assertEquals(1,calls[0]);assertEquals(0,commits);
        assertNotNull(button("Open tools"));
        copyFixture(markSensitive(picture));
        assertEquals("••••",((TextView)button("Insert masked clipboard")).getText().toString());
        assertNull(find(view,"Paste recent"));
        tap("Insert masked clipboard");
        assertEquals(2,calls[0]);assertEquals(0,commits);
    }
    @Test public void numericCompatibility(){
        int number=InputType.TYPE_CLASS_NUMBER,decimal=number|InputType.TYPE_NUMBER_FLAG_DECIMAL;
        for(String s:new String[]{"42","۴۲","٤٢","۱٬۲۳۴","1111-2222-3333-4444"})
            assertTrue(s,RecentClip.compatible(s,number));
        for(String s:new String[]{"−۴۲٫۷","-١٢.٥","+23,50"}){
            assertFalse(RecentClip.compatible(s,decimal));
            assertTrue(RecentClip.compatible(s,decimal|InputType.TYPE_NUMBER_FLAG_SIGNED));
        }
        assertTrue(RecentClip.compatible("+1 (555) 010-0200",3));
        assertFalse(RecentClip.privateValue("می‌خواهم"));
        for(String s:new String[]{"$100","invoice 12","a-12","۱ ۲ تومان","4..8","12\n34","٤٢٫٧"})
            assertFalse(s,RecentClip.compatible(s,number));
        for(String s:new String[]{"1234","۱۲۳۴۵۶","٤٥٦٧٨٩","1111-2222-3333-4444","Code 888999",
                "رمز عبور","Password abc","OTP: XXZZ","aP4!xyz#"})
            assertTrue(s,RecentClip.privateValue(s));
    }
    @Test public void foregroundHistory()throws Exception{
        ClipHistory history=ReflectionHelpers.getField(ime,"history");
        copyFixture(ClipData.newPlainText("sample","No automatic history"));
        assertTrue(history.matching(1,0).isEmpty());
        tap("Show typing keyboard");
        assertNull(find(view,"Paste recent"));
        tap("Clipboard");tap("Enable recent history");
        assertNull(find(view,"Enable recent history"));
        assertTrue(history.matching(1,0).isEmpty());
        tap("Close panel");
        for(String value:new String[]{"Meeting room","۴۲","Lunch plans"})
            copyFixture(ClipData.newPlainText("sample",value));
        assertEquals(3,history.matching(1,0).size());
        tap("Open tools");tap("Clipboard");shot("history-panel");
        assertEquals("۴۲",((TextView)button("Insert recent copy")).getText().toString());
        info.inputType=2;start();shot("numeric-history");
        assertEquals("۴۲",((TextView)button("Insert recent number")).getText().toString());
        copyFixture(new ClipData("fixture",new String[]{"image/png"},
                new ClipData.Item(android.net.Uri.parse("content://fixture/image"))));
        tap("Insert recent number");assertEquals("existing۴۲",field.toString());
        info.inputType=1;start();
        copyFixture(ClipData.newPlainText("sample","+1 (555) 010-0200"));
        copyFixture(ClipData.newPlainText("sample","Call tomorrow"));
        info.inputType=3;start();tap("Insert recent number");
        assertEquals("existing۴۲+1 (555) 010-0200",field.toString());
        info.inputType=1;start();
        for(String secret:new String[]{"1234","۱۲۳۴۵۶","1111-2222-3333-4444","Password: foo"}){
            copyFixture(ClipData.newPlainText("test",secret));
            assertEquals(secret,((TextView)button("Paste recent")).getText().toString());
        }
        copyFixture(markSensitive(ClipData.newPlainText("test","Private sample")));
        assertEquals(4,history.matching(1,0).size());
        assertEquals("Call tomorrow",history.matching(1,0).get(0).value);
        tap("Open tools");tap("Clipboard");tap("Remove recent copy");
        assertEquals(3,history.matching(1,0).size());
        tap("Clear clipboard history");assertTrue(history.matching(1,0).isEmpty());
        tap("Close panel");ime.onWindowHidden();
        copyFixture(ClipData.newPlainText("sample","Background"));
        start();assertTrue(history.matching(1,0).isEmpty());
        info.inputType=0x81;start();copyFixture(ClipData.newPlainText("sample","Masked only"));
        assertTrue(history.matching(1,0).isEmpty());assertNull(find(view,"Insert recent copy"));
        info.inputType=1;info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;start();
        copyFixture(ClipData.newPlainText("sample","Blocked"));
        assertTrue(history.matching(1,0).isEmpty());assertNull(find(view,"Paste recent"));
        info.imeOptions=0;start();copyFixture(ClipData.newPlainText("sample","Expires"));
        assertEquals(1,history.matching(1,0).size());
        assertEquals(0,history.prune(System.currentTimeMillis()+ClipHistory.TTL));
        assertTrue(history.matching(1,0).isEmpty());
        copyFixture(ClipData.newPlainText("sample","Cleared"));
        store.prefs.edit().putBoolean(ClipHistory.KEY,false).apply();
        assertTrue(history.matching(1,0).isEmpty());
        assertEquals(0,sends);
    }
    @Test public void staleClipboardTouch(){
        copyFixture(ClipData.newPlainText("sample","First item"));
        layout();View old=button("Paste recent");
        touch(old,MotionEvent.ACTION_DOWN,0,0);
        copyFixture(ClipData.newPlainText("sample","Second item"));
        assertSame(old,button("Paste recent"));assertTrue(old.isPressed());
        touch(old,MotionEvent.ACTION_UP,0,0);idle(150);
        assertEquals(0,lastAction);assertEquals(0,commits);
        assertEquals("Second item",((TextView)button("Paste recent")).getText().toString());
        View changed=button("Paste recent");
        info.fieldId++;changed.performClick();
        assertEquals(0,lastAction);
    }
    @Test public void groupedNativeAndOtp()throws Exception{
        editor(false);
        EditText input=(EditText)scene.getChildAt(0);
        for(String value:new String[]{"1111-2222-3333-4444","1234","987654"}){
            input.setFilters(new android.text.InputFilter[0]);input.setText("");
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setRawInputType(InputType.TYPE_CLASS_NUMBER);
            input.setSelection(0);connect(input);start();
            copyFixture(ClipData.newPlainText("synthetic",value));
            assertEquals("••••",((TextView)button("Insert masked clipboard")).getText().toString());
            if(value.length()==4)shot("masked-code");
            tap("Insert masked clipboard");idle(50);
            assertEquals(value,input.getText().toString());
            assertEquals(0,commits);assertEquals(0,sends);
            if(value.length()>6)continue;
            EditText[] boxes=new EditText[value.length()];
            for(int i=0;i<boxes.length;i++){
                boxes[i]=new EditText(input.getContext());
                boxes[i].setInputType(InputType.TYPE_CLASS_NUMBER);
                boxes[i].setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1)});
                scene.addView(boxes[i],0);
            }
            connect(boxes[0]);start();
            copyFixture(ClipData.newPlainText("synthetic",value));tap("Insert masked clipboard");idle(50);
            assertEquals(value.substring(0,1),boxes[0].getText().toString());
            for(int i=1;i<boxes.length;i++)assertEquals("",boxes[i].getText().toString());
            for(EditText box:boxes)scene.removeView(box);
            assertEquals(0,commits);assertEquals(0,sends);
        }
    }
    @Test public void clipboardActions()throws Exception{
        Clip clip=source("jfk.pcm");
        store.prefs.edit().putInt("theme",2).apply();
        start();
        timed("Clipboard","Enable recent history");
        assertEquals(0,lastAction);
        shot("clipboard-dark");
        tap("Copy selection");assertEquals(android.R.id.copy,lastAction);
        tap("Cut selection");assertEquals(android.R.id.cut,lastAction);
        lastAction=0;
        View oldPaste=button("Enable recent history");
        tap("Clipboard privacy settings");
        Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        assertEquals("clipboard",intent.getStringExtra("page"));
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class,intent).setup().get();
        Switch access=option(page.getWindow().getDecorView(),"Clipboard actions");
        assertTrue(access.isChecked());
        access.performClick();
        oldPaste.performClick();
        assertEquals(0,lastAction);
        start();
        assertFalse(button("Clipboard").isEnabled());
        tap("Text editing");
        assertFalse(button("Copy").isEnabled());
        assertFalse(button("Cut").isEnabled());
        assertFalse(button("Paste into editor").isEnabled());
        assertTrue(button("Move cursor right").isEnabled());
        access.performClick();
        start();
        tap("Open tools");
        assertTrue(find(view.getChildAt(1),"Clipboard").performClick());
        assertEquals(0,lastAction);
        assertNotNull(button("Enable recent history"));
        assertEquals(0,lastAction);
        assertEquals(0,commits);
        assertNull(clip.device);
    }

    private void settingsFrame(SettingsActivity page,String name)throws Exception{
        idle(50);
        View content=page.findViewById(android.R.id.content);
        assertTrue(content.getWidth()>0&&content.getHeight()>0);
        capture(content,name);
    }
    @Test public void firstLaunchSetup()throws Exception{
        Clip clip=source("jfk.pcm");
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClass(ime,SettingsActivity.class);
        store.selectSpeech(Collections.singletonList("de")); // absent from the app sandbox
        Shadows.shadowOf(ime.getApplication()).denyPermissions(android.Manifest.permission.RECORD_AUDIO);
        var controller=Robolectric.buildActivity(SettingsActivity.class,launcher).setup();
        SettingsActivity page=controller.get();
        assertEquals("Keyboard setup",page.getTitle().toString());
        View root=page.getWindow().getDecorView();
        assertNotNull(root.findViewWithTag("Allow microphone"));
        assertNotNull(root.findViewWithTag("Speech languages"));
        TextView status=ReflectionHelpers.getField(page,"downloadStatus");
        assertTrue(status.getText().toString().contains("missing"));
        assertFalse((boolean)ReflectionHelpers.getField(page,"busy"));
        settingsFrame(page,"setup-first-launch");

        String battery="Battery optimization · Optional";
        var power=Shadows.shadowOf(page.getSystemService(android.os.PowerManager.class));
        settingsTap(page,battery);
        Intent settings=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        assertEquals(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,settings.getAction());
        assertNull(settings.getData());
        controller.pause();
        power.setIgnoringBatteryOptimizations(page.getPackageName(),true);
        controller.resume();
        assertFalse(root.findViewWithTag(battery).isShown());
        controller.pause();
        power.setIgnoringBatteryOptimizations(page.getPackageName(),false);
        Shadows.shadowOf(ime.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        store.selectSpeech(Collections.singletonList("en"));
        controller.resume();
        assertTrue(root.findViewWithTag(battery).isShown());
        assertNotNull(root.findViewWithTag("Microphone"));
        assertNull(root.findViewWithTag("Allow microphone"));
        status=ReflectionHelpers.getField(page,"downloadStatus");
        assertEquals("Ready offline.",status.getText().toString());
        Button later=ReflectionHelpers.getField(page,"setupDone");
        assertTrue(later.performClick());
        assertEquals("TinyASR Keyboard",page.getTitle().toString());
        SettingsActivity reopened=Robolectric.buildActivity(SettingsActivity.class,launcher).setup().get();
        assertEquals("TinyASR Keyboard",reopened.getTitle().toString());
        settingsTap(reopened,"Keyboard setup");
        assertNotNull(testField(reopened.getWindow().getDecorView()));
        assertEquals(0,commits);
        assertNull(clip.device);
    }

    @Test public void settingsSections()throws Exception{
        Clip clip=source("jfk.pcm");
        for(int theme:new int[]{1,2}){
            String suffix=theme==1?"-light":"-dark";
            store.prefs.edit().putInt("theme",theme).putBoolean("developerMode",false).apply();
            SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
            View decor=page.getWindow().getDecorView();
            settingsFrame(page,"settings-home"+suffix);
            for(String section:new String[]{"Voice typing","Languages","Preferences","Theme",
                    "Clipboard","Keyboard setup","Privacy","About"}){
                settingsTap(page,section);
                assertEquals(section,page.getTitle().toString());
                settingsFrame(page,"settings-"+section.toLowerCase(Locale.ROOT).replace(' ','-')+suffix);
                if(section.equals("Languages")){
                    settingsTap(page,"Manage model files");
                    assertEquals("Model files",page.getTitle().toString());
                    settingsFrame(page,"settings-models"+suffix);
                    page.onBackPressed();
                    assertEquals("Languages",page.getTitle().toString());
                }else if(section.equals("About")){
                    View diagnostics=decor.findViewWithTag("Show last capture diagnostics");
                    assertFalse(diagnostics.isShown());
                    Switch developer=option(decor,"Developer mode");
                    developer.performClick();
                    assertTrue(diagnostics.isShown());
                    developer.performClick();
                    assertFalse(diagnostics.isShown());
                }
                assertTrue(find(decor,"Back").performClick());
                assertEquals("TinyASR Keyboard",page.getTitle().toString());
            }
        }
        assertEquals(0,commits);
        assertNull(clip.device);
    }

    @Test @Config(qualifiers="fa-rIR-ldrtl-w393dp-h850dp-xhdpi")
    public void settingsRtl()throws Exception{
        width=393;
        tap("Clipboard");
        assertEquals(-1f,button("Close panel").getScaleX(),0f);
        shot("clipboard-rtl");
        tap("Close panel");
        assertEquals(0,lastAction);
        SettingsActivity page=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settingsTap(page,"Theme");
        View back=find(page.getWindow().getDecorView(),"Back");
        assertEquals(-1f,back.getScaleX(),0f);
        settingsFrame(page,"settings-theme-rtl");
    }

    // Use root coordinates computed from the requested pitch. Looking up the target by
    // label and calling performClick() would miss holes, overlaps and wrong key positions.
    private boolean rootEvent(int action,float x,float y){
        long now=SystemClock.uptimeMillis();
        if(action==MotionEvent.ACTION_DOWN)down=now;
        MotionEvent event=MotionEvent.obtain(down,now,action,x,y,0);
        try{return view.dispatchTouchEvent(event);}finally{event.recycle();}
    }
    private void pressAt(float x,float y){
        assertTrue("Down at "+x+","+y,rootEvent(MotionEvent.ACTION_DOWN,x,y));
        assertTrue("Up at "+x+","+y,rootEvent(MotionEvent.ACTION_UP,x,y));
    }
    private void letters(String code,int w,boolean borders,int hand,int height){
        width=w;
        store.prefs.edit().putString("typingActive",code).putInt("theme",borders?1:2)
                .putInt("hand",hand).putInt("height",height).putBoolean("numberRow",false)
                .putBoolean("keyBorders",borders).apply();
        start();
        tap("Show typing keyboard");
        layout();
    }
    private ViewGroup line(int row){return (ViewGroup)view.getChildAt(1+row);}
    private void checkRow(int index,int start,int end,int height,String keys,int units,StringBuilder expected){
        ViewGroup row=line(index);
        assertEquals(start,row.getLeft());
        assertEquals(end,row.getRight());
        assertEquals(96+index*height,row.getTop());
        assertEquals(height,row.getHeight());
        assertEquals(keys.length(),row.getChildCount());
        double pitch=(end-start-12.0)/units; // xhdpi, 3 dp gutters
        int left=start;
        for(int i=0;i<keys.length();i++){
            View key=row.getChildAt(i);
            char letter=keys.charAt(i);
            boolean modifier=letter=='^'||letter=='<';
            String label=letter=='^'?"Shift":letter=='<'?"Delete":String.valueOf(letter);
            assertTrue(label,key.getContentDescription().toString().startsWith(label));
            assertTrue(key.isFocusable()&&key.isClickable()&&key.isEnabled());
            boolean offset=units==10&&index>0;
            double boundary=offset?i+1.5:i+1;
            int right=i==keys.length()-1?end:start+6+(int)Math.round(boundary*pitch);
            assertEquals(label,left,start+key.getLeft());
            assertEquals(label,right,start+key.getRight());
            assertEquals(label,height,key.getHeight());
            if(index==0)assertEquals(label,row.getChildAt(0).getPaddingTop(),key.getPaddingTop());
            // Check the actual painted face as well as its wider Android hit rectangle.
            android.graphics.drawable.InsetDrawable bg=(android.graphics.drawable.InsetDrawable)key.getBackground();
            android.graphics.Rect face=bg.getDrawable().getBounds();
            // Only English Shift and Delete span 1.5 units. Persian Delete fills column 11.
            boolean wideModifier=modifier&&units==10;
            double center=wideModifier?(i==0?.75:9.25):i+(offset?1:.5);
            double x=start+6+center*pitch;
            assertEquals(label,x,left+face.exactCenterX(),1.0);
            assertEquals(label,x,left+(key.getWidth()+key.getPaddingLeft()-key.getPaddingRight())/2.0,1.0);
            assertEquals(label,pitch*(wideModifier?1.5:1)-8,face.width(),1.1);
            if(!modifier){
                float y=row.getTop()+height/2f;
                pressAt(left,y);           // includes A and L's former spacers
                pressAt((float)x,y);
                pressAt(right-.25f,y);     // last fraction of a pixel before the next key
                expected.append(letter).append(letter).append(letter);
            }
            left=right;
        }
    }
    private void verifyRows(boolean persian,int start,int end,int height)throws Exception{
        String[] rows=persian?new String[]{"ضصثقفغعهخحج","شسیبلاتنمکگ","ظطزرذدپوچژ<"}
                :new String[]{"qwertyuiop","asdfghjkl","^zxcvbnm<"};
        int before=commits;
        StringBuilder expected=new StringBuilder(field);
        int prefix=expected.length();
        for(int i=0;i<3;i++)checkRow(i,start,end,height,rows[i],persian?11:10,expected);
        // Touch the vertical gap on both sides of two exact row boundaries.
        float x=start+6+(end-start-12)*.18f;
        for(int i=1;i<=2;i++){
            float y=line(i).getTop();
            pressAt(x,y-.25f);pressAt(x,y);
            expected.append(rows[i-1].charAt(1)).append(rows[i].charAt(1));
        }
        idle(32);
        assertEquals(expected.toString(),field.toString());
        assertEquals(before+expected.length()-prefix,commits);
        assertEquals(0,sends);
        assertEquals(0,picker.requests);
    }

    @Test public void pitchAndEdgeHits()throws Exception{
        for(int w:new int[]{320,360,393,420}){
            for(boolean borders:new boolean[]{false,true}){
                for(String language:new String[]{"en","fa"}){
                    letters(language,w,borders,0,48);
                    shot("pitch-"+w+"-"+language+(borders?"-outlined":"-plain"));
                    verifyRows(language.equals("fa"),0,2*w,96);
                }
            }
        }
    }
    @Test public void oneHandHits()throws Exception{
        for(int hand:new int[]{1,2}){
            for(String language:new String[]{"en","fa"}){
                letters(language,360,true,hand,40);
                shot("pitch-hand-"+hand+"-"+language);
                int inset=2*(360/7);
                int start=hand==1?0:inset,end=hand==1?720-inset:720;
                int before=commits;
                float inactive=hand==1?end+2:start-2;
                assertFalse(rootEvent(MotionEvent.ACTION_DOWN,inactive,line(1).getTop()+40));
                rootEvent(MotionEvent.ACTION_UP,inactive,line(1).getTop()+40);
                assertEquals(before,commits);
                verifyRows(language.equals("fa"),start,end,80);
            }
        }
    }
    @Test @Config(qualifiers="fa-rIR-ldrtl-w640dp-h360dp-land-xhdpi")
    public void landscapeLetterHits()throws Exception{
        for(String language:new String[]{"en","fa"}){
            letters(language,640,true,0,64);
            shot("pitch-land-"+language);
            assertEquals(View.LAYOUT_DIRECTION_LTR,view.getLayoutDirection());
            verifyRows(language.equals("fa"),0,1280,74);
        }
    }

    // Two thumbs on distinct cells, possibly in different rows. Release in press order.
    private void overlap(float x0,float y0,float x1,float y1){
        long start=SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] fingers=new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] points=new MotionEvent.PointerCoords[2];
        for(int i=0;i<2;i++){
            fingers[i]=new MotionEvent.PointerProperties();
            fingers[i].id=i;fingers[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            points[i]=new MotionEvent.PointerCoords();
            points[i].x=i==0?x0:x1;
            points[i].y=i==0?y0:y1;
            points[i].pressure=1;points[i].size=1;
        }
        for(int action:new int[]{MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                MotionEvent.ACTION_POINTER_UP,MotionEvent.ACTION_UP}){
            int count=action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_UP?1:2;
            if(action==MotionEvent.ACTION_UP){
                fingers[0]=fingers[1];points[0]=points[1];
            }
            MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,count,
                    fingers,points,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try{assertTrue(view.dispatchTouchEvent(event));}finally{event.recycle();}
        }
    }
    @Test public void rapidLetterTouches(){
        letters("en",360,false,0,48);
        int home=240,lower=336;
        View a=line(1).getChildAt(0);
        // Thumb overlap across the A/S divider and across Shift/A.
        overlap(110,home,114,home);
        overlap(20,lower,76,home);
        assertSame(a,line(1).getChildAt(0));
        assertEquals("a",((TextView)a).getText().toString());
        for(int i=0;i<6;i++){
            pressAt(111,home);pressAt(112,home);
            pressAt(607,home);pressAt(608,home);
            pressAt(4,home);pressAt(715,home);
        }
        // No looper drain between letters, including a double tap on A.
        pressAt(76,home);
        assertTrue(rootEvent(MotionEvent.ACTION_DOWN,76,home));
        idle(10);
        assertTrue(a.isPressed());
        assertTrue(rootEvent(MotionEvent.ACTION_UP,76,home));
        idle(100);
        String expected="asA"+"asklal".repeat(6)+"aa";
        assertEquals("existing"+expected,field.toString());
        assertEquals(expected.length(),commits);
        assertEquals(0,sends);
        // Accessibility activation uses the same case and text actions.
        assertTrue(button("Shift").performAccessibilityAction(
                android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null));
        assertEquals("A",((TextView)a).getText().toString());
        assertTrue(a.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null));
        assertEquals("existing"+expected+"A",field.toString());
        assertEquals(expected.length()+1,commits);
    }
    @Test public void driftCancelHoldAndDelete()throws Exception{
        letters("en",360,true,0,48);
        int home=240,lower=336;
        // Crossing a divider by less than slop retains the original target.
        rootEvent(MotionEvent.ACTION_DOWN,111,home);
        rootEvent(MotionEvent.ACTION_MOVE,113,home+1);
        rootEvent(MotionEvent.ACTION_UP,113,home+1);
        rootEvent(MotionEvent.ACTION_DOWN,70,home);
        rootEvent(MotionEvent.ACTION_MOVE,270,home);
        rootEvent(MotionEvent.ACTION_UP,270,home);
        rootEvent(MotionEvent.ACTION_DOWN,70,home);
        rootEvent(MotionEvent.ACTION_UP,270,home);
        rootEvent(MotionEvent.ACTION_DOWN,1,home);
        rootEvent(MotionEvent.ACTION_CANCEL,1,home);
        idle(ViewConfiguration.getLongPressTimeout()+80);
        assertEquals("existinga",field.toString());
        assertEquals(1,commits);
        assertNotNull(button("q"));

        rootEvent(MotionEvent.ACTION_DOWN,2,144);
        idle(ViewConfiguration.getLongPressTimeout()+80);
        rootEvent(MotionEvent.ACTION_UP,2,144);
        assertEquals("existinga1",field.toString());
        rootEvent(MotionEvent.ACTION_DOWN,2,home);
        idle(ViewConfiguration.getLongPressTimeout()+80);
        rootEvent(MotionEvent.ACTION_UP,2,home);
        shot("hold-a");
        tap("á");
        idle(40);layout();
        assertEquals("existinga1á",field.toString());
        assertEquals(3,commits);
        pressAt(719,lower);
        assertEquals("existinga1",field.toString());
        rootEvent(MotionEvent.ACTION_DOWN,719,lower);
        idle(80);
        rootEvent(MotionEvent.ACTION_CANCEL,719,lower);
        idle(500);
        assertEquals("existinga1",field.toString());
        rootEvent(MotionEvent.ACTION_DOWN,719,lower);
        idle(435);
        assertEquals("existinga",field.toString());
        idle(70);
        String afterRepeat=field.toString();
        assertEquals("existing",afterRepeat);
        rootEvent(MotionEvent.ACTION_UP,719,lower);
        idle(300);
        assertEquals(afterRepeat,field.toString());
        rootEvent(MotionEvent.ACTION_DOWN,719,lower);
        ime.onWindowHidden();
        idle(500);
        rootEvent(MotionEvent.ACTION_UP,719,lower);
        assertEquals(afterRepeat,field.toString());
        assertEquals(0,picker.requests);
        assertEquals(0,sends);
    }
    @Test public void rootSpaceGestures(){
        letters("en",360,false,0,48);
        pressAt(72,240);
        pressAt(340,432);
        pressAt(150,240);
        pressAt(570,432);
        pressAt(145,432);
        pressAt(641,240);
        idle(80);
        assertEquals("existinga s.,l",field.toString());
        rootEvent(MotionEvent.ACTION_DOWN,340,432);
        rootEvent(MotionEvent.ACTION_MOVE,400,432);
        idle(ViewConfiguration.getLongPressTimeout()+80);
        rootEvent(MotionEvent.ACTION_UP,400,432);
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT,cursor);
        assertEquals(0,picker.requests);
        rootEvent(MotionEvent.ACTION_DOWN,340,432);
        idle(ViewConfiguration.getLongPressTimeout()+80);
        rootEvent(MotionEvent.ACTION_UP,340,432);
        idle(80);
        assertEquals(0,picker.requests);
        assertEquals("existinga s.,l",field.toString());
        assertEquals(6,commits);
    }
    @Test public void persianDirectAndHeldLetters(){
        letters("fa",360,true,0,48);
        assertNull(find(view,"Shift"));
        pressAt(552,336);pressAt(618,336);
        assertEquals("existingچژ",field.toString());
        for(String[] pair:new String[][]{{"ج","چ"},{"ز","ژ"},{"ی","ئ"},{"ا","Hamza above"}}){
            assertTrue(button(pair[0]).performLongClick());
            AlternateKeys menu=ReflectionHelpers.getField(ime,"alternateKeys");
            assertNotNull(menu);
            View alternate=find(menu.content,pair[1]);
            assertNotNull(alternate);
            assertTrue(alternate.performClick());
        }
        tap("Comma");
        assertTrue(button("Period").performLongClick());
        tap("Period");
        tap("Numbers and symbols");tap("Switch symbol page");tap("؟");
        assertEquals("existingچژچژئ\u0654،\u200c.؟",field.toString());
        assertEquals(10,commits);
        assertEquals(0,sends);
        assertEquals(0,picker.requests);
    }
}
