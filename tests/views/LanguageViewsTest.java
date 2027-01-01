package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.*;
import android.content.*;
import android.content.ClipboardManager;
import android.text.*;
import android.widget.PopupMenu;
import android.view.*;
import android.view.inputmethod.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;

import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Exercise the actual SettingsActivity and input view with the real CPU JNI bridge and synthetic text. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LanguageViewsTest {
    private WritingService writingService;
    @Before public void connectWritingService(){
        android.app.Application app=RuntimeEnvironment.getApplication();
        writingService=Robolectric.buildService(WritingService.class).create().get();
        Intent intent=new Intent(app,WritingService.class);
        Shadows.shadowOf(app).setComponentNameAndServiceForBindServiceForIntent(intent,
                intent.getComponent(),writingService.onBind(intent));
    }
    @After public void disconnectWritingService(){writingService.onDestroy();}
    private KeyboardService ime;
    private ViewGroup view;
    private EditorInfo info;
    private Editable field=new SpannableStringBuilder();
    private int sends,reads;
    @Test public void userBackupUsesLocalPickerAndPreservesExistingLearnedWords() throws Exception {
        SettingsActivity activity=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        ModelStore store=new ModelStore(activity);
        var prefs=store.prefs;
        prefs.edit().putInt("height",55).putString(KeyboardDesign.STYLE,"SOFT")
                .putString("typingLayouts","en,fa")
                .putBoolean(ParallelSpeech.PREF,true)
                .putString(PersonalWords.DATA,"en good night 3\nfr * bonjour 5\n")
                .putString(LanguageSettings.SELECT,"offline-model-reference")
                .putString("clipboardSecrets","excluded-example").apply();
        byte[] settingsOnly=KeyboardBackup.encode(prefs,store.languages(),false);
        var noWords=KeyboardBackup.decode(new java.io.ByteArrayInputStream(settingsOnly),store.languages());
        assertNull(noWords.words);
        assertFalse(noWords.settings.containsKey(LanguageSettings.SELECT));
        assertFalse(noWords.settings.containsKey("clipboardSecrets"));
        assertEquals(true,noWords.settings.get(ParallelSpeech.PREF));

        View settings=activity.getWindow().getDecorView();
        assertTrue(settings.findViewWithTag("Preferences").performClick());
        assertTrue(settings.findViewWithTag("Export keyboard backup").performClick());
        AlertDialog export=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        export.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle(30);
        var shadow=Shadows.shadowOf(activity);
        var request=shadow.getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_CREATE_DOCUMENT,request.intent.getAction());
        assertTrue(request.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
        android.net.Uri saved=android.net.Uri.parse("content://testing/local-keyboard-backup");
        java.io.ByteArrayOutputStream exported=new java.io.ByteArrayOutputStream();
        Shadows.shadowOf(activity.getContentResolver()).registerOutputStream(saved,exported);
        shadow.callOnActivityResult(request.requestCode,Activity.RESULT_OK,new Intent().setData(saved));
        for(int i=0;i<150&&exported.size()==0;i++){idle(10);Thread.sleep(5);}
        assertTrue(exported.size()>0);
        var document=KeyboardBackup.decode(new java.io.ByteArrayInputStream(exported.toByteArray()),store.languages());
        assertEquals(2,document.words.size());
        assertEquals(55,document.settings.get("height"));

        prefs.edit().putInt("height",42).putString(PersonalWords.DATA,
                "en good night 7\nen local entry 9\n").apply();
        idle(30);
        assertTrue(settings.findViewWithTag("Restore keyboard backup").performClick());
        idle(20);
        request=shadow.getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,request.intent.getAction());
        Shadows.shadowOf(activity.getContentResolver()).registerInputStream(saved,
                new java.io.ByteArrayInputStream(exported.toByteArray()));
        shadow.callOnActivityResult(request.requestCode,Activity.RESULT_OK,new Intent().setData(saved));
        AlertDialog restore=null;
        for(int i=0;i<150;i++){
            idle(10);Thread.sleep(5);
            var dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            if(dialog!=export&&dialog!=null&&dialog.isShowing()){restore=dialog;break;}
        }
        assertNotNull(restore);
        assertEquals(42,prefs.getInt("height",0));
        restore.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle(30);
        assertEquals(55,prefs.getInt("height",0));
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en good night 7"));
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en local entry 9"));
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("fr * bonjour 5"));
        KeyboardBackup.apply(prefs,document,true);
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en good night 3"));
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en local entry 9"));
        assertEquals("offline-model-reference",prefs.getString(LanguageSettings.SELECT,""));

        var malicious=new org.json.JSONObject().put("format","tinyasr-keyboard-settings").put("version",1)
                .put("settings",new org.json.JSONObject().put("height",64))
                .put("learnedWords",new org.json.JSONObject().put("en * 123456",1));
        try{
            KeyboardBackup.decode(new java.io.ByteArrayInputStream(malicious.toString().getBytes(
                    java.nio.charset.StandardCharsets.UTF_8)),store.languages());
            fail("A numeric secret is not a learned word");
        }catch(java.io.IOException expected){}
        assertEquals(55,prefs.getInt("height",0));
        assertFalse(prefs.getString(PersonalWords.DATA,"").contains("123456"));
        try{
            KeyboardBackup.decode(new java.io.ByteArrayInputStream(new byte[KeyboardBackup.BYTE_LIMIT+1]),store.languages());
            fail("Oversized backups must be rejected");
        }catch(java.io.IOException expected){}
    }

    @Test public void persianVariantsUseExistingKeysAndSymbolLayer() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingActive","fa").putString(KeyboardDesign.LAYOUT,"SPACIOUS").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");
        typeKeys("یک");
        assertTrue(find(view,"Period").performLongClick());
        assertEquals("یک\u200c",field.toString());
        assertTrue(find(view,"ا").performLongClick());
        tap("آ");
        assertEquals("یک\u200cآ",field.toString());
        tap("Numbers and symbols");
        tap("؟");
        assertEquals("یک\u200cآ؟",field.toString());
    }
    @Test public void forgettingLearnedSuggestionOnlyChangesTheCurrentLanguage() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT,true).putString(PersonalWords.DATA,
                "en good zorple 3\nen zorple world 2\nen * zorple 1\nen # my good zorple 5\n"
                +"en good night 2\nfr good zorple 4\n").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("good ");
        waitFor("Insert word zorple");
        assertTrue(find(view,"Insert word zorple").performLongClick());
        PopupMenu popup=org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu();
        assertNotNull(popup);
        assertEquals("Forget this word",popup.getMenu().getItem(0).getTitle().toString());
        org.robolectric.shadows.ShadowPopupMenu shadow=org.robolectric.shadow.api.Shadow.extract(popup);
        assertTrue(shadow.getOnMenuItemClickListener().onMenuItemClick(popup.getMenu().getItem(0)));
        idle(100);
        assertEquals("good ",field.toString());
        assertNull(find(view,"Insert word zorple"));
        PersonalWords words=new PersonalWords(prefs);
        assertEquals(List.of("night"),words.next("en","good"));
        assertEquals(List.of("zorple"),words.next("fr","good"));
        assertFalse(words.protectedSpelling("en","zorple"));
        start("zorp");
        assertNull(find(view,"Complete word zorple"));
    }

    @Test public void clipboardHistoryDefendsItsInMemoryBoundary() {
        ClipHistory history=new ClipHistory();
        long now=System.currentTimeMillis();
        history.remember(now,"Code 123456","masked");
        history.remember(now,"Use https://example.test/reset/abcd","masked");
        assertTrue(history.matching(InputType.TYPE_CLASS_TEXT,0).isEmpty());
        history.remember(now,"a public note","a public note");
        history.remember(now,"another public note","another public note");
        assertEquals(2,history.matching(InputType.TYPE_CLASS_TEXT,0).size());
        assertEquals(0,history.prune(now+ClipHistory.TTL));
        assertTrue(history.matching(InputType.TYPE_CLASS_TEXT,0).isEmpty());
    }
    @Test @Config(shadows=ViewsTest.PickerShadow.class)
    public void spaceAndLanguageGesturesUseDistinctActions() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingLayouts","en,fa").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        var picker=(ViewsTest.PickerShadow)org.robolectric.shadow.api.Shadow.extract(
                ime.getSystemService(android.view.inputmethod.InputMethodManager.class));
        List<Integer> moves=new java.util.ArrayList<>();
        ic=new InputConnectionWrapper(ic,false){
            @Override public boolean sendKeyEvent(KeyEvent event){
                if(event.getAction()==KeyEvent.ACTION_DOWN){
                    int direction=event.getKeyCode();
                    moves.add(direction);
                    int at=Selection.getSelectionStart(field);
                    // Model the editor's visual navigation for this synthetic ASCII prefix.
                    Selection.setSelection(field,Math.max(0,Math.min(field.length(),
                            at+(direction==KeyEvent.KEYCODE_DPAD_LEFT?-1:1))));
                }
                return true;
            }
        };
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        for(String locale:new String[]{"en","fa"}){
            prefs.edit().putString("typingActive",locale).putString(KeyboardDesign.LAYOUT,
                    locale.equals("en")?"SPACIOUS":"COMPACT").apply();
            start("abc");
            tapWithoutWaiting("Space");
            assertEquals("abc ",field.toString());
            float[] at=keyCenter("Space",720);
            long down=android.os.SystemClock.uptimeMillis();
            dispatchGesture(down,down,MotionEvent.ACTION_DOWN,at[0],at[1]);
            dispatchGesture(down,down+35,MotionEvent.ACTION_MOVE,at[0]-54,at[1]);
            dispatchGesture(down,down+70,MotionEvent.ACTION_UP,at[0]-54,at[1]);
            assertEquals("abc ",field.toString());
            assertEquals(KeyEvent.KEYCODE_DPAD_LEFT,moves.get(moves.size()-1).intValue());
            assertTrue(Selection.getSelectionStart(field)<field.length());
            down=android.os.SystemClock.uptimeMillis();
            dispatchGesture(down,down,MotionEvent.ACTION_DOWN,at[0],at[1]);
            dispatchGesture(down,down+ViewConfiguration.getLongPressTimeout()+30,MotionEvent.ACTION_UP,at[0],at[1]);
            assertEquals("abc ",field.toString());
            down=android.os.SystemClock.uptimeMillis();
            dispatchGesture(down,down,MotionEvent.ACTION_DOWN,at[0],at[1]);
            dispatchGesture(down,down+30,MotionEvent.ACTION_MOVE,at[0]+8,at[1]-34);
            dispatchGesture(down,down+55,MotionEvent.ACTION_UP,at[0]+8,at[1]-34);
            assertEquals("abc ",field.toString());
            assertEquals(locale, prefs.getString("typingActive",""));
            assertEquals(0,picker.requests);
        }
        float[] globe=keyCenter("Switch typing language",720);
        long pressed=android.os.SystemClock.uptimeMillis();
        dispatchGesture(pressed,pressed,MotionEvent.ACTION_DOWN,globe[0],globe[1]);
        idle(ViewConfiguration.getLongPressTimeout()+80);
        dispatchGesture(pressed,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,globe[0],globe[1]);
        idle(40);
        assertEquals(1,picker.requests);
        assertEquals("fa",prefs.getString("typingActive",""));
        tap("Switch typing language");
        assertEquals("en",prefs.getString("typingActive",""));
        assertEquals(1,picker.requests);
        info.inputType=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        start("");
        assertNull(find(view,"Switch typing language"));
        assertEquals(1,picker.requests);
    }

    private void dispatchGesture(long down,long when,int action,float x,float y){
        MotionEvent event=MotionEvent.obtain(down,when,action,x,y,0);
        try{view.dispatchTouchEvent(event);}finally{event.recycle();}
    }
    private int keyHeight(String name){
        keyCenter(name,720);
        return find(view,name).getHeight();
    }

    @Test public void layoutAndStyleRemainIndependentInLiveInputAndSettingsPreview() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.TOUCH,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");
        int original=keyHeight("q");
        assertEquals(96,original);

        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View settingsRoot=settings.getWindow().getDecorView();
        assertTrue(settingsRoot.findViewWithTag("Theme").performClick());
        View design=find(settingsRoot,"Keyboard preview");
        assertNotNull(design);
        assertTrue(find(settingsRoot,"Preview in فارسی").performClick());
        assertTrue(design.getContentDescription().toString().contains("فارسی"));
        assertTrue(find(settingsRoot,"Preview in English").performClick());
        assertTrue(design.getContentDescription().toString().contains("English"));
        assertTrue(settingsRoot.findViewWithTag("Typing layout").performClick());
        AlertDialog choice=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        choice.getListView().performItemClick(null,KeyboardDesign.Geometry.SPACIOUS.ordinal(),0);
        idle(50);
        assertEquals(KeyboardDesign.Geometry.SPACIOUS,KeyboardDesign.geometry(prefs));
        assertEquals(KeyboardDesign.Style.CLASSIC,KeyboardDesign.style(prefs));
        int roomy=keyHeight("q");
        int spaciousInset=view.getPaddingLeft();
        assertTrue(roomy>original);
        assertTrue(design.getContentDescription().toString().contains("Spacious layout"));

        assertTrue(settingsRoot.findViewWithTag("Key style").performClick());
        choice=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        choice.getListView().performItemClick(null,KeyboardDesign.Style.HIGH_CONTRAST.ordinal(),0);
        idle(50);
        assertTrue(design.getContentDescription().toString().contains("High Contrast keys"));
        assertEquals(roomy,keyHeight("q"));
        android.widget.TextView q=(android.widget.TextView)find(view,"q");
        assertEquals(0xff000000,q.getCurrentTextColor());
        var fill=(android.graphics.drawable.GradientDrawable)
                ((android.graphics.drawable.InsetDrawable)q.getBackground()).getDrawable();
        assertEquals(0xffffffff,fill.getColor().getDefaultColor());

        for(KeyboardDesign.Style preset:new KeyboardDesign.Style[]{KeyboardDesign.Style.SOFT,KeyboardDesign.Style.MINIMAL}){
            prefs.edit().putString(KeyboardDesign.STYLE,preset.name()).apply();
            assertEquals(roomy,keyHeight("q"));
            q=(android.widget.TextView)find(view,"q");
            fill=(android.graphics.drawable.GradientDrawable)
                    ((android.graphics.drawable.InsetDrawable)q.getBackground()).getDrawable();
            assertEquals(preset==KeyboardDesign.Style.SOFT?0xfffdfaff:0xfff7f9fa,fill.getColor().getDefaultColor());
        }
        prefs.edit().putString(KeyboardDesign.STYLE,KeyboardDesign.Style.HIGH_CONTRAST.name()).apply();

        prefs.edit().putString(KeyboardDesign.LAYOUT,KeyboardDesign.Geometry.COMPACT.name()).apply();
        assertTrue(keyHeight("q")<original);
        assertTrue(view.getPaddingLeft()<spaciousInset);
        assertEquals(KeyboardDesign.Style.HIGH_CONTRAST,KeyboardDesign.style(prefs));
        touchKey("q",null);
        assertEquals("q",field.toString());

        prefs.edit().putString("typingActive","fa").apply();
        start("سلا");
        typeKeys("ک");
        touchKey("Space",null);
        assertEquals("سلام ",field.toString());
        touchKey("Delete",null);
        assertEquals("سلاک",field.toString());

        tap("Show voice pad");
        int voice=keyHeight("Full stop");
        prefs.edit().putString(KeyboardDesign.LAYOUT,KeyboardDesign.Geometry.SPACIOUS.name()).apply();
        assertEquals(voice,keyHeight("Full stop"));
        info.inputType=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        start("");
        int keypad=keyHeight("1");
        prefs.edit().putString(KeyboardDesign.LAYOUT,KeyboardDesign.Geometry.COMPACT.name()).apply();
        assertEquals(keypad,keyHeight("1"));
        float[] digit=keyCenter("1",720);
        touch(view,MotionEvent.ACTION_DOWN,digit[0],digit[1]);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_CANCEL,digit[0],digit[1]);
    }
    private Object prepareCorrectionReview() throws Exception {
        start("sometihng");
        waitFor("Complete word something");
        touchKey("Space",null);
        assertEquals("something ",field.toString());
        Object review=ReflectionHelpers.callInstanceMethod(ime,"captureCorrectionReview");
        assertNotNull(review);
        ReflectionHelpers.setField(ime,"correctionReview",review);
        return review;
    }

    private void deliverCorrectionReview(Object review,String answer){
        ReflectionHelpers.callInstanceMethod(ime,"finishCorrectionReview",
                ReflectionHelpers.ClassParameter.from(review.getClass(),review),
                ReflectionHelpers.ClassParameter.from(String.class,answer));
    }

    @Test public void optionalModelCanOnlyVetoAnUnchangedSpaceCorrection() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.AUTOCORRECT,true)
                .putBoolean(LanguageSettings.PREDICT,true)
                .putBoolean(PersonalWords.LEARN,false).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        Object review=prepareCorrectionReview();
        deliverCorrectionReview(review,"ORIGINAL");
        assertEquals("sometihng ",field.toString());
        touchKey("Delete",null);
        assertEquals("sometihng",field.toString());

        for(String answer:new String[]{"CORRECTION","UNSURE","ORIGINAL: replace the whole phrase"}){
            review=prepareCorrectionReview();
            deliverCorrectionReview(review,answer);
            assertEquals("something ",field.toString());
        }
        touchKey("Delete",null);
        assertEquals("sometihng",field.toString());

        review=prepareCorrectionReview();
        touchKey("x",null);
        deliverCorrectionReview(review,"ORIGINAL");
        assertEquals("something x",field.toString());

        review=prepareCorrectionReview();
        selectForCorrection(4,4);
        selectForCorrection(10,10);
        deliverCorrectionReview(review,"ORIGINAL");
        assertEquals("something ",field.toString());

        review=prepareCorrectionReview();
        idle(620);
        deliverCorrectionReview(review,"ORIGINAL");
        assertEquals("something ",field.toString());

        review=prepareCorrectionReview();
        start("other field");
        deliverCorrectionReview(review,"ORIGINAL");
        assertEquals("other field",field.toString());
    }
    @Test public void clipboardEntitiesMatchEditorAndSensitiveCodeStaysTransient() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(ClipHistory.KEY,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                EditorInfo.IME_ACTION_NONE,null);
        start("");
        String message="Call: +44 20 7946 0958. See https://example.test/help. Contact support@example.test";
        copyForKeyboard(ClipData.newPlainText("sample",message));
        assertNull(find(view,"Insert copied phone number"));
        assertNull(find(view,"Insert copied link"));
        tap("Insert copied email address");
        assertEquals("support@example.test",field.toString());

        attachRealEditor(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,
                EditorInfo.IME_ACTION_NONE,null);
        start("");
        copyForKeyboard(ClipData.newPlainText("sample",message));
        assertNull(find(view,"Insert copied email address"));
        tap("Insert copied link");
        assertEquals("https://example.test/help",field.toString());

        attachRealEditor(InputType.TYPE_CLASS_NUMBER,EditorInfo.IME_ACTION_NONE,null);
        start("");
        ClipData login=ClipData.newPlainText("sample","Login code: ۱۲۳-۴۵۶. Security code: 123456.");
        copyForKeyboard(login);
        View code=find(view,"Insert copied verification code");
        assertNotNull(code);
        assertEquals("123456",((android.widget.TextView)code).getText().toString());
        tap("Insert copied verification code");
        assertEquals("123456",field.toString());
        assertFalse(prefs.contains(PersonalWords.DATA));
        ClipHistory history=ReflectionHelpers.getField(ime,"history");
        assertTrue(history.matching(InputType.TYPE_CLASS_TEXT,0).isEmpty());

        android.os.PersistableBundle sensitive=new android.os.PersistableBundle();
        sensitive.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
        login.getDescription().setExtras(sensitive);
        copyForKeyboard(login);
        assertNull(find(view,"Insert copied verification code"));
        assertNotNull(find(view,"Insert masked clipboard item"));
        assertEquals("123456",field.toString());
    }
    @Test public void contextualRankingAfterSpaceAndInsidePrefix() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT,true)
                .putString(PersonalWords.DATA,"en morning clock 20\n").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);

        start("");
        typeKeys("good");touchKey("Space",null);
        typeKeys("morning");touchKey("Space",null);
        typeKeys("scout");touchKey("Space",null);
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en # good morning scout 1"));
        start("good morning ");
        waitFor("Insert word scout");
        android.widget.LinearLayout strip=suggestionStrip();
        assertNotNull(find(strip.getChildAt(0),"Insert word scout"));
        assertNotNull(find(strip.getChildAt(1),"Insert word clock"));
        start("good morning sc");
        waitFor("Complete word scout");
        assertNotNull(find(suggestionStrip().getChildAt(0),"Complete word scout"));
        tap("Complete word scout");
        assertEquals("good morning scout ",field.toString());

        prefs.edit().putString("typingActive","fa").putBoolean(LanguageSettings.AUTOCORRECT,false).apply();
        start("سلام");
        touchKey("Space",null);
        waitFor("Insert dictionary word و");
        assertEquals("سلام ",field.toString());
        tap("Numbers and symbols");
        tap("؟");
        assertEquals("سلام ؟",field.toString());
    }
    @Test public void rejectedReplacementDoesNotConsumeOriginalWordOrDuplicateSpace() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.AUTOCORRECT,true)
                .putBoolean(LanguageSettings.PREDICT,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        InputConnection actual=ic;
        for(boolean appliedButReportedFailed:new boolean[]{false,true}){
            start("sometihng");
            waitFor("Complete word something");
            int[] attempts={0};
            ic=new InputConnectionWrapper(actual,false){
                @Override public boolean commitText(CharSequence text,int cursor){
                    if(text.toString().equals("something ")){
                        attempts[0]++;
                        if(appliedButReportedFailed)super.commitText(text,cursor);
                        return false;
                    }
                    return super.commitText(text,cursor);
                }
            };
            ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
            touchKey("Space",null);
            assertEquals(1,attempts[0]);
            assertEquals(appliedButReportedFailed?"something ":"sometihng ",field.toString());
            ic=actual;
            ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        }
        start("sometihng");
        touchKey("Space",null);
        assertEquals("something ",field.toString());
        touchKey("Delete",null);
        assertEquals("sometihng",field.toString());
        assertTrue(new PersonalWords(prefs).protectedSpelling("en","sometihng"));
        start("sometihng");
        touchKey("Space",null);
        assertEquals("sometihng ",field.toString());
        prefs.edit().putBoolean(PersonalWords.LEARN,false).apply();
        start("sometihng");
        touchKey("Space",null);
        assertEquals("something ",field.toString());
    }
    private android.widget.LinearLayout suggestionStrip() {
        return ReflectionHelpers.getField(ime, "wordStrip");
    }

    private void assertSuggestionMode(View bar) {
        assertSame(bar, suggestionStrip().getParent());
        assertEquals(View.VISIBLE, suggestionStrip().getVisibility());
        assertNull(find(view, "Emoji"));
        assertNotNull(find(view, "Open tools"));
    }

    private void tapWithoutWaiting(String name) {
        float[] at = keyCenter(name, 720);
        touch(view, MotionEvent.ACTION_DOWN, at[0], at[1]);
        touch(view, MotionEvent.ACTION_UP, at[0], at[1]);
    }

    @Test public void suggestionStripStaysStableWhileRefreshing() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT, true)
                .putString(PersonalWords.DATA, "en help often 3\n")
                .putString("pins", "SETTINGS,EDIT,EMOJI,PASTE").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NONE, null);
        start("");
        assertNotNull(find(view, "Keyboard settings"));
        typeKeys("hel");
        waitFor("Complete word help");
        View staleChip = find(view, "Complete word help");
        View bar = (View) suggestionStrip().getParent();
        int height = bar.getHeight();

        tapWithoutWaiting("p");
        assertEquals("help", field.toString());
        assertSuggestionMode(bar);
        assertEquals(height, bar.getHeight());
        assertFalse(staleChip.isAttachedToWindow());
        staleChip.performClick();
        assertEquals("help", field.toString());
        idle(70);
        assertSuggestionMode(bar);

        tapWithoutWaiting("Space");
        assertSuggestionMode(bar);
        waitFor("Insert word often");
        tapWithoutWaiting("Delete");
        assertEquals("help", field.toString());
        assertSuggestionMode(bar);
        idle(80);

        for (int n = 0; n < 3; n++) {
            tapWithoutWaiting("z");
            assertSuggestionMode(bar);
        }
        idle(300);
        assertSuggestionMode(bar);
        assertNull(find(view, "Complete word"));
        assertEquals("helpzzz", field.toString());

        // Composing selection updates also clear stale candidates without switching modes.
        ime.onUpdateSelection(7, 7, 7, 7, 4, 7);
        assertSuggestionMode(bar);
        ime.onUpdateSelection(7, 7, 7, 7, -1, -1);
        idle(70);
        assertSuggestionMode(bar);

        tap("Open tools");
        assertNotNull(find(view, "Emoji"));
        tap("Close panel");
        assertSuggestionMode((View) suggestionStrip().getParent());
        tap("Show voice pad");
        assertNotNull(find(view, "Open tools"));
        assertNotNull(find(view, "Emoji"));
        tap("Show typing keyboard");
        assertSuggestionMode((View) suggestionStrip().getParent());

        copyForKeyboard(ClipData.newPlainText("test", "new clipboard content"));
        assertNotNull(find(view, "Paste recent clipboard item"));
        tap("Dismiss clipboard suggestion");
        assertSuggestionMode((View) suggestionStrip().getParent());
        ime.getSystemService(ClipboardManager.class).clearPrimaryClip();
        start("");
        assertNotNull(find(view, "Keyboard settings"));
    }

    @Test public void lateWordResultsCannotDisplaceANewerRequest() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT, true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NONE, null);
        start("hel");
        waitFor("Complete word help");
        Object old = ReflectionHelpers.getField(ime, "wordRequest");
        typeKeys("p");
        Object latest = ReflectionHelpers.getField(ime, "wordRequest");
        assertNotNull(latest);
        assertNotSame(old, latest);
        View bar = (View) suggestionStrip().getParent();
        ReflectionHelpers.setField(ime, "predicting", true);
        ReflectionHelpers.callInstanceMethod(ime, "finishPrediction",
                ReflectionHelpers.ClassParameter.from(old.getClass(), old),
                ReflectionHelpers.ClassParameter.from(String.class, "lo"));
        assertSame(latest, ReflectionHelpers.getField(ime, "wordRequest"));
        assertTrue((Boolean) ReflectionHelpers.getField(ime, "predicting"));
        assertSuggestionMode(bar);
        assertNull(find(view, "Complete word hello"));
        ReflectionHelpers.callInstanceMethod(ime, "finishPrediction",
                ReflectionHelpers.ClassParameter.from(latest.getClass(), latest),
                ReflectionHelpers.ClassParameter.from(String.class, ""));
        assertFalse((Boolean) ReflectionHelpers.getField(ime, "predicting"));
        assertSuggestionMode(bar);
        assertEquals("help", field.toString());
    }
    private android.graphics.drawable.Drawable previewBubble() {
        KeyPreview preview = ReflectionHelpers.getField(ime, "keyPreview");
        return ReflectionHelpers.getField(preview, "bubble");
    }

    private CharSequence previewGlyph() {
        android.text.StaticLayout label = ReflectionHelpers.getField(previewBubble(), "label");
        return label == null ? null : label.getText();
    }

    private float[] keyCenter(String name, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.AT_MOST));
        view.layout(0,0,width,view.getMeasuredHeight());
        View key = find(view,name);
        assertNotNull(name,key);
        android.graphics.Rect cell = new android.graphics.Rect();
        key.getDrawingRect(cell);
        view.offsetDescendantRectToMyCoords(key,cell);
        return new float[]{cell.exactCenterX(),cell.exactCenterY()};
    }

    private void capturePreview(String language) throws Exception {
        android.graphics.Bitmap frame = android.graphics.Bitmap.createBitmap(view.getWidth(),view.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(frame));
        android.graphics.Rect bounds = previewBubble().getBounds();
        assertEquals("Overlay is painted in the captured view",0xffeaf5ff,frame.getPixel(bounds.left+7,bounds.top+18));
        try {
            if (Boolean.getBoolean("tinyasr.capturePreview")) {
                Path destination = Paths.get("build","TinyASR-keypress-preview-"+language+".png");
                try (java.io.OutputStream output = Files.newOutputStream(destination)) {
                    assertTrue(frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output));
                }
            }
        } finally {
            frame.recycle();
        }
    }

    @Test public void keypressPreviewTracksRootTouchAndProtectsPrivateFields() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        prefs.edit().putInt("theme",BlueKeyboardTheme.ID).putBoolean("numberRow",false).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");
        float[] q = keyCenter("q",720);
        int height = view.getHeight();
        touch(view,MotionEvent.ACTION_DOWN,q[0],q[1]);
        assertEquals("q",previewGlyph().toString());
        assertEquals("",field.toString());
        assertEquals(height,view.getHeight());
        assertTrue(previewBubble().getBounds().left>=view.getPaddingLeft());
        capturePreview("en");

        touch(view,MotionEvent.ACTION_MOVE,q[0]+240,q[1]);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_CANCEL,q[0]+240,q[1]);
        assertEquals("",field.toString());

        typeKeys("hello");
        assertEquals("hello",field.toString());
        assertNull(previewGlyph());
        float[] delete=keyCenter("Delete",720);
        touch(view,MotionEvent.ACTION_DOWN,delete[0],delete[1]);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_CANCEL,delete[0],delete[1]);
        float[] space=keyCenter("Space",720);
        touch(view,MotionEvent.ACTION_DOWN,space[0],space[1]);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_CANCEL,space[0],space[1]);

        tap("Shift");
        float[] a=keyCenter("A",720);
        touch(view,MotionEvent.ACTION_DOWN,a[0],a[1]);
        assertEquals("A",previewGlyph().toString());
        touch(view,MotionEvent.ACTION_UP,a[0],a[1]);
        assertEquals("helloA",field.toString());
        assertNull(previewGlyph());

        tap("Numbers and symbols");
        float[] digit=keyCenter("1",720);
        touch(view,MotionEvent.ACTION_DOWN,digit[0],digit[1]);
        assertEquals("1",previewGlyph().toString());
        touch(view,MotionEvent.ACTION_UP,digit[0],digit[1]);
        idle(30);
        assertEquals("helloA1",field.toString());

        prefs.edit().putString("typingActive","fa").apply();
        start("");
        float[] persian=keyCenter("چ",786);
        touch(view,MotionEvent.ACTION_DOWN,persian[0],persian[1]);
        assertEquals("چ",previewGlyph().toString());
        assertTrue(previewBubble().getBounds().right<=view.getWidth()-view.getPaddingRight());
        capturePreview("fa");
        touch(view,MotionEvent.ACTION_UP,persian[0],persian[1]);
        idle(30);
        assertEquals("چ",field.toString());

        persian = keyCenter("چ",786);
        touch(view,MotionEvent.ACTION_DOWN,persian[0],persian[1]);
        assertNotNull(previewGlyph());
        prefs.edit().putBoolean(KeyPreview.ENABLED,false).apply();
        idle(20);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_CANCEL,persian[0],persian[1]);
        persian = keyCenter("چ",786);
        touch(view,MotionEvent.ACTION_DOWN,persian[0],persian[1]);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_UP,persian[0],persian[1]);
        idle(30);
        assertEquals("چچ",field.toString());

        prefs.edit().putBoolean(KeyPreview.ENABLED,true).apply();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        start("");
        touchKey("چ",null);
        assertNull(previewGlyph());
        persian = keyCenter("چ",720);
        touch(view,MotionEvent.ACTION_DOWN,persian[0],persian[1]);
        assertNull(previewGlyph());
        touch(view,MotionEvent.ACTION_CANCEL,persian[0],persian[1]);
        assertEquals("چ",field.toString());
    }
    @Test public void sensitiveClipboardPasteCannotSeedCorrectionLearning() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        attachRealEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NONE, null);
        start("");
        ClipData item = ClipData.newPlainText("synthetic", "zorplere");
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
        item.getDescription().setExtras(extras);
        copyForKeyboard(item);
        tap("Insert masked clipboard item");
        assertEquals("zorplere", field.toString());
        touchKey("Delete", null);
        typeKeys("n");
        touchKey("Space", null);
        assertEquals("zorplern ", field.toString());
        assertFalse(prefs.contains(PersonalWords.DATA));
    }
    private void selectForCorrection(int start, int end) {
        int previousStart = Selection.getSelectionStart(field);
        int previousEnd = Selection.getSelectionEnd(field);
        assertTrue(ic.setSelection(start, end));
        ime.onUpdateSelection(previousStart, previousEnd, start, end, -1, -1);
        idle(50);
    }

    @Test public void learnsSelectedAndRewrittenWordsThroughKeyboard() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT, true).putBoolean("developerMode", true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NONE, null);
        start("the zorpla later");
        selectForCorrection(4, 10);
        typeKeys("zorplen");
        assertEquals("the zorplen later", field.toString());
        assertFalse(prefs.contains(PersonalWords.DATA));
        selectForCorrection(field.length(), field.length());
        assertEquals("en * zorplen 1\n", prefs.getString(PersonalWords.DATA, ""));
        start("zorp");
        waitFor("Complete word zorplen, learned correction");
        tap("Complete word zorplen, learned correction");
        assertEquals("zorplen ", field.toString());

        start("a zorplen later");
        selectForCorrection(9, 9);
        touchKey("Delete", null);
        typeKeys("r");
        assertEquals("a zorpler later", field.toString());
        selectForCorrection(field.length(), field.length());
        assertEquals(java.util.List.of("zorpler", "zorplen"), new PersonalWords(prefs).completions("en", "zorp"));
        assertFalse(prefs.getString(PersonalWords.DATA,"").contains("zorpla "));
    }

    @Test public void persianCorrectionUsesGraphemeBoundariesAndNormalizedSuggestions() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        prefs.edit().putString("typingActive", "fa").putBoolean(LanguageSettings.PREDICT, true)
                .putBoolean("developerMode", true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NONE, null);
        start("این سارِ بعد");
        selectForCorrection(8, 8);
        touchKey("Delete", null);
        assertEquals("این سا بعد", field.toString());
        typeKeys("روک");
        assertEquals("این ساروک بعد", field.toString());
        selectForCorrection(field.length(), field.length());
        assertEquals(java.util.List.of("ساروک"), new PersonalWords(prefs).completions("fa", "سار"));
        start("سار");
        waitFor("Complete word ساروک, learned correction");
        tap("Complete word ساروک, learned correction");
        assertEquals("ساروک ", field.toString());
    }

    @Test public void correctionLearningHonorsPrivacyClearUndoAndEditorChanges() throws Exception {
        ime = Robolectric.buildService(KeyboardService.class).create().get();
        var prefs = new ModelStore(ime).prefs;
        attachRealEditor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NONE, null);
        start("zorpel");
        touchKey("Delete", null);
        typeKeys("n");
        assertEquals("zorpen", field.toString());
        touchKey("Space", null);
        assertEquals("zorpen ", field.toString());
        assertEquals("en * zorpen 1\n", prefs.getString(PersonalWords.DATA, ""));

        start("zorpel");
        touchKey("Delete", null);
        typeKeys("s");
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root = settings.getWindow().getDecorView();
        root.findViewWithTag("Preferences").performClick();
        root.findViewWithTag("Clear learned words").performClick();
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle(20);
        touchKey("Space", null);
        assertFalse(prefs.contains(PersonalWords.DATA));

        for (int scenario = 0; scenario < 7; scenario++) {
            prefs.edit().putBoolean(PersonalWords.LEARN, scenario != 0).apply();
            info.inputType = scenario == 1 ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD : 1;
            info.imeOptions = scenario == 2 ? EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : EditorInfo.IME_ACTION_NONE;
            info.packageName = scenario == 3 ? ime.getPackageName() : "test";
            info.privateImeOptions = scenario == 3 ? SettingsActivity.KEYBOARD_TEST_EDITOR : null;
            start("zorpel");
            selectForCorrection(0,6);
            typeKeys("zorpen");
            if (scenario == 4) {
                field.replace(0,field.length(),"replaced");
                Selection.setSelection(field,field.length());
            }
            if (scenario == 5) {
                ic = new InputConnectionWrapper(ic, false);
                ReflectionHelpers.setField(ime, "mStartedInputConnection", ic);
            }
            if (scenario == 6) {
                start("zorpel parvel");
                selectForCorrection(0, field.length());
                typeKeys("zorpen");
            }
            touchKey("Space",null);
            assertFalse("Scenario " + scenario, prefs.contains(PersonalWords.DATA));
        }

        prefs.edit().putBoolean(LanguageSettings.AUTOCORRECT, true).apply();
        info.inputType = 1;
        start("sometihng");
        for (int i = 0; i < 50; i++) { idle(20); Thread.sleep(5); }
        touchKey("Space", null);
        assertEquals("something ", field.toString());
        touchKey("Delete", null);
        assertEquals("sometihng", field.toString());
        touchKey("Space", null);
        assertTrue(new PersonalWords(prefs).protectedSpelling("en","sometihng"));
    }
    @Test public void speechRedeliveryInstallsVerifiedPartial()throws Exception{
        var app=RuntimeEnvironment.getApplication();
        ModelStore store=new ModelStore(app);
        Path fixture=Paths.get(".deps",store.vad.file);
        Assume.assumeTrue(Files.exists(fixture));
        assertEquals(store.vad.compressedHash,ModelStore.digest(fixture.toFile()));
        Files.copy(fixture,store.partial(store.vad).toPath());
        Files.write(store.path(store.vad).toPath(),new byte[]{70});
        String job=DownloadService.speech(java.util.Collections.singletonList(store.vad),false);
        DownloadService.start(app,job);
        Intent request=Shadows.shadowOf(app).getNextStartedService();
        // Android process death loses static fields while the persisted request and partial remain.
        ReflectionHelpers.setStaticField(DownloadService.class,"running","");
        DownloadService service=Robolectric.buildService(DownloadService.class).create().get();
        assertEquals(Service.START_REDELIVER_INTENT,service.onStartCommand(request,Service.START_FLAG_REDELIVERY,1));
        for(int i=0;i<200&&DownloadService.busy();i++){idle(30);Thread.sleep(15);}
        assertFalse(DownloadService.busy());
        assertTrue(DownloadService.status(app),store.checked(store.vad));
        assertEquals(store.vad.hash,ModelStore.digest(store.path(store.vad)));
        assertFalse(store.partial(store.vad).exists());
        long stamp=store.path(store.vad).lastModified();
        service.transfer(job,unused->fail("verified file must be reused"));
        assertEquals(stamp,store.path(store.vad).lastModified());
        service.onDestroy();
    }
    public static class SlowTransfer extends DownloadService {
        final CountDownLatch release=new CountDownLatch(1);
        volatile long from;
        @Override void transfer(String job,java.util.function.Consumer<String> progress)throws Exception{
            assertEquals(DownloadService.writing(LanguageModel.GEMMA,false),job);
            java.io.File part=new LanguageFiles(getNoBackupFilesDir()).partial(LanguageModel.GEMMA);
            byte[] bytes=new byte[512000];
            new java.util.Random(23).nextBytes(bytes);
            String hash=new java.math.BigInteger(1,java.security.MessageDigest.getInstance("SHA-256").digest(bytes)).toString(16);
            ModelTransfer.fetch(offset->{
                from=offset;
                return new java.net.HttpURLConnection(new java.net.URL("https://example.invalid")){
                    public boolean usingProxy(){return false;}
                    public void connect(){}
                    public void disconnect(){}
                    public int getResponseCode(){return offset==0?200:206;}
                    public String getHeaderField(String name){return "Content-Range".equals(name)?"bytes "+offset+"-511999/512000":null;}
                    public long getContentLengthLong(){return bytes.length-offset;}
                    public java.io.InputStream getInputStream(){
                        return new java.io.ByteArrayInputStream(bytes,(int)offset,bytes.length-(int)offset){
                            @Override public synchronized int read(byte[] b,int off,int n){
                                if(pos>=65536)try{release.await(30,TimeUnit.SECONDS);}
                                catch(InterruptedException e){Thread.currentThread().interrupt();return -1;}
                                return super.read(b,off,n);
                            }
                        };
                    }
                };
            },part,bytes.length,hash,progress);
        }
    }
    @Test public void foregroundDownloadSurvivesSettings()throws Exception{
        var app=RuntimeEnvironment.getApplication();
        var screen=Robolectric.buildActivity(SettingsActivity.class).setup();
        View root=screen.get().getWindow().getDecorView();
        root.findViewWithTag("On-device AI").performClick();
        assertFalse(DownloadService.busy());
        root.findViewWithTag("Download").performClick();
        AlertDialog prompt=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle(30);
        Intent request=Shadows.shadowOf(app).getNextStartedService();
        assertEquals(DownloadService.class.getName(),request.getComponent().getClassName());
        SlowTransfer service=Robolectric.buildService(SlowTransfer.class).create().get();
        assertEquals(Service.START_REDELIVER_INTENT,service.onStartCommand(request,0,1));
        for(int i=0;i<120&&!DownloadService.status(app).contains("%");i++){Thread.sleep(10);idle(20);}
        assertTrue(DownloadService.status(app),hasText(root,"12%"));
        screen.pause().stop().destroy();
        assertTrue(DownloadService.busy());
        assertTrue(Shadows.shadowOf(service).isLastForegroundNotificationAttached());
        Notification notification=app.getSystemService(NotificationManager.class).getActiveNotifications()[0].getNotification();
        assertEquals(12,notification.extras.getInt(Notification.EXTRA_PROGRESS));
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        new ModelStore(ime).prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");typeKeys("hel");waitFor("Complete word help");assertEquals("hel",field.toString());
        notification.actions[0].actionIntent.send();
        Intent pause=Shadows.shadowOf(app).getNextStartedService();
        assertEquals("pause",pause.getAction());
        service.onStartCommand(pause,0,2);
        for(int i=0;i<100&&DownloadService.busy();i++){idle(25);Thread.sleep(10);}
        assertFalse(DownloadService.busy());
        service.onDestroy();
        LanguageFiles files=new LanguageFiles(app.getNoBackupFilesDir());
        assertEquals(65536,files.partial(LanguageModel.GEMMA).length());
        assertFalse(files.installed(LanguageModel.GEMMA));
        View again=openAI();
        assertTrue(again.findViewWithTag("Resume download").performClick());
        Intent resume=Shadows.shadowOf(app).getNextStartedService();
        SlowTransfer next=Robolectric.buildService(SlowTransfer.class).create().get();
        next.release.countDown();
        next.onStartCommand(resume,0,3);
        for(int i=0;i<100&&DownloadService.busy();i++){idle(25);Thread.sleep(10);}
        assertFalse(DownloadService.busy());
        assertEquals(65536,next.from);
        assertEquals(512000,files.partial(LanguageModel.GEMMA).length());
        assertTrue(DownloadService.pending(app).isEmpty());
        next.onDestroy();
    }
    @Test public void unavailableWritingProcessStillTypes()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        LanguageModel model=LanguageModel.GEMMA_1B;
        try(java.io.RandomAccessFile file=new java.io.RandomAccessFile(config.files.path(model),"rw")){
            file.setLength(model.bytes);
        }
        config.checked(model,true);
        assertTrue(config.activate(model));
        config.prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        mem.totalMem=mem.availMem=8L<<30;
        Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(mem);
        // Reject the file before JNI. Never feed a mock file to the native model loader.
        WritingClient probe=new WritingClient(ime);
        FutureTask<String> attempt=new FutureTask<>(()->probe.infer(model,-1L,"synthetic",
                NativeLanguage.Mode.PREFIX,new java.util.concurrent.atomic.AtomicBoolean()));
        new Thread(attempt).start();
        for(int n=0;n<100&&!attempt.isDone();n++){idle(25);Thread.sleep(10);}
        assertTrue(attempt.isDone());
        try{attempt.get();fail();}catch(ExecutionException expected){assertTrue(expected.getCause() instanceof ExecutionException);}
        probe.close();
        Shadows.shadowOf(ime.getApplication()).setThrowInBindService(new SecurityException());
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");typeKeys("hel");waitFor("Complete word help");
        for(int n=0;n<100&&!LanguageRunner.status(model,true).contains("unavailable");n++){idle(50);Thread.sleep(10);}
        assertTrue(LanguageRunner.status(model,true),LanguageRunner.status(model,true).contains("unavailable"));
        touchKey("Space",null);typeKeys("hel");waitFor("Complete word help");
        assertEquals("hel hel",field.toString());
        ReflectionHelpers.setStaticField(LanguageRunner.class,"paused",null);
    }
    @Test public void damagedLearnedPairDoesNotBreakTyping()throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT,true)
                .putString(PersonalWords.DATA,"en good morning 2\nen one two x\n").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");
        touchKey("h",null);touchKey("e",null);touchKey("l",null);
        waitFor("Complete word help");
        touchKey("Space",null);
        assertEquals("hel ",field.toString());
        assertTrue(new PersonalWords(prefs).next("en","good").contains("morning"));
    }
    @Test public void everyKeyAfterInterruptedDownload()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.ENABLE,true).putBoolean(LanguageSettings.PREDICT,true)
            .putBoolean(LanguageSettings.TOUCH,true).putBoolean(LanguageSettings.AUTOCORRECT,true)
            .putString(LanguageSettings.SELECT,LanguageModel.GEMMA_1B.name()).putBoolean("clipboardActions",true).apply();
        Path partial=ime.getNoBackupFilesDir().toPath().resolve(LanguageModel.GEMMA_1B.file+".part");
        Files.write(partial,new byte[2048]);
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        for(int i=0;i<6;i++){
            start("");
            String dictated="این یک متن است. ";
            assertTrue(ic.commitText(dictated,1));
            copyForKeyboard(ClipData.newPlainText("fixture",i%2==0?"Amount: ۱۲۳۴۵":"synthetic"));
            touchKey("h",null);touchKey("e",null);touchKey("l",null);
            waitFor("Complete word help");
            touchKey("Space",null);touchKey("Delete",null);
            assertEquals(dictated+"hel",field.toString());
            ime.onFinishInputView(true);ime.onFinishInput();
        }
        assertEquals(2048,Files.size(partial));
    }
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
    private void attachRealEditor(int type, int options, String hint) {
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        android.widget.EditText input=new android.widget.EditText(host);
        input.setInputType(type);
        input.setImeOptions(options);
        input.setHint(hint);
        info=new EditorInfo();
        InputConnection connection=input.onCreateInputConnection(info);
        info.hintText=hint;
        field=input.getText();
        view=(ViewGroup)ime.onCreateInputView();
        ic=new InputConnectionWrapper(connection,false) {
            @Override public SurroundingText getSurroundingText(int l,int r,int flags) {
                reads++;
                return super.getSurroundingText(l,r,flags);
            }
            @Override public boolean performEditorAction(int action) {
                sends++;
                return true;
            }
        };
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        android.widget.LinearLayout root=new android.widget.LinearLayout(host);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.addView(input);
        root.addView(view,new ViewGroup.LayoutParams(-1,-2));
        host.setContentView(root);
        input.requestFocus();
    }

    private void touchKey(String name, String toward) {
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        View key=find(view,name);
        assertNotNull(name,key);
        int[] parent=new int[2],a=new int[2],b=new int[2];
        view.getLocationInWindow(parent);
        key.getLocationInWindow(a);
        float fraction=.5f;
        if (toward!=null) {
            View adjacent=find(view,toward);
            assertNotNull(toward,adjacent);
            adjacent.getLocationInWindow(b);
            fraction=a[0]<b[0]?.94f:.06f;
        }
        float x=a[0]-parent[0]+key.getWidth()*fraction;
        float y=a[1]-parent[1]+key.getHeight()*.5f;
        touch(view,MotionEvent.ACTION_DOWN,x,y);
        touch(view,MotionEvent.ACTION_UP,x,y);
        idle(80);
    }

    private void typeKeys(String keys) {
        keys.codePoints().forEach(cp->touchKey(new String(Character.toChars(cp)),null));
    }

    @Test public void heldAlternatesPreservePersianRowsAt360dp() throws Exception {
        heldAlternates("fa",360,"COMPACT","ا","آ");
    }

    @Test @Config(qualifiers="w480dp-h800dp-xhdpi")
    public void heldAlternatesPreserveEnglishRowsAt480dp() throws Exception {
        heldAlternates("en",480,"SPACIOUS","a","à");
    }

    private void heldAlternates(String language,int width,String geometry,String letter,String variant)
            throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingLayouts","en,fa").putString("typingActive",language)
                .putString(KeyboardDesign.LAYOUT,geometry).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");
        view.measure(View.MeasureSpec.makeMeasureSpec(width*2,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,width*2,view.getMeasuredHeight());
        View key=find(view,letter);
        assertNotNull(key);
        int[] screen=new int[2], anchor=new int[2];
        view.getLocationOnScreen(screen);
        key.getLocationOnScreen(anchor);
        float x=anchor[0]-screen[0]+key.getWidth()/2f;
        float y=anchor[1]-screen[1]+key.getHeight()/2f;
        int originalHeight=view.getHeight();
        View originalSpace=find(view,"Space");

        touch(view,MotionEvent.ACTION_DOWN,x,y);
        idle(android.view.ViewConfiguration.getLongPressTimeout()+20);
        AlternateKeys menu=ReflectionHelpers.getField(ime,"alternateKeys");
        assertNotNull(menu);
        assertTrue(menu.window.isShowing());
        View choice=find(menu.content,variant);
        assertNotNull(choice);
        assertSame(key,find(view,letter));
        assertSame(originalSpace,find(view,"Space"));
        assertEquals(originalHeight,view.getHeight());
        assertEquals("",field.toString());
        choice.getLocationOnScreen(anchor);
        assertTrue("An alternate must receive a visible touch target",choice.getWidth()>0);
        int[] window=new int[2];
        menu.content.getLocationOnScreen(window);
        android.graphics.Rect frame=new android.graphics.Rect();
        key.getWindowVisibleDisplayFrame(frame);
        assertTrue(frame.contains(window[0],window[1]));
        assertTrue(window[0]+menu.window.getWidth()<=frame.right);
        assertTrue(choice.getWidth()>=88);
        float cx=anchor[0]-screen[0]+choice.getWidth()/2f;
        float cy=anchor[1]-screen[1]+choice.getHeight()/2f;
        touch(view,MotionEvent.ACTION_MOVE,cx,cy);
        assertTrue(choice.isSelected());
        touch(view,MotionEvent.ACTION_UP,cx,cy);
        assertEquals(variant,field.toString());
        assertFalse(menu.window.isShowing());

        touch(view,MotionEvent.ACTION_DOWN,x,y);
        idle(android.view.ViewConfiguration.getLongPressTimeout()+20);
        menu=ReflectionHelpers.getField(ime,"alternateKeys");
        assertNotNull(menu);
        touch(view,MotionEvent.ACTION_CANCEL,x,y);
        assertFalse(menu.window.isShowing());
        assertEquals(variant,field.toString());

        touch(view,MotionEvent.ACTION_DOWN,x,y);
        idle(android.view.ViewConfiguration.getLongPressTimeout()+20);
        touch(view,MotionEvent.ACTION_UP,x,y);
        menu=ReflectionHelpers.getField(ime,"alternateKeys");
        assertNotNull(menu);
        assertEquals(variant,field.toString());
        View tapped=find(menu.content,variant);
        touch(tapped,MotionEvent.ACTION_DOWN,tapped.getWidth()/2f,tapped.getHeight()/2f);
        touch(tapped,MotionEvent.ACTION_UP,tapped.getWidth()/2f,tapped.getHeight()/2f);
        idle(40);
        assertEquals(variant+variant,field.toString());
        assertFalse(menu.window.isShowing());
    }

    @Test public void fullCandidateRailScrollsAndAcceptsAnEnglishOverflowWord() throws Exception {
        scrollCandidateRail("en","pre","Press notes",View.LAYOUT_DIRECTION_LTR);
    }

    @Test @Config(qualifiers="fa-rIR-ldrtl-w480dp-h800dp-xhdpi")
    public void fullCandidateRailScrollsAndAcceptsAPersianOverflowWord() throws Exception {
        scrollCandidateRail("fa","می","یادداشت عمومی",View.LAYOUT_DIRECTION_RTL);
    }

    private void scrollCandidateRail(String language,String prefix,String copied,int direction) throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingLayouts","en,fa").putString("typingActive",language)
                .putBoolean(LanguageSettings.PREDICT,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start(prefix);
        waitFor("Complete word");
        copyForKeyboard(ClipData.newPlainText("fixture",copied));
        CandidateScroll strip=ReflectionHelpers.getField(ime,"candidateRail");
        ViewGroup slots=ReflectionHelpers.getField(ime,"wordStrip");
        android.widget.TextView copiedPill=(android.widget.TextView)find(view,"Paste recent clipboard item");
        assertEquals(copied,copiedPill.getText().toString());
        assertSame(strip,findAncestor(copiedPill,CandidateScroll.class));
        assertEquals(direction,strip.getLayoutDirection());
        View overflow=((ViewGroup)slots.getChildAt(6)).getChildAt(0);
        assertNotNull(overflow);
        assertSame(strip,findAncestor(overflow,CandidateScroll.class));
        int width=direction==View.LAYOUT_DIRECTION_RTL?960:720;
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,width,view.getMeasuredHeight());
        int beginning=strip.getScrollX();
        float low=24, high=strip.getWidth()-24;
        float from=direction==View.LAYOUT_DIRECTION_RTL?low:high;
        float to=direction==View.LAYOUT_DIRECTION_RTL?high:low;
        for(int i=0;i<5;i++){
            touch(strip,MotionEvent.ACTION_DOWN,from,42);
            idle(20);
            touch(strip,MotionEvent.ACTION_MOVE,(from+to)/2f,42);
            idle(20);
            touch(strip,MotionEvent.ACTION_MOVE,to,42);
            idle(180);
            touch(strip,MotionEvent.ACTION_UP,to,42);
            idle(250);
        }
        assertTrue(direction==View.LAYOUT_DIRECTION_RTL?strip.getScrollX()<beginning:strip.getScrollX()>beginning);
        assertEquals(prefix,field.toString());
        // Let the host finish the fling, then position the overflow item inside the viewport.
        idle(2000);
        strip.computeScroll();
        strip.fling(0);
        idle(200);
        strip.computeScroll();
        touch(strip,MotionEvent.ACTION_CANCEL,0,0);
        strip.scrollTo(strip.getScrollX()+screenCenter(overflow)-screenCenter(strip),0);
        String accepted=((android.widget.TextView)overflow).getText().toString();
        int[] coordinates=new int[2];
        strip.getLocationOnScreen(coordinates);
        float x=screenCenter(overflow)-coordinates[0];
        assertTrue(x>0&&x<strip.getWidth());
        touch(strip,MotionEvent.ACTION_DOWN,x,42);
        idle(50);
        assertTrue("Visible chip owns tap after scrolling at x="+x+" width="+strip.getWidth()+
                " scroll="+strip.getScrollX()+" rail="+coordinates[0]+" chip="+screenCenter(overflow)+
                " chipWidth="+overflow.getWidth()+" enabled="+overflow.isEnabled(),overflow.isPressed());
        touch(strip,MotionEvent.ACTION_UP,x,42);
        idle(80);
        assertEquals(accepted+" ",field.toString());
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains(language+" * "+accepted));

        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start(prefix);
        assertNull(find(view,"Complete word"));
        assertNull(find(view,"Paste recent clipboard item"));
    }

    private static View findAncestor(View start,Class<? extends View> type){
        for(View cursor=start;cursor!=null;cursor=cursor.getParent() instanceof View?(View)cursor.getParent():null)
            if(type.isInstance(cursor))return cursor;
        return null;
    }

    private static int screenCenter(View target){
        int[] at=new int[2];
        target.getLocationOnScreen(at);
        return at[0]+target.getWidth()/2;
    }

    @Test public void clipboardHistoryImportsOnlyTheCurrentEligibleCopyOnOpen() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(ClipHistory.KEY,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        ClipHistory history=ReflectionHelpers.getField(ime,"history");
        ClipboardManager system=ime.getSystemService(ClipboardManager.class);

        start("");
        copyForKeyboard(ClipData.newPlainText("fixture","Meeting plans"));
        assertEquals(1,history.matching(InputType.TYPE_CLASS_TEXT,0).size());
        ime.onFinishInputView(false);
        idle(50);
        ClipData external=ClipData.newPlainText("fixture","Public agenda");
        system.setPrimaryClip(external);
        ReflectionHelpers.callInstanceMethod(external.getDescription(),"setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class,System.currentTimeMillis()));
        start("");
        assertEquals(1,history.matching(InputType.TYPE_CLASS_TEXT,0).size());
        assertNotNull(find(view,"Paste recent clipboard item"));
        tap("Open tools");
        tap("Clipboard");
        assertEquals("Public agenda",history.matching(InputType.TYPE_CLASS_TEXT,0).get(0).value);
        assertEquals(2,history.matching(InputType.TYPE_CLASS_TEXT,0).size());
        tap("Clear clipboard history");
        tap("Close panel");
        tap("Open tools");
        tap("Clipboard");
        assertTrue(history.matching(InputType.TYPE_CLASS_TEXT,0).isEmpty());
        tap("Paste recent clipboard item");
        assertEquals("Public agenda",field.toString());

        ime.onFinishInputView(false);
        ClipData sensitive=ClipData.newPlainText("fixture","Verification code 123456");
        android.os.PersistableBundle extras=new android.os.PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
        sensitive.getDescription().setExtras(extras);
        system.setPrimaryClip(sensitive);
        ReflectionHelpers.callInstanceMethod(sensitive.getDescription(),"setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class,System.currentTimeMillis()));
        start("");
        tap("Open tools");
        tap("Clipboard");
        assertTrue(history.matching(InputType.TYPE_CLASS_TEXT,0).isEmpty());
        assertNotNull(find(view,"Insert masked clipboard item"));
        assertFalse(prefs.contains(PersonalWords.DATA));
    }

    @Test public void persianAdjacentWordAtSpace()throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        config.prefs.edit().putString("typingLayouts","fa,en").putString("typingActive","fa")
                .putBoolean(LanguageSettings.PREDICT,true).putBoolean(LanguageSettings.TOUCH,true)
                .putBoolean(LanguageSettings.AUTOCORRECT,false).apply();
        attachRealEditor(android.text.InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("سلا");waitFor("Complete word سلام");
        typeKeys("ک");assertEquals("سلاک",field.toString());
        touchKey("Space",null);assertEquals("سلام ",field.toString());
        touchKey("Delete",null);assertEquals("سلاک",field.toString());

        start("");typeKeys("سلکم");touchKey("Space",null);
        assertEquals("سلکم ",field.toString()); // ک and ا are not physical neighbors.
        start("سلا");waitFor("Complete word سلام");
        tap("Complete word سلام");assertEquals("سلام ",field.toString());
        touchKey("Period",null);assertEquals("سلام.",field.toString());

        config.prefs.edit().putBoolean(LanguageSettings.TOUCH,false).apply();
        start("");typeKeys("سلاک");touchKey("Space",null);
        assertEquals("سلاک ",field.toString());
    }

    @Test public void adjacentOptionsAreNestedAndPreserveTheirValues()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        LanguageSettings setup=new LanguageSettings(ime,prefs);
        try(var fixture=new java.io.RandomAccessFile(setup.files.path(LanguageModel.GEMMA),"rw")){
            fixture.setLength(LanguageModel.GEMMA.bytes);
        }
        setup.checked(LanguageModel.GEMMA,true);
        assertTrue(setup.activate(LanguageModel.GEMMA));
        View screen=openAI();
        View parent=screen.findViewWithTag("Adjacent key correction");
        View nested=screen.findViewWithTag("Adjacent key correction options");
        android.widget.SeekBar slider=screen.findViewWithTag("Adjacent key strictness slider");
        View assist=screen.findViewWithTag("AI assist for adjacent keys");
        assertNotNull(parent);assertNotNull(nested);assertNotNull(slider);assertNotNull(assist);
        assertEquals(View.GONE,nested.getVisibility());
        parent.performClick();
        assertEquals(View.VISIBLE,nested.getVisibility());
        assertEquals(1,slider.getProgress());
        slider.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(0,prefs.getInt(LanguageSettings.TOUCH_STRICTNESS,-1));
        assist.performClick();
        assertTrue(prefs.getBoolean(LanguageSettings.TOUCH_ASSIST,false));
        parent.performClick();
        assertEquals(View.GONE,nested.getVisibility());
        parent.performClick();
        assertEquals(View.VISIBLE,nested.getVisibility());
        assertEquals(0,slider.getProgress());
        assertTrue(prefs.getBoolean(LanguageSettings.TOUCH_ASSIST,false));

        KeyboardBackup.Document backup=KeyboardBackup.decode(
                new java.io.ByteArrayInputStream(KeyboardBackup.encode(prefs,java.util.Collections.emptyList(),false)),
                java.util.Collections.emptyList());
        assertEquals(0,backup.settings.get(LanguageSettings.TOUCH_STRICTNESS));
        assertEquals(true,backup.settings.get(LanguageSettings.TOUCH_ASSIST));
    }

    @Test public void ordinaryTapDriftStillProducesAdjacentCorrectionAtSpace()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingLayouts","fa,en").putString("typingActive","fa")
                .putBoolean(LanguageSettings.TOUCH,true).putBoolean(LanguageSettings.AUTOCORRECT,false)
                .putBoolean(PersonalWords.LEARN,false).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        ExecutorService dictionaries=ReflectionHelpers.getField(ime,"lexiconWorker");
        for(String layout:java.util.List.of("fa","en")){
            prefs.edit().putString("typingActive",layout).apply();
            start("");
            dictionaries.submit(()->{}).get(8,TimeUnit.SECONDS);
            idle(80);
            assertNotNull(ReflectionHelpers.getField(ime,"lexicon"));
            boolean persian=layout.equals("fa");
            prefs.edit().putInt(LanguageSettings.TOUCH_STRICTNESS,persian?
                    TouchStrictness.BALANCED.ordinal():TouchStrictness.LOW.ordinal()).apply();
            typeKeys(persian?"سلا":"yo");
            tapWithOrdinaryDrift(persian?"ک":"h");
            String literal=persian?"سلاک":"yoh";
            assertEquals(literal,field.toString());
            touchKey("Space",null);
            assertEquals(persian?"سلام ":"you ",field.toString());
            touchKey("Delete",null);
            assertEquals(literal,field.toString());
        }
    }

    private void tapWithOrdinaryDrift(String keyName){
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        View key=find(view,keyName);
        assertNotNull(key);
        int[] container=new int[2],location=new int[2];
        view.getLocationInWindow(container);
        key.getLocationInWindow(location);
        float x=location[0]-container[0]+key.getWidth()/2f;
        float y=location[1]-container[1]+key.getHeight()/2f;
        float shortSide=Math.min(key.getWidth(),key.getHeight());
        float fraction=shortSide*.18f;
        int slop=android.view.ViewConfiguration.get(key.getContext()).getScaledTouchSlop();
        assertTrue("Fixture must cross the old gate while staying inside Android tap slop",fraction<slop);
        float drift=(fraction+Math.min(slop,shortSide*.35f))/2;
        touch(view,MotionEvent.ACTION_DOWN,x-drift/2,y);
        touch(view,MotionEvent.ACTION_MOVE,x+drift/2,y);
        touch(view,MotionEvent.ACTION_UP,x+drift/2,y);
        idle(80);
    }

    @Test public void parallelSpeechLanesDoNotRequireAReadyWritingModel()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var store=new ModelStore(ime);
        view=(ViewGroup)ime.onCreateInputView();
        store.prefs.edit().putBoolean(ParallelSpeech.PREF,true).apply();
        ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();
        memory.totalMem=8L*1024*1024*1024;memory.availMem=5L*1024*1024*1024;
        Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(memory);
        var config=new LanguageSettings(ime,store.prefs);
        assertNull(config.selected());
        try(ParallelPolicy policy=new ParallelPolicy(ime,config,2)){
            assertTrue("Ready speech lanes should be admitted independently of an installed writing model",policy.allowed());
            assertFalse(policy.canJudge());
            memory.lowMemory=true;
            Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(memory);
            assertFalse(policy.allowed());
            assertFalse(policy.canJudge());
        }
    }

    @Test public void strictnessUsesMeasuredKeysAndSupportsShortWordsOnlyAtLow()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingLayouts","en,fa").putString("typingActive","en")
                .putBoolean(LanguageSettings.TOUCH,true).putBoolean(PersonalWords.LEARN,false).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        ExecutorService dictionary=ReflectionHelpers.getField(ime,"lexiconWorker");
        dictionary.submit(()->{}).get(8,TimeUnit.SECONDS);
        idle(80);
        start("u");touchKey("w",null);touchKey("Space",null);
        assertEquals("uw ",field.toString());
        prefs.edit().putInt(LanguageSettings.TOUCH_STRICTNESS,TouchStrictness.LOW.ordinal()).apply();
        start("u");touchKey("w",null);touchKey("Space",null);
        assertEquals("us ",field.toString());
        start("yo");touchKey("h",null);touchKey("Space",null);
        assertEquals("you ",field.toString());
        start("wa");touchKey("s",null);touchKey("Space",null);
        assertEquals("was ",field.toString());

        prefs.edit().putString("typingActive","fa")
                .putInt(LanguageSettings.TOUCH_STRICTNESS,TouchStrictness.HIGH.ordinal()).apply();
        start("");
        dictionary.submit(()->{}).get(8,TimeUnit.SECONDS);
        idle(80);
        for(KeyboardDesign.Geometry profile:KeyboardDesign.Geometry.values()){
            prefs.edit().putString(KeyboardDesign.LAYOUT,profile.name()).apply();
            start("سلا");touchKey("ک",null);touchKey("Space",null);
            assertEquals(profile.name(),"سلاک ",field.toString());
            start("سلا");touchKey("ک","م");touchKey("Space",null);
            assertEquals(profile.name(),"سلام ",field.toString());
            start("سل");touchKey("ک","م");touchKey("م",null);touchKey("Space",null);
            assertEquals(profile.name(),"سلکم ",field.toString());
        }
    }

    @Test public void optionalAdjacentAiChoosesOnlyOfferedNeighborAndRunsWithoutPredictions()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var store=new ModelStore(ime);
        var settings=new LanguageSettings(ime,store.prefs);
        store.prefs.edit().putString("typingActive","en").putBoolean(LanguageSettings.TOUCH,true)
                .putBoolean(LanguageSettings.TOUCH_ASSIST,true).putBoolean(LanguageSettings.PREDICT,false)
                .putBoolean(PersonalWords.LEARN,false).apply();
        Path model=settings.files.path(LanguageModel.GEMMA).toPath();
        try(java.io.RandomAccessFile ready=new java.io.RandomAccessFile(model.toFile(),"rw")){
            ready.setLength(LanguageModel.GEMMA.bytes);
        }
        settings.checked(LanguageModel.GEMMA,true);
        store.prefs.edit().putString(LanguageSettings.SELECT,LanguageModel.GEMMA.name()).apply();
        CountDownLatch release=new CountDownLatch(1);
        ExecutorService decoder=ReflectionHelpers.getField(ime,"worker");
        decoder.execute(()->{
            try{release.await(14,TimeUnit.SECONDS);}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        });
        try{
            ExecutorService dictionary=ReflectionHelpers.getField(ime,"lexiconWorker");
            dictionary.submit(()->{}).get(8,TimeUnit.SECONDS);
            idle(80);
            attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
            info.packageName="synthetic.editor";

            start("");typeKeys("dirg");touchKey("Space",null);
            assertEquals("dirg ",field.toString());
            Object review=ReflectionHelpers.getField(ime,"correctionReview");
            assertNotNull(review);
            Object offer=ReflectionHelpers.getField(review,"offer");
            assertEquals(java.util.List.of("dirt"),ReflectionHelpers.getField(offer,"options"));
            deliverCorrectionReview(review,"1");
            assertEquals("dirt ",field.toString());
            touchKey("Delete",null);
            assertEquals("dirg",field.toString());

            start("");typeKeys("dirg");touchKey("Space",null);
            review=ReflectionHelpers.getField(ime,"correctionReview");
            assertNotNull(review);
            deliverCorrectionReview(review,"1. dirt");
            assertEquals("dirg ",field.toString());

            start("");typeKeys("dirg");touchKey("Space",null);
            review=ReflectionHelpers.getField(ime,"correctionReview");
            assertNotNull(review);
            idle(650);
            deliverCorrectionReview(review,"1");
            assertEquals("dirg ",field.toString());

            start("");typeKeys("dirp");touchKey("Space",null);
            assertEquals("dirp ",field.toString());
            assertNull(ReflectionHelpers.getField(ime,"correctionReview"));

            start("");typeKeys("dirg");touchKey("Space",null);
            review=ReflectionHelpers.getField(ime,"correctionReview");
            assertNotNull(review);
            start("other");
            deliverCorrectionReview(review,"1");
            assertEquals("other",field.toString());

            start("dirg");touchKey("Space",null);
            assertEquals("dirg ",field.toString());
            assertNull(ReflectionHelpers.getField(ime,"correctionReview"));

            store.prefs.edit().putBoolean(LanguageSettings.TOUCH,false)
                    .putBoolean(LanguageSettings.AUTOCORRECT,true)
                    .putBoolean(LanguageSettings.SPELL_ASSIST,true).apply();
            start("");typeKeys("dirg");touchKey("Space",null);
            review=ReflectionHelpers.getField(ime,"correctionReview");
            assertNotNull(review);
            offer=ReflectionHelpers.getField(review,"offer");
            assertEquals(false,ReflectionHelpers.getField(offer,"adjacent"));
            java.util.List<String> choices=ReflectionHelpers.getField(offer,"options");
            assertTrue(choices.contains("dirt"));
            deliverCorrectionReview(review,Integer.toString(choices.indexOf("dirt")+1));
            assertEquals("dirt ",field.toString());

            info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            start("");typeKeys("dirg");touchKey("Space",null);
            assertNull(ReflectionHelpers.getField(ime,"correctionReview"));
        }finally{
            ime.onWindowHidden();
            release.countDown();
            Files.deleteIfExists(model);
        }
    }

    @Test public void typingPickerEnablesBundledLayoutsAndKeepsChoicesOnDownloadCancel()throws Exception{
        Intent request=new Intent(RuntimeEnvironment.getApplication(),SettingsActivity.class).putExtra("page","languages");
        var activity=Robolectric.buildActivity(SettingsActivity.class,request).setup().get();
        var prefs=new ModelStore(activity).prefs;
        prefs.edit().putString("typingLayouts","en,fa").apply();
        View root=activity.getWindow().getDecorView();
        assertTrue(root.findViewWithTag("Typing layouts").performClick());
        idle(30);
        AlertDialog picker=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        android.widget.ListView list=typingPickerList(picker.getWindow().getDecorView());
        int italian=typingPickerIndex(list,"Italiano");
        assertTrue(list.performItemClick(null,italian,list.getItemIdAtPosition(italian)));
        assertTrue(list.isItemChecked(italian));
        picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        for(int i=0;i<150&&picker.isShowing();i++){idle(10);Thread.sleep(5);}
        assertFalse(picker.isShowing());
        assertEquals("en,fa,it",prefs.getString("typingLayouts",""));
        assertEquals("",DownloadService.pending(activity));

        assertTrue(root.findViewWithTag("Typing layouts").performClick());
        idle(30);
        picker=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        list=typingPickerList(picker.getWindow().getDecorView());
        int swahili=typingPickerIndex(list,"Kiswahili");
        assertFalse(list.getAdapter().isEnabled(swahili));
        assertFalse(list.isItemChecked(swahili));
        int croatian=typingPickerIndex(list,"Hrvatski");
        assertTrue(list.performItemClick(null,croatian,list.getItemIdAtPosition(croatian)));
        picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        for(int i=0;i<150&&picker.isShowing();i++){idle(10);Thread.sleep(5);}
        AlertDialog confirm=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(picker,confirm);
        assertTrue(confirm.isShowing());
        confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertEquals("en,fa,it",prefs.getString("typingLayouts",""));
        assertEquals("",DownloadService.pending(activity));
    }

    private static android.widget.ListView typingPickerList(View root){
        if(root instanceof android.widget.ListView)return (android.widget.ListView)root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                android.widget.ListView list=typingPickerList(group.getChildAt(i));
                if(list!=null)return list;
            }
        }
        return null;
    }

    private static int typingPickerIndex(android.widget.ListView list,String name){
        assertNotNull(list);
        for(int i=0;i<list.getCount();i++)if(list.getItemAtPosition(i).toString().startsWith(name))return i;
        throw new AssertionError("No typing layout "+name);
    }

    @Test public void allKnownBundledTypingPacksVerifyOfflineIncludingPinyinAndAliases()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        TypingDictionaries dictionaries=new TypingDictionaries(ime,prefs);
        assertSame(TypingDictionaries.forLayout("en"),TypingDictionaries.forLayout("en-GB"));
        assertSame(TypingDictionaries.forLayout("fr"),TypingDictionaries.forLayout("fr-CA"));
        List<String> bundled=new java.util.ArrayList<>();
        for(String id:TypingLayouts.all.keySet()){
            TypingDictionaries.Pack pack=TypingDictionaries.forLayout(id);
            if(pack==null){assertEquals("sw",id);continue;}
            if(pack.asset!=null)bundled.add(id);
        }
        assertTrue(dictionaries.verifyNeeded(bundled,java.util.List.of()).isEmpty());
        assertEquals(29,bundled.size());
        for(String id:bundled)assertTrue(id,dictionaries.ready(TypingDictionaries.forLayout(id)));
        assertEquals(TypingDictionaries.Format.RANKED,TypingDictionaries.forLayout("fa").format);
        assertEquals(TypingDictionaries.Format.HEADWORDS,TypingDictionaries.forLayout("hr").format);
        var pack=TypingDictionaries.forLayout(Pinyin.ID);
        assertEquals(TypingDictionaries.Format.PINYIN,pack.format);
        assertTrue(dictionaries.openPinyin(pack).chars("ni").contains("你"));
        assertNull(dictionaries.open(pack));
        assertEquals(java.util.Set.of("af","hr"),dictionaries.verifyNeeded(java.util.List.of("en","af","hr"),
                java.util.List.of("en","fa")).stream().map(item->item.id).collect(java.util.stream.Collectors.toSet()));
        try{
            dictionaries.verifyNeeded(java.util.List.of("en","sw"),java.util.List.of("en"));
            fail("An unresolved dictionary cannot newly enable a layout");
        }catch(ModelTransfer.Invalid expected){
            assertTrue(dictionaries.verifyNeeded(java.util.List.of("en","sw"),java.util.List.of("en","sw")).isEmpty());
        }

        prefs.edit().putString("typingLayouts","en,zh-Hans").putString("typingActive","zh-Hans").apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("ni");
        waitFor("Convert to 你");
        tap("Convert to 你");
        assertEquals("你",field.toString());
    }

    @Test public void missingBundledPacksRequireVerifiedCopiesAndKeepAnExistingLocale()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingLayouts","fa,sw").putString(PersonalWords.DATA,"en * testing 1\n").apply();
        // A store without resources simulates an edition that omitted the bundled assets.
        TypingDictionaries dictionaries=new TypingDictionaries(ime.getNoBackupFilesDir(),prefs,null);
        var english=TypingDictionaries.forLayout("en");
        var pinyin=TypingDictionaries.forLayout("zh-Hans");
        var previous=java.util.List.of("fa","sw");
        var requested=java.util.List.of("fa","en-GB","zh-Hans","sw");
        assertEquals(java.util.List.of(english,pinyin),dictionaries.verifyNeeded(requested,previous));
        assertEquals("fa,sw",prefs.getString("typingLayouts",""));
        byte[] englishBytes=Files.readAllBytes(Path.of("app/src/main/assets",english.asset));
        dictionaries.install(english,offset->dictionaryFixture(englishBytes,offset),unused->{});
        assertTrue(dictionaries.open(english,"en-GB").suggest("hel").contains("help"));
        assertEquals(java.util.List.of(pinyin),dictionaries.verifyNeeded(requested,previous));
        byte[] pinyinBytes=Files.readAllBytes(Path.of("app/src/main/assets",pinyin.asset));
        dictionaries.install(pinyin,offset->dictionaryFixture(pinyinBytes,offset),unused->{});
        assertTrue(dictionaries.openPinyin(pinyin).chars("ni").contains("你"));
        assertTrue(dictionaries.verifyNeeded(requested,previous).isEmpty());
        assertEquals("en * testing 1\n",prefs.getString(PersonalWords.DATA,""));
        assertEquals("fa,sw",prefs.getString("typingLayouts",""));
    }

    @Test public void dictionarySelectionWaitsForBothPacksAndKeepsLegacyLayoutsOffline()throws Exception {
        Path first=Path.of(".deps/dictionary-fixtures/af_ZA.dic");
        Path second=Path.of(".deps/dictionary-fixtures/hr_HR.dic");
        org.junit.Assume.assumeTrue(Files.isRegularFile(first)&&Files.isRegularFile(second));
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        ModelStore store=new ModelStore(ime);
        TypingDictionaries dictionaries=new TypingDictionaries(ime,store.prefs);
        TypingDictionaries.Pack af=TypingDictionaries.forLayout("af"),hr=TypingDictionaries.forLayout("hr");
        assertNotNull(af);assertNotNull(hr);
        var old=java.util.List.of("en","fa");
        var target=java.util.List.of("af","hr");
        String job=DownloadService.typing(old,target);
        store.prefs.edit().putString("typingLayouts","en,fa").putString(PersonalWords.DATA,"en * testing 1\n").apply();
        assertEquals(java.util.List.of(af,hr),dictionaries.needed(target,old));
        assertTrue(dictionaries.verifyNeeded(java.util.List.of("af","en"),java.util.List.of("af")).isEmpty());
        assertFalse(dictionaries.ready(af));
        assertFalse(dictionaries.ready(hr));

        byte[] afData=Files.readAllBytes(first);
        try{
            dictionaries.install(af,offset->dictionaryFixture(afData,offset),status->{
                if(status.startsWith("Downloading"))Thread.currentThread().interrupt();
            });
            fail("A paused dictionary must stay partial");
        }catch(java.io.InterruptedIOException expected){
            Thread.interrupted();
            assertTrue(dictionaries.partial(af).length()>0);
        }
        assertFalse(dictionaries.ready(af));
        assertEquals("en,fa",store.prefs.getString("typingLayouts",""));
        long partial=dictionaries.partial(af).length();
        dictionaries.install(af,offset->{
            assertEquals(partial,offset);
            return dictionaryFixture(afData,offset);
        },unused->{});
        assertTrue(dictionaries.ready(af));
        assertNotNull(dictionaries.open(af));
        assertTrue(DownloadService.finishTypingSelection(ime,job).contains("Review"));
        assertEquals("en,fa",store.prefs.getString("typingLayouts",""));

        byte[] hrData=Files.readAllBytes(second);
        byte[] bad=hrData.clone();bad[300]^=1;
        try{
            dictionaries.install(hr,offset->dictionaryFixture(bad,offset),unused->{});
            fail("A corrupted dictionary cannot become ready");
        }catch(ModelTransfer.Invalid expected){
            assertFalse(dictionaries.ready(hr));
        }
        dictionaries.install(hr,offset->dictionaryFixture(hrData,offset),unused->{});
        assertTrue(DownloadService.finishTypingSelection(ime,job).contains("updated"));
        assertEquals("af,hr",store.prefs.getString("typingLayouts",""));
        assertTrue(dictionaries.open(hr).suggest("knj",10).contains("knjiga"));
        assertTrue(dictionaries.needed(target,old).isEmpty());
        assertEquals("en * testing 1\n",store.prefs.getString(PersonalWords.DATA,""));

        java.io.File installed=dictionaries.installed(hr);
        long originalTime=installed.lastModified();
        try(java.io.RandomAccessFile mutation=new java.io.RandomAccessFile(installed,"rw")){
            mutation.seek(300);mutation.write(bad[300]);
        }
        assertTrue(installed.setLastModified(originalTime));
        assertNull(dictionaries.open(hr));
        assertFalse(dictionaries.ready(hr));
        assertEquals("af,hr",store.prefs.getString("typingLayouts",""));
    }

    private static java.net.HttpURLConnection dictionaryFixture(byte[] bytes,long offset)throws java.io.IOException{
        return new java.net.HttpURLConnection(new java.net.URL("https://example.invalid/fixture")){
            @Override public int getResponseCode(){return offset==0?200:206;}
            @Override public long getContentLengthLong(){return bytes.length-offset;}
            @Override public String getHeaderField(String name){
                return "Content-Range".equals(name)?"bytes "+offset+"-"+(bytes.length-1)+"/"+bytes.length:null;
            }
            @Override public java.io.InputStream getInputStream(){
                return new java.io.ByteArrayInputStream(bytes,(int)offset,bytes.length-(int)offset);
            }
            @Override public void connect(){}
            @Override public void disconnect(){}
            @Override public boolean usingProxy(){return false;}
        };
    }

    @Test public void coldPersianCorrectionWaitsForLexiconWithoutReplacingLate() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putString("typingActive","fa").putBoolean(PersonalWords.LEARN,false).apply();
        assertFalse(prefs.getBoolean(LanguageSettings.TOUCH,false));
        assertFalse(prefs.getBoolean(LanguageSettings.AUTOCORRECT,false));
        ExecutorService loader=ReflectionHelpers.getField(ime,"lexiconWorker");
        CountDownLatch warm=new CountDownLatch(1);
        loader.submit(()->{
            try{warm.await(12,TimeUnit.SECONDS);}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        });
        prefs.edit().putBoolean(LanguageSettings.TOUCH,true).apply();
        try {
            assertEquals("The active dictionary queues before the input view opens",
                    "fa",ReflectionHelpers.getField(ime,"loadingLayout"));
            attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
            start("");
            typeKeys("سلاک");
            touchKey("Space",null);
            assertEquals("سلاک ",field.toString());
        } finally {
            warm.countDown();
        }
        loader.submit(()->{}).get(10,TimeUnit.SECONDS);
        idle(80);
        assertEquals("سلاک ",field.toString());
        assertEquals("fa",ReflectionHelpers.getField(ime,"loadedLayout"));

        for(KeyboardDesign.Geometry geometry:KeyboardDesign.Geometry.values()){
            prefs.edit().putString(KeyboardDesign.LAYOUT,geometry.name()).apply();
            start("سلا");
            touchKey("ک","م");
            if(field.toString().equals("سلاک")){
                touchKey("Space",null);
                assertEquals(geometry.name(),"سلام ",field.toString());
            }else assertEquals(geometry.name(),"سلام",field.toString());
            touchKey("Delete",null);
            assertEquals("سلاک",field.toString());

            start("سلا");
            dragWithinPersianKey();
            touchKey("Space",null);
            assertEquals("سلاک ",field.toString());

            start("سلا");
            touchKey("ک",null);
            Selection.setSelection(field,0);
            ime.onUpdateSelection(4,4,0,0,-1,-1);
            Selection.setSelection(field,field.length());
            ime.onUpdateSelection(0,0,4,4,-1,-1);
            touchKey("Space",null);
            assertEquals("سلاک ",field.toString());
        }
    }

    private void dragWithinPersianKey(){
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        View key=find(view,"ک");
        int[] at=new int[2],parent=new int[2];
        key.getLocationInWindow(at);
        view.getLocationInWindow(parent);
        int left=at[0]-parent[0];
        float y=at[1]-parent[1]+key.getHeight()/2f;
        touch(view,MotionEvent.ACTION_DOWN,left+key.getWidth()*.25f,y);
        touch(view,MotionEvent.ACTION_MOVE,left+key.getWidth()*.75f,y);
        touch(view,MotionEvent.ACTION_UP,left+key.getWidth()*.75f,y);
        assertEquals("سلاک",field.toString());
    }

    @Test public void latePredictionKeepsThePressedDictionaryCandidate()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        config.prefs.edit().putString("typingActive","fa").putBoolean("developerMode",true)
                .putBoolean(LanguageSettings.PREDICT,true).apply();
        attachEditor();
        start("با توجه ");
        waitFor("Insert dictionary word به, dictionary");
        View fast=find(view,"Insert dictionary word به, dictionary");
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));
        view.layout(0,0,720,view.getMeasuredHeight());
        float x=fast.getWidth()/2f,y=fast.getHeight()/2f;
        touch(fast,MotionEvent.ACTION_DOWN,x,y);
        Object request=ReflectionHelpers.getField(ime,"wordRequest");
        assertNotNull(request);
        java.lang.reflect.Method finish=KeyboardService.class.getDeclaredMethod("finishPrediction",request.getClass(),String.class);
        finish.setAccessible(true);
        finish.invoke(ime,request,"دوستان");
        View ai=find(view,"Insert word دوستان, model");
        assertNotNull(ai);
        ViewGroup slot=(ViewGroup)ai.getParent();
        assertEquals(2,((ViewGroup)slot.getParent()).indexOfChild(slot));
        assertSame(fast,find(view,"Insert dictionary word به, dictionary"));
        touch(fast,MotionEvent.ACTION_UP,x,y);
        assertEquals("با توجه به ",field.toString());
    }

    @Test public void candidateScoresChooseEarlySlotOrOverflowWithoutRetargeting() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings settings=new LanguageSettings(ime,new ModelStore(ime).prefs);
        settings.prefs.edit().putString("typingActive","en").putBoolean("developerMode",true)
                .putBoolean(LanguageSettings.PREDICT,true).apply();
        ModelStore store=new ModelStore(ime);
        Path model=settings.files.path(LanguageModel.GEMMA).toPath();
        try(java.io.RandomAccessFile fixture=new java.io.RandomAccessFile(model.toFile(),"rw")){
            fixture.setLength(LanguageModel.GEMMA.bytes);
        }
        settings.checked(LanguageModel.GEMMA,true);
        settings.prefs.edit().putString(LanguageSettings.SELECT,LanguageModel.GEMMA.name()).apply();
        ExecutorService decoder=ReflectionHelpers.getField(ime,"worker");
        CountDownLatch unblock=new CountDownLatch(1);
        decoder.execute(()->{
            try{unblock.await(15,TimeUnit.SECONDS);}
            catch(InterruptedException e){Thread.currentThread().interrupt();}
        });
        try {
            ExecutorService dictionaries=ReflectionHelpers.getField(ime,"lexiconWorker");
            dictionaries.submit(()->{}).get(8,TimeUnit.SECONDS);
            idle(50);
            attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
            start("pre");
            android.widget.LinearLayout slots=suggestionStrip();
            View first=find(slots.getChildAt(0),"Complete word president, word list");
            assertNotNull(first);
            assertEquals(0,((ViewGroup)slots.getChildAt(2)).getChildCount());
            deliverCandidate("caution");
            assertNotNull(find(slots.getChildAt(2),"Complete word present, word list"));
            assertNotNull(find(slots.getChildAt(9),"Complete word precaution, model"));
            assertSame(first,find(slots.getChildAt(0),"Complete word president, word list"));
            assertFalse(store.prefs.contains(PersonalWords.DATA));

            start("pre");
            deliverCandidate("sence");
            assertNotNull(find(suggestionStrip().getChildAt(2),"Complete word presence, model"));
            tap("Complete word presence, model");
            assertEquals("presence ",field.toString());
            assertEquals("en * presence 1\n",store.prefs.getString(PersonalWords.DATA,""));
            start("pre");
            waitFor("Complete word presence, learned correction");
            assertNotNull(find(suggestionStrip().getChildAt(1),"Complete word presence, learned correction"));
            deliverCandidate("sence");
            assertNull(find(view,"Complete word presence, model"));

            start("pre");
            idle(920);
            assertTrue(((ViewGroup)suggestionStrip().getChildAt(2)).getChildCount()>0);
            View settled=((ViewGroup)suggestionStrip().getChildAt(2)).getChildAt(0);
            deliverCandidate("caution");
            assertSame(settled,((ViewGroup)suggestionStrip().getChildAt(2)).getChildAt(0));
        } finally {
            ime.onWindowHidden();
            unblock.countDown();
            Files.deleteIfExists(model);
        }
    }

    @Test public void acceptedSuggestionLearnsOnlyKeyboardAuthoredContext() throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT,true).apply();
        attachRealEditor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("outside ");
        deliverCandidate("apple");
        tap("Insert word apple");
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en * apple 1"));
        assertFalse(prefs.getString(PersonalWords.DATA,"").contains("outside"));

        start("");
        typeKeys("fresh");touchKey("Space",null);
        deliverCandidate("apple");
        tap("Insert word apple");
        assertTrue(prefs.getString(PersonalWords.DATA,"").contains("en fresh apple 1"));
        start("fresh ");
        assertNotNull(find(suggestionStrip().getChildAt(0),"Insert word apple"));

        info.packageName=ime.getPackageName();
        info.privateImeOptions=SettingsActivity.KEYBOARD_TEST_EDITOR;
        start("private ");
        deliverCandidate("orange");
        tap("Insert word orange");
        assertFalse(prefs.getString(PersonalWords.DATA,"").contains("orange"));
        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("private ");
        assertNull(ReflectionHelpers.getField(ime,"wordRequest"));
    }

    private void deliverCandidate(String output)throws Exception {
        Object request=ReflectionHelpers.getField(ime,"wordRequest");
        assertNotNull(request);
        java.lang.reflect.Method finish=KeyboardService.class.getDeclaredMethod("finishPrediction",request.getClass(),String.class);
        finish.setAccessible(true);
        finish.invoke(ime,request,output);
    }

    @Test public void modelActivationRequiresVerifiedFile()throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        config.prefs.edit().putString(LanguageSettings.SELECT,"QWEN").apply();
        Path qwen=config.files.root.toPath().resolve("Qwen3-0.6B-Q4_K_M.gguf");
        Files.writeString(qwen,"previous file");
        assertNull(config.selected());
        assertFalse(config.activate(LanguageModel.GEMMA_1B));
        View settings=openAI();
        assertTrue(hasText(settings,"Gemma 3 1B IT"));
        assertTrue(hasText(settings,"No active model"));
        assertFalse(hasText(settings,"Qwen"));
        assertFalse(hasText(settings,"Persian dictionary aid"));

        // Stand in for files that the download path has already verified.
        try(java.io.RandomAccessFile state=new java.io.RandomAccessFile(config.files.path(LanguageModel.GEMMA),"rw")){
            state.setLength(LanguageModel.GEMMA.bytes);
            state.writeInt(270);
        }
        config.checked(LanguageModel.GEMMA,true);
        assertSame(LanguageModel.GEMMA,config.selected());
        try(java.io.RandomAccessFile state=new java.io.RandomAccessFile(config.files.path(LanguageModel.GEMMA_1B),"rw")){
            state.setLength(LanguageModel.GEMMA_1B.bytes);
            state.writeInt(1000);
        }
        assertFalse(config.activate(LanguageModel.GEMMA_1B));
        config.checked(LanguageModel.GEMMA_1B,true);
        assertSame(LanguageModel.GEMMA,config.selected());
        View readySettings=openAI();
        assertTrue(readySettings.findViewWithTag("Use model").performClick());
        assertSame(LanguageModel.GEMMA_1B,config.selected());
        assertTrue(config.ready(LanguageModel.GEMMA));
        assertFalse(hasText(readySettings,"Not downloaded"));
        assertTrue(readySettings.findViewWithTag("Use model").performClick());
        assertSame(LanguageModel.GEMMA,config.selected());
        assertTrue(config.ready(LanguageModel.GEMMA_1B));
        assertFalse(hasText(readySettings,"Not downloaded"));

        for(LanguageModel model:LanguageModel.values()){
            try(java.io.RandomAccessFile state=new java.io.RandomAccessFile(config.files.path(model),"r")){
                assertEquals(model.bytes,state.length());
                assertEquals(model==LanguageModel.GEMMA?270:1000,state.readInt());
            }
        }
        assertEquals("previous file",Files.readString(qwen));
    }

    private void copyForKeyboard(ClipData data){
        idle(5);
        ime.getSystemService(ClipboardManager.class).setPrimaryClip(data);
        ReflectionHelpers.callInstanceMethod(data.getDescription(),"setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class,System.currentTimeMillis()));
        ClipboardManager.OnPrimaryClipChangedListener refresh=ReflectionHelpers.getField(ime,"onClip");
        refresh.onPrimaryClipChanged();
    }

    @Test public void structuredClipboardPartsAreTemporaryAndTapOnly()throws Exception{
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        var prefs=new ModelStore(ime).prefs;
        prefs.edit().putBoolean(LanguageSettings.PREDICT,true).putBoolean(ClipHistory.KEY,true).apply();
        attachRealEditor(android.text.InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("hel");
        String sample="Verification code: ۱۲۳۴۵۶. Phone: +1 (415) 555-0132. Amount: -۱٬۲۳۴٫۵۰.";
        copyForKeyboard(ClipData.newPlainText("synthetic",sample));
        waitFor("Complete word help");
        View code=find(view,"Insert copied verification code");
        View phone=find(view,"Insert copied phone number");
        View amount=find(view,"Insert copied number");
        assertEquals("۱۲۳۴۵۶",((android.widget.TextView)code).getText().toString());
        assertEquals("+1 (415) 555-0132",((android.widget.TextView)phone).getText().toString());
        assertEquals("-۱٬۲۳۴٫۵۰",((android.widget.TextView)amount).getText().toString());
        assertNotNull(find(view,"Insert masked clipboard item"));
        assertEquals("hel",field.toString());

        copyForKeyboard(ClipData.newPlainText("new clip","Verification code: ۹۸۷۶۵۴."));
        code.performClick();assertEquals("hel",field.toString());
        View current=find(view,"Insert copied verification code");
        tap("Insert copied verification code");
        current.performClick();
        assertEquals("hel۹۸۷۶۵۴",field.toString());
        assertEquals(0,sends);
        ClipHistory history=ReflectionHelpers.getField(ime,"history");
        assertTrue(history.matching(android.text.InputType.TYPE_CLASS_TEXT,0).isEmpty());
        assertFalse(prefs.contains(PersonalWords.DATA));

        ClipData flagged=ClipData.newPlainText("sensitive synthetic",sample);
        android.os.PersistableBundle extras=new android.os.PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
        flagged.getDescription().setExtras(extras);
        copyForKeyboard(flagged);
        assertNull(find(view,"Insert copied verification code"));
        assertNotNull(find(view,"Insert masked clipboard item"));

        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;start("");
        copyForKeyboard(ClipData.newPlainText("private synthetic",sample));
        assertNull(find(view,"Insert copied verification code"));
        assertNull(find(view,"Insert copied phone number"));
    }

    @Test public void termuxClipboardPastePreservesOneLineWithoutEnter()throws Exception{
        ime=Robolectric.buildService(VoiceTypingService.class).create().get();
        attachEditor();
        info.packageName="com.termux";info.inputType=android.text.InputType.TYPE_NULL;
        java.util.ArrayList<String> received=new java.util.ArrayList<>();
        ic=new BaseInputConnection(view,false){
            @Override public boolean commitText(CharSequence text,int cursor){
                assertEquals(1,cursor);received.add(text.toString());return true;
            }
            @Override public boolean sendKeyEvent(KeyEvent key){fail("Unexpected terminal key event");return false;}
            @Override public boolean performEditorAction(int action){fail("Unexpected editor action");return false;}
            @Override public boolean performContextMenuAction(int action){fail("Expected literal clipboard insertion");return false;}
        };
        ReflectionHelpers.setField(ime,"mStartedInputConnection",ic);
        start("");
        String command="  printf '%s' 'سلام  world'  ";
        copyForKeyboard(ClipData.newPlainText("synthetic command",command));
        View old=find(view,"Paste copied line into Termux");
        assertNotNull(old);assertTrue(received.isEmpty());
        tap("Paste copied line into Termux");
        old.performClick();
        assertEquals(java.util.List.of(command),received);

        copyForKeyboard(ClipData.newPlainText("multiline synthetic","printf one\nprintf two"));
        assertNull(find(view,"Paste copied line into Termux"));
        copyForKeyboard(ClipData.newPlainText("escape synthetic","printf one\u001b[1;9A"));
        assertNull(find(view,"Paste copied line into Termux"));
        copyForKeyboard(ClipData.newPlainText("fresh command","printf two"));
        View stale=find(view,"Paste copied line into Termux");
        assertNotNull(stale);
        copyForKeyboard(ClipData.newPlainText("replacement command","printf three"));
        stale.performClick();
        assertEquals(java.util.List.of(command),received);
        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;start("");
        copyForKeyboard(ClipData.newPlainText("private terminal","printf blocked"));
        assertNull(find(view,"Paste copied line into Termux"));
        assertEquals(java.util.List.of(command),received);
    }

    @Test public void automaticWordReplacementInRealEditor()throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        config.prefs.edit().putString("typingLayouts","fa,en,fr").putString("typingActive","fa")
                .putBoolean(LanguageSettings.PREDICT,true).putBoolean(LanguageSettings.AUTOCORRECT,true)
                .putBoolean(LanguageSettings.TOUCH,true).apply();
        attachRealEditor(android.text.InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_NONE,null);
        start("");
        typeKeys("سلکم");
        assertEquals("سلکم",field.toString());
        touchKey("Space",null);
        assertEquals("سلام ",field.toString());
        touchKey("Delete",null);
        assertEquals("سلکم",field.toString());
        touchKey("Space",null);
        assertEquals("سلکم ",field.toString());
        assertTrue(new PersonalWords(config.prefs).protectedSpelling("fa","سلکم"));
        config.prefs.edit().putBoolean(PersonalWords.LEARN,false).apply();

        start("سلكم");
        touchKey("Space",null);
        assertEquals("سلام ",field.toString());
        touchKey("Delete",null);
        assertEquals("سلكم",field.toString());

        start("");
        typeKeys("سلکم");
        touchKey("Period",null);
        assertEquals("سلکم.",field.toString());
        touchKey("Space",null);
        assertEquals("سلام. ",field.toString());
        touchKey("Delete",null);
        assertEquals("سلکم.",field.toString());

        start("");
        typeKeys("سلکم");
        touchKey("Enter",null);
        assertEquals("سلام\n",field.toString());
        assertEquals(0,sends);
        touchKey("Delete",null);
        assertEquals("سلکم",field.toString());

        start("");
        info.imeOptions=EditorInfo.IME_ACTION_SEND;
        typeKeys("سلکم");
        touchKey("Enter",null);
        assertEquals("سلام",field.toString());
        assertEquals(1,sends);
        info.imeOptions=EditorInfo.IME_ACTION_NONE;

        config.prefs.edit().putBoolean(LanguageSettings.AUTOCORRECT,false).apply();
        start("");
        typeKeys("سل");
        touchKey("ت","ا");
        typeKeys("م");
        assertEquals("سلتم",field.toString());
        touchKey("Comma",null);
        assertEquals("سلام،",field.toString());
        touchKey("Delete",null);
        assertEquals("سلتم",field.toString());

        start("");
        typeKeys("سلکم");
        touchKey("Space",null);
        assertEquals("سلکم ",field.toString());

        config.prefs.edit().putString("typingActive","en").apply();
        start("");
        typeKeys("he");
        touchKey("k","l");
        typeKeys("lo");
        assertEquals("heklo",field.toString());
        touchKey("Space",null);
        assertEquals("hello ",field.toString());
        touchKey("Delete",null);
        assertEquals("heklo",field.toString());

        config.prefs.edit().putString("typingActive","fr").apply();
        start("");
        typeKeys("b");
        touchKey("p","o");
        typeKeys("njour");
        assertEquals("bpnjour",field.toString());
        touchKey("Space",null);
        assertEquals("bonjour ",field.toString());
        touchKey("Delete",null);
        assertEquals("bpnjour",field.toString());
    }

    @Test public void autocorrectionLeavesProtectedAndAmbiguousTextAlone()throws Exception {
        ime=Robolectric.buildService(KeyboardService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        config.prefs.edit().putString("typingActive","fa").putBoolean(LanguageSettings.PREDICT,true)
                .putBoolean(LanguageSettings.AUTOCORRECT,true).putBoolean(LanguageSettings.TOUCH,true).apply();
        int text=android.text.InputType.TYPE_CLASS_TEXT;
        attachRealEditor(text,EditorInfo.IME_ACTION_NONE,null);
        for (String literal : new String[]{"سلیم","سلامت","سللم","نشانی.سلکم","id_سلکم","سلكم.com","asسلکم","نمي‌دانم"}) {
            start(literal);
            touchKey("Space",null);
            assertEquals(literal+" ",field.toString());
        }
        start("سلکم");
        ic.setComposingRegion(0,field.length());
        touchKey("Space",null);
        assertFalse(field.toString().contains("سلام"));
        for (int type : new int[]{text|0x80,text|0x10,text|0xb0,text|0x20,text|0x60,text}) {
            info.inputType=type;
            info.hintText=type==text?"One-time code":null;
            start("");
            int before=reads;
            typeKeys("سلکم");
            touchKey("Space",null);
            assertEquals("سلکم ",field.toString());
            assertEquals(before,reads);
        }
        info.hintText=null;
        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("");
        int before=reads;
        typeKeys("سلکم");
        touchKey("Space",null);
        assertEquals("سلکم ",field.toString());
        assertEquals(before,reads);
        assertFalse(config.prefs.contains(PersonalWords.DATA));
    }

    private void writing(){tap("Open tools");assertNotNull("close",find(view,"Close panel"));assertNotNull("Emoji",find(view,"Emoji"));tap("Open writing tools");}
    @After public void close(){if(ime!=null)ime.onDestroy();}
    @Test public void actualKeyboard()throws Exception{
        ime=Robolectric.buildService(VoiceTypingService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        LanguageModel model=LanguageModel.GEMMA;
        assertNull(config.selected());
        assertFalse(config.enabled(LanguageSettings.ENABLE));
        assertFalse(config.enabled(LanguageSettings.PREDICT));
        assertFalse(config.enabled(LanguageSettings.WARM));
        SettingsActivity settings=Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root=settings.getWindow().getDecorView();
        root.findViewWithTag("On-device AI").performClick();
        assertNull(config.selected());
        assertFalse(config.files.any(model));
        assertNull(root.findViewWithTag("Writing tools"));
        assertNull(root.findViewWithTag("Keep model in memory"));
        assertFalse(config.files.any(model));
        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        config.files.install(model,s->{});
        config.checked(model,true);
        assertTrue(config.activate(model));
        assertTrue(config.ready(model));
        for(String tag:new String[]{"Writing tools","Word suggestions","Keep model in memory"})
            root.findViewWithTag(tag).performClick();
        assertTrue(config.enabled(LanguageSettings.ENABLE));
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
        tap("Complete word help");assertEquals("help ",field.toString());
        start("thank");
        tap("Show typing keyboard");tap("Space");waitFor("Insert word you");
        tap("Insert word you");assertEquals("thank you ",field.toString());
        config.prefs.edit().putBoolean("developerMode",true).apply();
        start("how are");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert word you, model");
        assertEquals("how are ",field.toString());
        tap("Insert word you, model");assertEquals("how are you ",field.toString());
        config.prefs.edit().putBoolean("developerMode",false).apply();
        // Persian assistance is independent of model-only predictions.
        config.prefs.edit().putString("typingActive","fa").apply();
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert word");

        CountDownLatch allowModel=new CountDownLatch(1);
        ExecutorService decoder=ReflectionHelpers.getField(ime,"worker");
        decoder.execute(()->{
            try{allowModel.await(10,TimeUnit.SECONDS);}
            catch(InterruptedException e){Thread.currentThread().interrupt();}
        });
        start("با توجه");
        tap("Show typing keyboard");tap("Space");idle(240);waitFor("Insert dictionary word به");
        View pair=find(view,"Insert dictionary word به");
        assertTrue(((android.widget.TextView)pair).getText().toString().contains("به"));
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
        assertEquals("با توجه به ",field.toString());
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
        LanguageModel other=LanguageModel.GEMMA_1B;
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
        tap("Complete word سلام");assertEquals("سلام ",field.toString());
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
        ime=Robolectric.buildService(VoiceTypingService.class).create().get();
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
    @Test public void singleModelWritingAndPrediction()throws Exception{
        ime=Robolectric.buildService(VoiceTypingService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        LanguageModel model=LanguageModel.valueOf(System.getProperty("tinyasr.fixture.model","GEMMA"));
        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        config.files.install(model,s->{});
        config.checked(model,true);
        config.prefs.edit().putString(LanguageSettings.SELECT,model.name())
                .putBoolean(LanguageSettings.ENABLE,true).putBoolean(LanguageSettings.PREDICT,true)
                .putBoolean(LanguageSettings.WARM,true).apply();
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        mem.totalMem=mem.availMem=8L<<30;
        Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(mem);
        attachEditor();

        start("how are");tap("Show typing keyboard");tap("Space");
        assertEquals("how are ",field.toString());
        for(int i=0;i<220&&find(view,"Insert word you")==null;i++){Thread.sleep(25);idle(25);}
        Object request=ReflectionHelpers.getField(ime,"wordRequest");
        assertNotNull("Prediction: "+LanguageRunner.status(model,true)+", request="+(request!=null)
                +", waiting="+(request!=null&&Boolean.TRUE.equals(ReflectionHelpers.getField(request,"waitingForModel")))
                +", reads="+reads+
                ", toolbar="+(ReflectionHelpers.getField(ime,"wordStrip")!=null)
                +", eligible="+ReflectionHelpers.callInstanceMethod(ime,"canPredict"),find(view,"Insert word you"));
        tap("Insert word you");
        assertEquals("how are you ",field.toString());

        String original="She go to schol every day.";
        start(original);writing();tap("Correct text");waitFor("Replace text");
        assertEquals(original,field.toString());
        tap("Replace text");assertEquals("She goes to school every day.",field.toString());
        tap("Undo writing");assertEquals(original,field.toString());

        if(model==LanguageModel.GEMMA){
            String meeting="The meeting start at nine tomorrow.";
            start(meeting);writing();tap("Correct text");waitFor("Replace text");
            assertEquals(meeting,field.toString());
            tap("Replace text");assertEquals("The meeting starts at nine tomorrow.",field.toString());
            tap("Undo writing");assertEquals(meeting,field.toString());
        }

        String[][] fixtures={
            {"Continue text","See you tomorrow at","Insert continuation"},
            {"Formal text","hey can you send the file today?","Replace text"},
            {"Concise text","I am writing to let you know that we have completed the work.","Replace text"},
            {"Translate to English","جلسه ساعت سه شروع می‌شود.","Replace text"},
            {"Translate to Spanish","The train leaves at noon.","Replace text"}
        };
        for(String[] item:fixtures){
            start(item[1]);writing();tap(item[0]);waitFor(item[2]);
            assertEquals(item[1],field.toString());
            tap("Cancel proposal");
            assertEquals(item[1],field.toString());
        }
        config.files.remove(model);
    }

    @Test public void runtimeStatusAndDeferredFileCheck()throws Exception{
        ime=Robolectric.buildService(VoiceTypingService.class).create().get();
        LanguageSettings config=new LanguageSettings(ime,new ModelStore(ime).prefs);
        LanguageModel model=LanguageModel.GEMMA;
        Files.copy(Paths.get(".deps",model.file),config.files.path(model).toPath());
        config.files.install(model,s->{});
        config.prefs.edit().putString(LanguageSettings.SELECT,model.name())
                .putBoolean(LanguageSettings.ENABLE,true).apply();
        assertTrue(config.checkNeeded(model));
        assertFalse(config.enabled(LanguageSettings.ENABLE));
        assertTrue(config.verifyIfNeeded(model,s->{},()->false));
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        mem.totalMem=mem.availMem=2L<<30;
        Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(mem);
        attachEditor();
        String sample="She go to school every day.";
        start(sample);
        writing();tap("Correct text");
        for(int i=0;i<120&&!hasText(view,"below the local model memory requirement");i++){
            Thread.sleep(20);idle(25);
        }
        assertTrue(hasText(view,"below the local model memory requirement"));
        assertEquals(sample,field.toString());
        assertTrue(LanguageRunner.status(model,false).contains("memory requirement"));

        mem.totalMem=mem.availMem=8L<<30;
        Shadows.shadowOf(ime.getSystemService(ActivityManager.class)).setMemoryInfo(mem);
        start(sample);
        writing();tap("Correct text");waitFor("Replace text");
        assertTrue(config.ready(model));
        assertTrue(LanguageRunner.status(model,false).contains("Model responded"));
        tap("Replace text");
        assertEquals("She goes to school every day.",field.toString());
        config.files.remove(model);
    }
    @Test public void automaticIntegrityAndSeparateRepair()throws Exception{
        ime=Robolectric.buildService(VoiceTypingService.class).create().get();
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
