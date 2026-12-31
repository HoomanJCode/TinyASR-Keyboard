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
import java.util.concurrent.TimeUnit;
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
        if(v.getContentDescription()!=null&&v.getContentDescription().toString().startsWith(name))return v;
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
        for(String tag:new String[]{"Writing tools","Next-word suggestions","Keep model in memory"})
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
        view=(ViewGroup)ime.onCreateInputView();
        info=new EditorInfo();info.inputType=1;info.imeOptions=EditorInfo.IME_ACTION_SEND;info.packageName="test";
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        InputConnection ic=new BaseInputConnection(view,true){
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
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert dictionary word به");
        View pair=find(view,"Insert dictionary word به");
        assertTrue(((android.widget.TextView)pair).getText().toString().contains("واژه‌نامه"));
        waitFor("Insert word");
        assertSame(pair,find(view,"Insert dictionary word به"));
        assertTrue(((ViewGroup)pair.getParent()).getChildCount()<=3);
        assertEquals("با توجه ",field.toString());
        tap("Insert dictionary word به");assertEquals("با توجه به",field.toString());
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
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(250);
        assertNull(find(view,"Insert dictionary word"));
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
}
