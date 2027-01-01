package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk={34,35},manifest=Config.NONE,qualifiers="w360dp-h720dp-xhdpi")
public class SettingsDependenciesTest {
    private static void idle(){ShadowLooper.idleMainLooper(600,TimeUnit.MILLISECONDS);}
    @Before public void loadAssets()throws Exception{catalog();}
    static void catalog()throws Exception{
        // Robolectric's native asset shadow expects a ZIP even for a directory.
        // Supply only the checked-in speech catalog, no packaged app or models.
        java.io.File archive=java.io.File.createTempFile("catalog",".zip");
        try(var zip=new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(archive))){
            zip.putNextEntry(new java.util.zip.ZipEntry("assets/catalog.json"));
            java.nio.file.Files.copy(java.nio.file.Path.of("app/src/main/assets/catalog.json"),zip);
            zip.closeEntry();
        }
        ReflectionHelpers.callInstanceMethod(RuntimeEnvironment.getApplication().getAssets(),"addAssetPath",
                ReflectionHelpers.ClassParameter.from(String.class,archive.getAbsolutePath()));
        archive.deleteOnExit();
        try(var stream=RuntimeEnvironment.getApplication().getAssets().open("catalog.json")){assertTrue(stream.read()>0);}
    }
    static void shot(Activity a,String name)throws Exception{
        String out=System.getProperty("settings.shots","");
        if(out.isEmpty()||Build.VERSION.SDK_INT!=35)return;
        View v=a.getWindow().getDecorView();
        var image=android.graphics.Bitmap.createBitmap(v.getWidth(),v.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        v.draw(new android.graphics.Canvas(image));
        try(var stream=new java.io.FileOutputStream(new java.io.File(out,name+".png"))){
            assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,stream));
        }
        image.recycle();
    }
private final Application app=RuntimeEnvironment.getApplication();
    private final SharedPreferences prefs=app.getSharedPreferences("keyboard",0);
    private org.robolectric.android.controller.ActivityController<SettingsActivity> open(String page){
        var c=Robolectric.buildActivity(SettingsActivity.class,new Intent(app,SettingsActivity.class)
                .putExtra("page",page)).setup();
        c.windowFocusChanged(true);idle();
        return c;
    }
    private View row(Activity a,String title){return a.getWindow().getDecorView().findViewWithTag(title);}
    private void tap(Activity a,String title){
        View v=row(a,title);
        assertNotNull(title,v);assertTrue(title,v.isShown()&&v.isEnabled()&&v.performClick());idle();
    }
    private void hidden(Activity a,String title){
        View v=row(a,title);
        if(v!=null){assertFalse(title,v.isShown());assertFalse(title,v.isEnabled());}
    }
    private ListView picker(View v){
        if(v instanceof ListView)return (ListView)v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                ListView list=picker(g.getChildAt(i));if(list!=null)return list;
            }
        }
        return null;
    }
    @Test public void freshAndUpgrade()throws Exception{
        var c=open("languages");Activity a=c.get();
        ModelStore store=new ModelStore(app);
        assertEquals(java.util.List.of("en"),store.speech());
        assertEquals("en",store.language());
        assertEquals("en",prefs.getString("typingLayouts",""));
        assertEquals(java.util.List.of("en"),store.speechMode().routes());
        assertNotNull(row(a,"Manage model files"));assertNotNull(row(a,"Manage typing dictionaries"));
        tap(a,"Typing layouts");
        AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        ListView languages=picker(dialog.getWindow().getDecorView());
        assertEquals(1,languages.getCheckedItemCount());
        ListAdapter adapter=languages.getAdapter();
        int unavailable=0;
        for(int i=0;i<adapter.getCount();i++){
            if(adapter.getItem(i).toString().contains("no verified dictionary")){
                assertFalse(adapter.isEnabled(i));assertFalse(adapter.getView(i,null,languages).isEnabled());
                unavailable++;
            }
        }
        assertTrue(unavailable>0);
        dialog.dismiss();
        c.pause().stop().destroy();
        prefs.edit().clear().putString("typingLayouts","fa,en,fr").putString("typingActive","fa")
                .putString("speechLanguages","fa,en").putString("voiceLanguage","fa").apply();
        store=new ModelStore(app);
        assertEquals("fa,en,fr",prefs.getString("typingLayouts",""));
        assertEquals("fa",prefs.getString("typingActive",""));
        assertEquals(java.util.List.of("fa","en"),store.speech());
        assertEquals("fa",store.language());
        prefs.edit().clear().putBoolean("persianText",true).apply();
        new ModelStore(app);
        assertEquals("en,fa",prefs.getString("typingLayouts",""));
    }
    @Test public void legacyFilesAndStaleDownloadCompletion()throws Exception{
        var initial=new ModelStore(app);
        var pack=initial.choices("fa").get(0);
        sparse(initial.path(pack),pack.size);
        long stamp=initial.path(pack).lastModified();
        prefs.edit().clear().putLong("checkedSpeech."+pack.hash,stamp).apply();
        var upgraded=new ModelStore(app);
        assertEquals("fa",upgraded.language());
        assertTrue(upgraded.checked(pack));
        assertEquals(stamp,upgraded.path(pack).lastModified());
        assertEquals("en,fa",prefs.getString("typingLayouts",""));
        var starting=java.util.List.of("en","fa");
        String request=DownloadService.typing(starting,java.util.List.of("en","fa","hr"));
        DownloadService.finishTypingSelection(app,request);
        assertEquals("en,fa",prefs.getString("typingLayouts","")); // No verified Croatian pack.
        String delayed=DownloadService.typing(starting,java.util.List.of("fa"),"fa");
        prefs.edit().putString("typingLayouts","fr,en").putString("typingActive","fr").apply();
        DownloadService.finishTypingSelection(app,delayed);
        assertEquals("fr,en",prefs.getString("typingLayouts",""));
        assertEquals("fr",prefs.getString("typingActive",""));
        prefs.edit().putString("typingLayouts","en,fa").apply();
        DownloadService.finishTypingSelection(app,delayed);
        assertEquals("fa",prefs.getString("typingLayouts",""));
        assertEquals("fa",prefs.getString("typingActive",""));
    }
    @Test public void groupsAndTheme()throws Exception{
        prefs.edit().putInt("theme",2).apply();
        var c=open("voice");Activity a=c.get();
        hidden(a,"Show over other apps");hidden(a,"Parallel speech recognition");
        assertTrue(row(a,"Open voice note").isEnabled());
        SettingsUi ui=ReflectionHelpers.getField(a,"ui");
        ScrollView scroll=(ScrollView)ui.body.getParent();
        scroll.fullScroll(View.FOCUS_DOWN);idle();shot(a,"voice-off");
        tap(a,"Voice note orb");assertTrue(row(a,"Show over other apps").isEnabled());
        scroll.fullScroll(View.FOCUS_DOWN);idle();shot(a,"voice-on");
        tap(a,"Voice note orb");hidden(a,"Show over other apps");
        row(a,"Show over other apps").performClick();
        assertNull(Shadows.shadowOf(app).getNextStartedActivity());
        tap(a,"Open voice note");
        assertEquals(VoiceNoteActivity.class.getName(),Shadows.shadowOf(app).getNextStartedActivity().getComponent().getClassName());
        a.onBackPressed();tap(a,"Clipboard");tap(a,"Clipboard actions");hidden(a,"Recent history");
        tap(a,"Clipboard actions");tap(a,"Recent history");assertTrue(prefs.getBoolean(ClipHistory.KEY,false));
        a.onBackPressed();tap(a,"About");hidden(a,"Use alternate microphone source");
        tap(a,"Developer mode");tap(a,"Use alternate microphone source");tap(a,"Developer mode");
        hidden(a,"Show last capture diagnostics");
        a.onBackPressed();tap(a,"Theme");
        prefs.edit().putString(KeyboardDesign.STYLE,"HIGH_CONTRAST").apply();hidden(a,"Key borders");
        prefs.edit().putString(KeyboardDesign.STYLE,"CLASSIC").apply();tap(a,"Key borders");
        c.pause().stop().destroy();
    }
    private static void sparse(java.io.File file,long bytes)throws Exception{
        try(var placeholder=new java.io.RandomAccessFile(file,"rw")){placeholder.setLength(bytes);}
    }
    @Test public void activeVerifiedOnly()throws Exception{
        var s=new LanguageSettings(app,prefs);
        var m=LanguageModel.GEMMA;
        prefs.edit().putBoolean(LanguageSettings.ENABLE,true).putBoolean(LanguageSettings.TOUCH_ASSIST,true).apply();
        var c=open("ai");Activity a=c.get();
        for(String title:new String[]{"Writing tools","Keep model in memory","AI assist for adjacent keys",
                "AI assist for word autocorrection","Adjacent key strictness slider"})hidden(a,title);
        assertFalse(s.enabled(LanguageSettings.ENABLE));
        tap(a,"Word suggestions");assertTrue(s.enabled(LanguageSettings.PREDICT));
        tap(a,"Adjacent key correction");
        assertTrue(row(a,"Adjacent key strictness slider").isEnabled());
        shot(a,"ai-local");
        tap(a,"Download");
        AlertDialog confirm=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        confirm.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        assertFalse(DownloadService.busy());assertFalse(s.files.any(m));
        sparse(s.files.path(m),m.bytes);
        assertFalse(s.activate(m));assertTrue(s.checkNeeded(m));
        s.checked(m,true);idle();hidden(a,"Writing tools");
        tap(a,"Use model");assertTrue(s.enabled(LanguageSettings.ENABLE));
        assertTrue(s.enabled(LanguageSettings.TOUCH_ASSIST));
        tap(a,"Keep model in memory");assertTrue(s.enabled(LanguageSettings.WARM));
        tap(a,"Adjacent key correction");hidden(a,"AI assist for adjacent keys");
        assertFalse(s.enabled(LanguageSettings.TOUCH_ASSIST));
        assertTrue(prefs.getBoolean(LanguageSettings.TOUCH_ASSIST,false));
        tap(a,"Word autocorrection");tap(a,"AI assist for word autocorrection");
        assertTrue(s.enabled(LanguageSettings.SPELL_ASSIST));
        prefs.edit().putLong("ai.damaged."+m.sha,s.files.path(m).lastModified()).apply();idle();
        hidden(a,"Writing tools");assertFalse(s.enabled(LanguageSettings.WARM));assertNotNull(row(a,"Repair"));
        s.checked(m,true);idle();assertTrue(row(a,"Writing tools").isShown());
        s.remove(m);idle();hidden(a,"Writing tools");assertNotNull(row(a,"Download"));
        c.pause().stop().destroy();
    }
    @Test public void parallelNeedsCompatibleVerifiedSpeechWithOrWithoutAI()throws Exception{
        var store=new ModelStore(app);
        var c=open("voice");Activity a=c.get();
        String title="Parallel speech recognition";hidden(a,title);
        store.selectSpeech(java.util.List.of("en","fa"));idle();hidden(a,title);
        for(var p:store.plan().files){
            sparse(store.path(p),p.size);
            prefs.edit().putLong("checkedSpeech."+p.hash,store.path(p).lastModified()).apply();
        }
        idle();tap(a,title);assertTrue(ParallelPolicy.enabled(store));
        store.delete(store.vad);idle();hidden(a,title);assertFalse(ParallelPolicy.enabled(store));
        c.pause().stop().destroy();
    }
}
