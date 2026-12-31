package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.*;
import android.content.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;

import java.nio.file.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Exercise the actual SettingsActivity and input view with the real CPU JNI bridge and synthetic text. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LanguageViewsTest {
    private KeyboardService ime;
    private ViewGroup view;
    private EditorInfo info;
    private final Editable field=new SpannableStringBuilder();
    private int sends,reads;
    private static void idle(int ms){org.robolectric.shadows.ShadowLooper.idleMainLooper(ms,TimeUnit.MILLISECONDS);}
    private static View find(View v,String name){
        if(!v.isShown())return null;
        if(v.getContentDescription()!=null){
            String description=v.getContentDescription().toString();
            if(name.equals("Insert word")||name.equals("Complete word")||!name.startsWith("Insert ")&&!name.startsWith("Complete ")){
                if(description.startsWith(name))return v;
            }else if(description.equals(name))return v;
        }
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View found=find(g.getChildAt(i),name);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void tap(String name){
        View b=find(view,name);
        assertNotNull(name,b);assertTrue(name,b.isEnabled());assertTrue(b.performClick());
        idle(40);
    }
    private void waitFor(String name)throws Exception{
        for(int i=0;i<400&&find(view,name)==null;i++){Thread.sleep(30);idle(30);}
        assertNotNull(name,find(view,name));
    }
    private void start(String text){
        field.replace(0,field.length(),text);Selection.setSelection(field,field.length());
        ime.onStartInput(info,false);ime.onStartInputView(info,false);idle(350);
    }
    private InputConnection ic;
    private void attachEditor(){
        view=(ViewGroup)ime.onCreateInputView();
        info=new EditorInfo();info.inputType=1;info.imeOptions=EditorInfo.IME_ACTION_SEND;info.packageName="test";
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        ic=new BaseInputConnection(view,true){
            @Override public Editable getEditable(){return field;}
            @Override public SurroundingText getSurroundingText(int l,int r,int flags){
                reads++;
                return new SurroundingText(field.toString(),Selection.getSelectionStart(field),Selection.getSelectionEnd(field),0);
            }
            @Override public boolean performEditorAction(int action){sends++;return true;}
        };
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        host.setContentView(view,new ViewGroup.LayoutParams(-1,-2));
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        idle(100);
    }
    private void touch(View key,int action,float x,float y){
        long now=android.os.SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(now,now,action,x,y,0);
        try{key.dispatchTouchEvent(event);}finally{event.recycle();}
    }
    private void edgeTap(String keyName,String adjacent){
        View key=find(view,keyName),other=find(view,adjacent);
        assertNotNull(key);assertNotNull(other);
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        int[] a=new int[2],b=new int[2];key.getLocationInWindow(a);other.getLocationInWindow(b);
        float x=a[0]<b[0]?key.getWidth()*.94f:key.getWidth()*.06f;
        float y=key.getHeight()*.5f;
        touch(key,MotionEvent.ACTION_DOWN,x,y);
        touch(key,MotionEvent.ACTION_UP,x,y);
        idle(80);
    }
    private void writing(){tap("Open tools");assertNotNull("close",find(view,"Close panel"));assertNotNull("Emoji",find(view,"Emoji"));tap("Open writing tools");}
    @After public void close(){if(ime!=null)ime.onDestroy();}
    @Test public void actualKeyboard()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        LanguageModel model=LanguageModel.GEMMA;
        assertNull(config.selected());
        assertFalse(config.enabled(LanguageSettings.ENABLE));
        assertFalse(config.enabled(LanguageSettings.PREDICT));
        assertFalse(config.enabled(LanguageSettings.WARM));
        assertFalse(config.enabled(LanguageSettings.PAIRS));
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root=settings.getWindow().getDecorView();
        root.findViewWithTag("On-device AI").performClick();
        root.findViewWithTag(model.label).performClick();
        assertSame(model,config.selected());
        assertFalse(config.files.any(model));
        for(String tag:new String[]{"Writing tools","Word suggestions","Keep model in memory"})
            root.findViewWithTag(tag).performClick();
        assertTrue(config.enabled(LanguageSettings.ENABLE));
        assertFalse(config.files.any(model));
        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        config.files.install(model,s->{});
        config.checked(model,true);
        assertTrue(config.ready(model));
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        mem.totalMem=mem.availMem=8L<<30;
        Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(mem);
        attachEditor();
        String source="She go to schol every day.";
        start(source);
        writing();tap("Correct text");waitFor("Replace text");
        assertEquals(source,field.toString());
        tap("Replace text");assertEquals("She goes to school every day.",field.toString());
        tap("Undo writing");assertEquals(source,field.toString());
        writing();tap("Correct text");waitFor("Replace text");
        Selection.setSelection(field,0);
        tap("Replace text");assertEquals(source,field.toString());
        start("prefix "+source);
        Selection.setSelection(field,7,field.length());
        writing();tap("Correct text");waitFor("Replace text");
        tap("Replace text");assertEquals("prefix She goes to school every day.",field.toString());
        tap("Undo writing");assertEquals("prefix "+source,field.toString());
        start("See you tomorrow at");
        writing();tap("Continue text");waitFor("Insert continuation");
        tap("Insert continuation");assertTrue(field.length()>19);tap("Undo writing");
        assertEquals("See you tomorrow at",field.toString());
        start("جلسه ساعت سه شروع می‌شود.");
        writing();tap("Translate to English");waitFor("Replace text");tap("Cancel proposal");
        assertEquals("جلسه ساعت سه شروع می‌شود.",field.toString());
        start("");
        tap("Show typing keyboard");tap("h");tap("e");tap("l");
        waitFor("Complete word help");
        View first=find(view,"Complete word help");
        waitFor("Complete word helped");
        assertSame(first,find(view,"Complete word help"));
        assertEquals("hel",field.toString());
        tap("Complete word help");assertEquals("help",field.toString());
        start("thank");
        tap("Show typing keyboard");tap("Space");waitFor("Insert word you");
        tap("Insert word you");assertEquals("thank you",field.toString());
        start("how are");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert word you");
        assertEquals("how are ",field.toString());
        tap("Insert word you");assertEquals("how are you",field.toString());
        // Persian assistance is independent of model-only predictions.
        config.prefs.edit().putString("typingActive","fa").apply();
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert word");
        assertNull(find(view,"Insert dictionary word"));
        root.findViewWithTag("Persian dictionary aid").performClick();idle(50);
        assertTrue(config.enabled(LanguageSettings.PAIRS));
        CountDownLatch allowModel=new CountDownLatch(1);
        ExecutorService decoder=ReflectionHelpers.getField(ime,"worker");
        decoder.execute(()->{
            try{allowModel.await(10,TimeUnit.SECONDS);}
            catch(InterruptedException e){Thread.currentThread().interrupt();}
        });
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert dictionary word به");
        View pair=find(view,"Insert dictionary word به");
        assertTrue(((android.widget.TextView)pair).getText().toString().contains("واژه‌نامه"));
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        float x=pair.getWidth()/2f,y=pair.getHeight()/2f;
        touch(pair,MotionEvent.ACTION_DOWN,x,y);
        assertTrue(pair.isPressed());
        assertNull(find(view,"Insert word"));
        allowModel.countDown();
        waitFor("Insert word");
        assertSame(pair,find(view,"Insert dictionary word به"));
        assertEquals(x,pair.getWidth()/2f,0);
        assertEquals("با توجه ",field.toString());
        touch(pair,MotionEvent.ACTION_UP,x,y);
        assertEquals("با توجه به",field.toString());
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert dictionary word به");
        Selection.setSelection(field,0);tap("Insert dictionary word به");
        assertEquals("با توجه ",field.toString());
        config.prefs.edit().putString("typingActive","en").apply();
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert word");
        assertNull(find(view,"Insert dictionary word"));
        start(source);
        writing();tap("Correct text");tap("Cancel writing");idle(300);
        assertEquals(source,field.toString());
        writing();tap("Correct text");ime.onWindowHidden();idle(300);
        assertEquals(source,field.toString());
        start(source);
        writing();tap("Correct text");ime.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);idle(300);
        assertNull(find(view,"Replace text"));
        assertNotNull(find(view,"Open tools"));
        start(source);
        writing();tap("Correct text");
        config.prefs.edit().putBoolean(LanguageSettings.ENABLE,false).apply();idle(200);
        assertNull(find(view,"Replace text"));
        assertEquals(source,field.toString());
        config.prefs.edit().putBoolean(LanguageSettings.ENABLE,true).apply();
        start(source);
        writing();tap("Correct text");waitFor("Replace text");
        ReflectionHelpers.setField(ime,"mStartedInputConnection",new BaseInputConnection(view,true));
        tap("Replace text");assertEquals(source,field.toString());
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        LanguageModel other=LanguageModel.QWEN;
        Files.copy(Paths.get(".deps",other.file),config.files.path(other).toPath());
        config.files.install(other,s->{});
        config.checked(other,true);
        config.prefs.edit().putString(LanguageSettings.SELECT,other.name()).putBoolean(LanguageSettings.WARM,false).apply();
        start(source);
        writing();tap("Correct text");waitFor("Replace text");
        tap("Replace text");assertEquals("She goes to school every day.",field.toString());
        tap("Undo writing");assertEquals(source,field.toString());
        config.files.remove(other);
        config.prefs.edit().putString("typingActive","fa").apply();
        start("خبر");
        tap("Show typing keyboard");tap("Space");waitFor("Insert dictionary word داد");
        assertNull(find(view,"Insert word")); // No selected model file. Local pairs still work.
        start("");
        tap("Show typing keyboard");tap("س");tap("ل");tap("ا");waitFor("Complete word سلام");
        tap("Complete word سلام");assertEquals("سلام",field.toString());
        config.prefs.edit().putString(LanguageSettings.SELECT,model.name()).apply();
        int count=reads;
        for(int type:new int[]{0x81,0x91,0xe1,0x12,1}){
            info.inputType=type;
            if(type==1)info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            start("با توجه ");
            ime.onUpdateSelection(0,0,field.length(),field.length(),-1,-1);idle(300);
            assertNull(find(view,"Insert dictionary word"));
            if(find(view,"Open tools")!=null)tap("Open tools");
            assertNull(find(view,"Open writing tools"));assertNull(find(view,"Insert word"));
        }
        assertEquals(count,reads);
        assertEquals(0,sends);
        config.files.remove(model);
        assertFalse(config.ready(model));
    }
    @Test public void localTypingAndTouchCorrection()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        config.prefs.edit().putString("typingLayouts","en,fa,fr").putBoolean(LanguageSettings.PREDICT,true).apply();
        attachEditor();
        start("hel");
        tap("Show typing keyboard");
        waitFor("Complete word help");
        edgeTap("k","l");assertEquals("helk",field.toString()); // Disabled.

        config.prefs.edit().putBoolean(LanguageSettings.TOUCH,true).apply();
        start("hel");
        tap("Show typing keyboard");waitFor("Complete word help");
        edgeTap("k","l");assertEquals("hell",field.toString());
        tap("Delete");assertEquals("helk",field.toString());
        start("hel");
        tap("Show typing keyboard");waitFor("Complete word help");
        View k=find(view,"k");
        touch(k,MotionEvent.ACTION_DOWN,k.getWidth()/2f,k.getHeight()/2f);
        touch(k,MotionEvent.ACTION_UP,k.getWidth()/2f,k.getHeight()/2f);
        assertEquals("helk",field.toString());

        config.prefs.edit().putBoolean(LanguageSettings.AUTOCORRECT,true).apply();
        start("hlelo");
        tap("Show typing keyboard");waitFor("Complete word hello");
        tap("Space");assertEquals("hello ",field.toString());
        tap("Delete");assertEquals("hlelo",field.toString());

        config.prefs.edit().putString("typingActive","fa").apply();
        start("سلا");
        tap("Show typing keyboard");waitFor("Complete word سلام");
        edgeTap("ک","م");assertEquals("سلام",field.toString());
        tap("Delete");assertEquals("سلاک",field.toString());

        config.prefs.edit().putString("typingActive","fr").apply();
        start("bonjou");
        tap("Show typing keyboard");waitFor("Complete word bonjour");
        edgeTap("t","r");assertEquals("bonjour",field.toString());
        tap("Delete");assertEquals("bonjout",field.toString());

        config.prefs.edit().putString("typingActive","en").apply();
        info.inputType=android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        int before=reads;
        start("hel");
        edgeTap("k","l");assertEquals("helk",field.toString());
        assertEquals(before,reads);
        assertNull(find(view,"Complete word"));

        info.inputType=android.text.InputType.TYPE_NULL;info.packageName="com.termux";
        start("hel");
        tap("Show typing keyboard");edgeTap("k","l");
        assertEquals("helk",field.toString());
        assertEquals(before,reads);

        info.inputType=1;info.packageName="test";
        start("");
        tap("Show typing keyboard");
        for(int i=0;i<12;i++){
            tap("h");tap("e");tap("l");waitFor("Complete word help");
            View old=find(view,"Complete word help");
            touch(old,MotionEvent.ACTION_DOWN,1,1);
            touch(old,MotionEvent.ACTION_CANCEL,1,1);
            assertTrue(field.toString().endsWith("hel"));
            tap("p");
            old.performClick();
            assertTrue(field.toString().endsWith("help"));
            tap("Space");
        }
        String beforeHide=field.toString();
        ime.onWindowHidden();
        idle(500);
        assertEquals(beforeHide,field.toString());
    }

    private static View openAI(){
        SettingsActivity activity=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root=activity.getWindow().getDecorView();
        root.findViewWithTag("On-device AI").performClick();
        return root;
    }
    private static boolean hasText(View view,String text){
        if(view instanceof android.widget.TextView){
            CharSequence value=((android.widget.TextView)view).getText();
            if(value!=null&&value.toString().contains(text))return true;
        }
        if(view instanceof ViewGroup){
            ViewGroup container=(ViewGroup)view;
            for(int i=0;i<container.getChildCount();i++)if(hasText(container.getChildAt(i),text))return true;
        }
        return false;
    }
    @Test public void automaticIntegrityAndSeparateRepair()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        ModelStore store=new ModelStore(ime);
        LanguageSettings config=new LanguageSettings(ime,store.prefs);
        LanguageModel model=LanguageModel.GEMMA;
        config.prefs.edit().putString(LanguageSettings.SELECT,model.name()).apply();
        View root=openAI();
        assertTrue(hasText(root,"Not downloaded"));
        assertFalse(hasText(root,"Verify / repair"));
        assertFalse(config.files.any(model));

        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        root=openAI();
        // The verifier updates preferences before posting the UI refresh. Advancing the
        // paused looper once cannot guarantee the worker has posted its last callback.
        for(int i=0;i<200&&(!config.ready(model)||!hasText(root,"Ready"));i++){idle(50);Thread.sleep(25);}
        idle(100);
        assertTrue(config.ready(model));
        assertTrue(hasText(root,"Ready"));
        assertTrue(hasText(root,"Repair"));
        assertTrue(hasText(root,"Remove"));
        assertFalse(hasText(root,"Verify / repair"));

        long stamp=config.files.path(model).lastModified();
        try(java.io.RandomAccessFile bad=new java.io.RandomAccessFile(config.files.path(model),"rw")){
            bad.seek(32);bad.write(bad.read()^0x01);
        }
        assertTrue(config.files.path(model).setLastModified(stamp+5000));
        assertFalse(config.ready(model));
        root=openAI();
        for(int i=0;i<200&&(!config.damaged(model)||!hasText(root,"File damaged"));i++){idle(50);Thread.sleep(25);}
        idle(100);
        assertTrue(config.damaged(model));
        assertTrue(hasText(root,"File damaged"));
        assertTrue(hasText(root,"Repair"));
        assertTrue(hasText(root,"Remove"));

        Files.write(store.path(store.vad).toPath(),new byte[]{1});
        SettingsActivity activity=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        root=activity.getWindow().getDecorView();
        root.findViewWithTag("Languages").performClick();
        root.findViewWithTag("Manage model files").performClick();
        assertTrue(hasText(root,"File damaged"));
        root.findViewWithTag(store.shortFile(store.vad)).performClick();
        AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Repair",dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals("Remove",dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().contains("Repair"));
        assertEquals(1,store.path(store.vad).length()); // Repair requires confirmation.
    }
}
