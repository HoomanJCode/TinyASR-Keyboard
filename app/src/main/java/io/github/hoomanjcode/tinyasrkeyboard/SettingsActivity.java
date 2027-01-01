package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import java.io.InputStream;
import java.io.OutputStream;

public final class SettingsActivity extends Activity {
    private enum Page {
        HOME("TinyASR Keyboard"), AI("On-device AI"), AI_INFO("Writing information"), VOICE("Voice typing"), LANGUAGES("Languages"),
        FILES("Model files"), PREFERENCES("Preferences"), THEME("Theme"),
        CLIPBOARD("Clipboard"), SETUP("Keyboard setup"), TRY("Try your keyboard"), PRIVACY("Privacy"), ABOUT("About");
        final String title;
        Page(String title){this.title=title;}
    }

    static final String KEYBOARD_TEST_EDITOR="io.github.hoomanjcode.tinyasrkeyboard.test-editor";
    private static final int EXPORT_BACKUP=21, IMPORT_BACKUP=22;
    private boolean includeBackupWords,backupBusy;
    private Page testReturn=Page.HOME;
    private ModelStore store;
    private SettingsUi ui;
    private Page page;
    private boolean dark,busy,permissionGranted;
    private static final String SETUP_SEEN="keyboardSetupSeen";
    private TextView enableValue,activeValue,downloadStatus,dictionaryStatus,setupTitle,setupHint;
    private Button setupDone;
    private ProgressBar setupProgress;
    private LinearLayout batteryOptions;
    private boolean setupFilesReady,permissionDenied;
    private List<String> setupLanguages;
    private Switch borderSwitch;
    private SeekBar heightSlider;
    private TextView heightLabel;
    private KeyboardPreview example;
    private String previewLanguage;
    private LinearLayout developerOptions;
    // Only verification/removal are activity jobs. The service owns all network transfers.
    private Thread operation;
    private final SharedPreferences.OnSharedPreferenceChangeListener transferListener=(prefs,key)->syncTransfer();
    private void syncTransfer(){
        if(isDestroyed()||store==null||operation!=null)return;
        boolean wasBusy=busy;
        busy=DownloadService.busy();
        if(busy)updateProgress(DownloadService.status(this));
        else if(wasBusy){
            lastError=aiStatus=DownloadService.status(this);
        }
        if(page!=null&&wasBusy!=busy)refresh();
    }
    private void beginTransfer(String request){
        if(busy||DownloadService.busy())return;
        aiStatus=lastError="";
        DownloadService.start(this,request);
        syncTransfer();
        if(!busy){refresh();msg(DownloadService.status(this));return;}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                &&!DownloadService.state(this).getBoolean("asked",false)){
            DownloadService.state(this).edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);
        }
    }
    private void resumeControls(boolean writing){resumeControls(writing,false);}
    private void resumeControls(boolean writing,boolean dictionary){
        String pending=DownloadService.pending(this);
        if(busy||pending.isEmpty()||DownloadService.ai(pending)!=writing||
                DownloadService.dictionary(pending)!=dictionary)return;
        String status=DownloadService.status(this);
        String label=DownloadService.dictionary(pending)?"Previously selected typing dictionaries":"Previously selected speech files";
        if(writing){
            try{label=LanguageModel.valueOf(pending.substring(pending.indexOf(':')+1)).label;}
            catch(IllegalArgumentException outdated){return;}
        }
        ui.group("Interrupted transfer").entry("download","Resume download",label+" · "+
                (status.startsWith("Downloading")||status.contains("%")?"Saved progress":status),
                ()->beginTransfer(pending));
        ui.block(ui.pill("Cancel · keep partial files",false,()->{
            DownloadService.forget(this,pending);
            aiStatus=lastError="";
            refresh();
        }),8);
    }
    private String lastError="",progress="";
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private List<String> typing(){return TypingLayouts.sanitize(store.prefs.getString("typingLayouts","en"));}
    private String mib(long bytes){return String.format(Locale.ROOT,"%.1f MiB",bytes/1048576.);}

    private VoiceNoteOrb noteOrb;
    private TextView orbSummary;
    void orbStatus(){
        if(orbSummary==null||page!=Page.VOICE||store==null)return;
        boolean enabled=store.prefs.getBoolean(VoiceNote.ENABLED,false);
        SettingsUi.dependent(ui.body.findViewWithTag("Show over other apps"),enabled);
        if(!enabled)return;
        String hint;
        if(VoiceOrbService.active())hint="On. Tap to stop, or use Stop orb in the notification.";
        else if(!VoiceOrbService.notifications(this))hint="Allow notifications for an ongoing Stop orb control. Return here and tap again.";
        else if(!Settings.canDrawOverlays(this))hint="Allow TinyASR to display over other apps in Android settings. Return here and tap again to start.";
        else hint="Tap to show a TinyASR shortcut until stopped. The microphone only runs inside the open note panel.";
        orbSummary.setText(hint);
    }
    private void toggleOverlay(){
        if(!hasWindowFocus()||isFinishing())return;
        if(VoiceOrbService.active()){VoiceOrbService.stop();orbStatus();return;}
        if(!store.prefs.getBoolean(VoiceNote.ENABLED,false)){msg("Enable Voice note orb first.");return;}
        try{
            if(!VoiceOrbService.notifications(this)){
                if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        !=PackageManager.PERMISSION_GRANTED&&!store.prefs.getBoolean("note.notified",false)){
                    store.prefs.edit().putBoolean("note.notified",true).apply();
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},72);
                }else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
            }else if(!Settings.canDrawOverlays(this)){
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
            }else if(!VoiceOrbService.start(this))msg("Cannot show the orb. Use Open voice note.");
        }catch(RuntimeException unavailable){msg("Floating orb unavailable. Use Open voice note.");}
        orbStatus();
    }
    private void syncOrb(){
        if(noteOrb!=null){noteOrb.remove();noteOrb=null;}
        if(store==null||page==Page.SETUP||page==Page.TRY||!hasWindowFocus()
                ||!store.prefs.getBoolean(VoiceNote.ENABLED,false)||!VoiceNoteActivity.unlocked(this))return;
        View content=findViewById(android.R.id.content);
        if(content instanceof FrameLayout)noteOrb=new VoiceNoteOrb(this,store.prefs,(FrameLayout)content);
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if(key!=null&&(LanguageSettings.verificationKey(key)||LanguageSettings.SELECT.equals(key)
                ||LanguageSettings.FILES_CHANGED.equals(key)||key.startsWith("checkedSpeech.")
                ||key.startsWith("badSpeech.")||key.equals("speechLanguages"))){
            if(!busy&&(page==Page.AI||page==Page.VOICE))refresh();
        }
        if(VoiceNote.ENABLED.equals(key)){
            if(!prefs.getBoolean(key,false))VoiceOrbService.stop();
            syncOrb();orbStatus();
        }
        if(KeyboardDesign.STYLE.equals(key)&&borderSwitch!=null)
            SettingsUi.dependent(ui.body.findViewWithTag("Key borders"),!KeyboardDesign.style(prefs).forceBorder());
        if("keyBorders".equals(key)&&borderSwitch!=null){
            borderSwitch.setChecked(prefs.getBoolean(key,false));
        }
        if(example!=null&&("keyBorders".equals(key)||"theme".equals(key)||"height".equals(key)||
                "typingActive".equals(key)||"typingLayouts".equals(key)||"numberRow".equals(key)||
                KeyboardDesign.LAYOUT.equals(key)||KeyboardDesign.STYLE.equals(key)||
                NumberPad.SHORTCUT.equals(key)||"mirrorVoice".equals(key)||"quickSwitch".equals(key)))example.refresh();
        if(page==Page.THEME&&(KeyboardDesign.LAYOUT.equals(key)||KeyboardDesign.STYLE.equals(key))){
            View value=getWindow().getDecorView().findViewWithTag(key);
            if(value instanceof TextView)((TextView)value).setText(KeyboardDesign.LAYOUT.equals(key)
                    ?KeyboardDesign.geometry(prefs).label:KeyboardDesign.style(prefs).label);
        }
        if("height".equals(key)&&heightSlider!=null){
            int value=prefs.getInt(key,48);
            heightSlider.setProgress(value);
            heightLabel.setText("Key height · "+value+" dp");
        }
        if("developerMode".equals(key)){
            boolean enabled=prefs.getBoolean(key,false);
            if(!enabled)prefs.edit().remove("lastCaptureSummary").apply();
            if(developerOptions!=null)SettingsUi.dependent(developerOptions,enabled);
        }
    };

    @Override public void onCreate(Bundle saved){
        int theme=getSharedPreferences("keyboard",MODE_PRIVATE).getInt("theme",0);
        dark=theme==2||(theme==0&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)
                ==Configuration.UI_MODE_NIGHT_YES);
        setTheme(dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                |WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        try{store=new ModelStore(this);}
        catch(Exception unavailable){
            TextView error=new TextView(this);
            error.setText("Model catalog unavailable");
            error.setGravity(Gravity.CENTER);
            setContentView(error);
            return;
        }
        store.prefs.registerOnSharedPreferenceChangeListener(changed);
        DownloadService.state(this).registerOnSharedPreferenceChangeListener(transferListener);
        syncTransfer();
        if(saved!=null){
            includeBackupWords=saved.getBoolean("includeBackupWords",false);
            show(Page.valueOf(saved.getString("section","HOME")));
        }
        else open(getIntent());
    }
    @Override protected void onSaveInstanceState(Bundle out){
        if(page!=null)out.putString("section",page.name());
        out.putBoolean("includeBackupWords",includeBackupWords);
        super.onSaveInstanceState(out);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        if(store!=null)open(intent);
    }
    private void open(Intent intent){
        String target=intent.getStringExtra("page");
        if("voice-language".equals(target)){
            show(Page.LANGUAGES);
            getWindow().getDecorView().post(()->{
                if(page==Page.LANGUAGES&&!isFinishing()&&!isDestroyed())selectMany(true);
            });
        }else if("languages".equals(target))show(Page.LANGUAGES);
        else if("voice".equals(target))show(Page.VOICE);
        else if("ai".equals(target))show(Page.AI);
        else if("clipboard".equals(target))show(Page.CLIPBOARD);
        else if(Intent.ACTION_MAIN.equals(intent.getAction())&&!store.prefs.getBoolean(SETUP_SEEN,false))
            show(Page.SETUP);
        else show(Page.HOME);
    }
    @Override public void onBackPressed(){
        if(page==null||page==Page.HOME)super.onBackPressed();
        else{
            if(page==Page.SETUP)store.prefs.edit().putBoolean(SETUP_SEEN,true).apply();
            show(page==Page.FILES?Page.LANGUAGES:page==Page.TRY?testReturn:page==Page.AI_INFO?Page.AI:Page.HOME);
        }
    }
    @Override public void onResume(){
        super.onResume();
        if(page==Page.SETUP){
            if(permissionGranted!=allowed()||!setupLanguages.equals(store.speech())||
                    setupFilesReady!=store.ready(store.plan()))show(page);
            else updateSetup();
        }else if(page==Page.VOICE)show(page);
        else if(!busy&&(page==Page.AI||page==Page.FILES||page==Page.LANGUAGES))refresh();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        VoiceOrbService.settingsFocus(this,focused);
        syncOrb();orbStatus();
        // Android's keyboard picker can dismiss without pausing this activity.
        if(focused&&page==Page.SETUP&&setupDone!=null)updateSetup();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==72)orbStatus();
        if(request==10&&(page==Page.SETUP||page==Page.VOICE)){
            permissionDenied=!allowed()&&!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
            show(page);
        }
    }
    @Override public void onPause(){
        VoiceOrbService.settingsFocus(this,false);
        super.onPause();
    }
    @Override public void onDestroy(){
        VoiceOrbService.settingsFocus(this,false);
        if(noteOrb!=null){noteOrb.remove();noteOrb=null;}
        if(store!=null)store.prefs.unregisterOnSharedPreferenceChangeListener(changed);
        DownloadService.state(this).unregisterOnSharedPreferenceChangeListener(transferListener);
        if(operation!=null)operation.interrupt();
        super.onDestroy();
    }

    private void show(Page next){
        page=next;orbSummary=null;
        enableValue=activeValue=downloadStatus=dictionaryStatus=setupTitle=setupHint=null;
        setupDone=null;
        setupProgress=null;
        batteryOptions=null;
        borderSwitch=null;
        heightSlider=null;
        heightLabel=null;
        example=null;developerOptions=null;
        ui=new SettingsUi(this,store.prefs,dark,next.title,next==Page.HOME?null:this::onBackPressed);
        switch(next){
            case HOME:home();break;
            case AI:ai();break;
            case AI_INFO:aiInformation();break;
            case VOICE:voice();break;
            case LANGUAGES:languages();break;
            case FILES:files();break;
            case PREFERENCES:preferences();break;
            case THEME:theme();break;
            case TRY:tryKeyboard();break;
            case CLIPBOARD:clipboard();break;
            case SETUP:setup();break;
            case PRIVACY:privacy();break;
            case ABOUT:about();break;
        }
        syncOrb();
    }
    private void link(SettingsUi.Group group,String icon,Page target,String detail){
        group.entry(icon,target.title,detail,()->show(target));
    }
    private void home(){
        SettingsUi.Group speech=ui.group("Speech");
        link(speech,"keyboard",Page.SETUP,"Keyboard, microphone and offline speech");
        link(speech,"mic",Page.VOICE,"Live typing and Termux");
        link(speech,"globe",Page.LANGUAGES,busy?"Download in progress":"Speech, layouts and model files");
        SettingsUi.Group keys=ui.group("Keyboard");
        keys.entry("keyboard","Try your keyboard","Practice typing, voice and on-device AI with sample text.",
                ()->openTest(Page.HOME));
        link(keys,"sliders",Page.PREFERENCES,"Height, numbers and feedback");
        link(keys,"theme",Page.THEME,"Appearance and key borders");
        link(keys,"writing",Page.AI,"Optional writing tools and word suggestions");
        link(keys,"clipboard",Page.CLIPBOARD,"Paste and selection controls");
        SettingsUi.Group support=ui.group("Support");
        link(support,"lock",Page.PRIVACY,"Data and permissions");
        link(support,"info",Page.ABOUT,"Version and developer options");
    }
    private boolean allowed(){
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    private void microphone(SettingsUi.Group group){
        permissionGranted=allowed();
        if(permissionGranted)group.entry("mic","Microphone","Permission granted",null);
        else if(permissionDenied)group.entry("mic","Allow microphone","Open Permissions in Android app settings",
                ()->openSystem(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package",getPackageName(),null))));
        else group.entry("mic","Allow microphone","Required to start dictation",
                ()->requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10));
    }
    private void openSystem(Intent intent){
        try{startActivity(intent);}
        catch(ActivityNotFoundException|SecurityException unavailable){
            msg("This shortcut is unavailable. Open Android Settings to make the change.");
        }
    }
    private void setup(){
        LinearLayout welcome=ui.column();
        welcome.setBackground(ui.shape(ui.highlight,20));
        welcome.setPadding(dp(18),dp(15),dp(18),dp(15));
        setupTitle=ui.text("",18,0xff163348);
        setupTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        setupTitle.setAccessibilityHeading(true);
        welcome.addView(setupTitle);
        setupHint=ui.text("",14,0xff163348);
        setupHint.setPadding(0,dp(4),0,0);
        welcome.addView(setupHint);
        setupProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        setupProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setupProgress.setProgressTintList(ColorStateList.valueOf(0xff174c7c));
        setupProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x33174c7c));
        setupProgress.setMax(4);
        LinearLayout.LayoutParams track=new LinearLayout.LayoutParams(-1,dp(8));
        track.topMargin=dp(10);
        welcome.addView(setupProgress,track);
        ui.block(welcome,12);

        SettingsUi.Group system=ui.group("Android");
        enableValue=system.entry("keyboard","Enable keyboard","",
                ()->openSystem(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        activeValue=system.entry("switch","Active keyboard","",()->{
            if(enabled())getSystemService(InputMethodManager.class).showInputMethodPicker();
            else openSystem(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        });
        microphone(system);

        setupLanguages=store.speech();
        ModelStore.Plan plan=store.plan(setupLanguages);
        setupFilesReady=store.ready(plan);
        List<String> names=new ArrayList<>();
        if(setupLanguages.size()>3)names.add(setupLanguages.size()+" selected");
        else for(String code:setupLanguages)names.add(ModelStore.display(code));
        ui.group("Offline speech").entry("globe","Speech languages",String.join(", ",names),()->selectMany(true));
        downloadControls(plan);

        SettingsUi.Group optional=ui.group(null);
        batteryOptions=optional.container;
        optional.entry("battery","Battery optimization · Optional",
                "If downloads stall while your phone is idle, you can exempt TinyASR Keyboard in Android. This may use more battery.",
                ()->{
                    if(offerBatterySettings())openSystem(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    else updateSetup();
                });
        setupDone=ui.pill("",true,this::onBackPressed);
        ui.block(setupDone,16);
        updateSetup();
        testField();
    }
    private boolean offerBatterySettings(){
        PowerManager power=getSystemService(PowerManager.class);
        return power!=null&&SetupStatus.offerBatterySettings(Build.VERSION.SDK_INT,
                ()->power.isIgnoringBatteryOptimizations(getPackageName()));
    }
    private boolean ours(ComponentName name){
        return new ComponentName(this,KeyboardService.class).equals(name)||
                new ComponentName(this,VoiceTypingService.class).equals(name);
    }
    private boolean enabled(){
        InputMethodManager imm=getSystemService(InputMethodManager.class);
        for(InputMethodInfo info:imm.getEnabledInputMethodList())
            if(ours(info.getComponent()))return true;
        return false;
    }
    private boolean selected(){
        if(Build.VERSION.SDK_INT>=34){
            InputMethodInfo active=getSystemService(InputMethodManager.class).getCurrentInputMethodInfo();
            if(active!=null)return ours(active.getComponent());
        }
        String id=Settings.Secure.getString(getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return id!=null&&ours(ComponentName.unflattenFromString(id));
    }
    private void updateSetup(){
        boolean enabled=enabled();
        SetupStatus status=new SetupStatus(enabled,enabled&&selected(),permissionGranted,setupFilesReady);
        setupProgress.setProgress(status.completed);
        setupTitle.setText(status.ready()?"Ready for voice typing":status.completed+" of 4 steps complete");
        setupHint.setText(status.guidance());
        enableValue.setText(status.enabled?"Enabled":"Open Android keyboard settings");
        activeValue.setText(status.selected?"TinyASR selected":status.enabled?"Choose TinyASR Keyboard":"Enable TinyASR first");
        batteryOptions.setVisibility(offerBatterySettings()?View.VISIBLE:View.GONE);
        setupDone.setText(status.ready()?"Continue to settings":"Finish later");
    }
    private void openTest(Page back){
        testReturn=back;
        show(Page.TRY);
    }
    private void tryKeyboard(){
        SettingsUi.Group controls=ui.group(null);
        controls.entry("switch","Choose Android keyboard",
                selected()?"TinyASR is selected":"Choose a TinyASR input method or enable it in Android.",
                ()->{
                    if(enabled())getSystemService(InputMethodManager.class).showInputMethodPicker();
                    else openSystem(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
                });
        EditText input=newTestEditor();
        ui.block(input,16);
        LinearLayout buttons=new LinearLayout(this);
        Button sample=ui.pill("Use sample text",false,()->{
            String text="She go to school every day.";
            input.setText(text);
            input.setSelection(text.length());
            openTestIme(input);
        });
        Button clear=ui.pill("Clear",false,()->input.setText(""));
        clear.setTag("Clear");
        buttons.addView(sample,new LinearLayout.LayoutParams(0,-2,1));
        buttons.addView(clear,new LinearLayout.LayoutParams(0,-2,1));
        ui.block(buttons,8);
        ui.block(ui.pill("Open keyboard",true,()->openTestIme(input)),8);
        ui.block(ui.text("Try typing or tap the microphone. For local AI, try Tools → Writing. This page clears its text when you leave.",13,ui.quiet),10);
    }
    private void openTestIme(EditText input){
        input.requestFocus();
        input.post(()->{
            if(page==Page.TRY&&input.isAttachedToWindow()&&input.hasFocus())
                getSystemService(InputMethodManager.class).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
        });
    }
    private void testField(){
        EditText input=newTestEditor();
        ui.block(input,20);
        TextView note=ui.text("Tap the microphone to speak. Tap Stop to finish without sending.",13,ui.quiet);
        note.setPaddingRelative(dp(8),0,dp(8),0);
        ui.block(note,8);
    }
    private EditText newTestEditor(){
        EditText input=new EditText(this);
        input.setSaveEnabled(false);
        input.setSaveFromParentEnabled(false);
        input.setFreezesText(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        input.setPrivateImeOptions(KEYBOARD_TEST_EDITOR);
        input.setTag("Try your keyboard input");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NONE);
        input.setHint("Try your keyboard");
        input.setTextColor(ui.ink);
        input.setHintTextColor(ui.quiet);
        input.setBackground(ui.shape(ui.card,18));
        input.setMinLines(2);
        input.setGravity(Gravity.TOP|Gravity.START);
        input.setPadding(dp(16),dp(12),dp(16),dp(12));
        return input;
    }
    private void voice(){
        SettingsUi.Group g=ui.group("Dictation");
        if(ParallelPolicy.configured(store))
            g.toggle("wave","Parallel speech recognition",
                    "Experimental. In Auto, choose two or three verified speech languages including Persian and English. "
                    +"An optional verified Gemma model can help choose between aligned candidates. "
                    +"Uses more battery, RAM and CPU. Falls back to Auto when necessary.",
                ParallelSpeech.PREF,false);
        g.toggle("sliders","Audio preprocessing",
                "Reduce DC offset and very low rumble before recognition. Applies to the next recording. "
                +"Turn off to compare the original signal.",AudioPipeline.PREPROCESS,false);
        g.toggle("wave","Live typing","Commit chunks as you speak. Turn off to review privately until Stop. Hold Stop to discard.",
                "liveTyping",true);
        g.toggle("code","Termux voice typing","Tap Stop to review, then Insert for one line without Enter. Hidden password prompts cannot be detected. Avoid passwords, secrets and interactive or raw prompts. Even one character can trigger an action.",
                TermuxInput.PREFERENCE,false);
        SettingsUi.Group notes=ui.group("Voice note");
        notes.container.setFilterTouchesWhenObscured(true);
        notes.toggle("mic","Voice note orb",
                "Show a movable microphone in TinyASR settings. Tap to record, then stop to append text privately on this device. Paste from Clipboard → Voice note.",
                VoiceNote.ENABLED,false);
        orbSummary=notes.entry("wave","Show over other apps","",this::toggleOverlay);
        orbStatus();
        notes.entry("keyboard","Open voice note","Review or clear saved text without starting the microphone.",
                ()->VoiceNoteActivity.open(this,false));
        microphone(ui.group("Access"));
        testField();
    }
    private void preview(){
        example=new KeyboardPreview(this,store.prefs);
        ui.block(example,14);
    }
    private void preferences(){
        preview();
        SettingsUi.Group group=ui.group("Keyboard switching");
        group.entry("keyboard","Android keyboard picker","Enable both in Android settings. Keyboard opens letters. Voice Typing opens the voice panel. Neither starts recording.",()->getSystemService(InputMethodManager.class).showInputMethodPicker());
        group.toggle("switch","Quick switch","Show the other panel key. Switching panels leaves the Android keyboard selection unchanged.",
                "quickSwitch",true);
        group.toggle("hand","Left-handed voice panel","Mirror the voice shortcuts only. Letter keys stay in place.",
                "mirrorVoice",false);
        group.toggle("numbers","Keep ?123 open","Stay on symbols until you switch. Turn off to return to letters after Space.",
                "keepSymbols",true);
        group=ui.group("Keys");
        group.toggle("numbers","Number row","Show digits in a separate row instead of small number hints.",
                "numberRow",false);
        group.toggle("numbers","Number pad shortcut","Show 123 on the upper voice row. Numeric fields always open the number pad.",
                NumberPad.SHORTCUT,true);
        group.toggle("keyboard","Keypress preview","Show the character above your finger as you type.",
                KeyPreview.ENABLED,true);
        group.toggle("feedback","Key touch feedback","Use the device’s keyboard vibration setting.",
                "haptic",true);
        SettingsUi.Group learning=ui.group("Personalization");
        learning.toggle("edit","Learn word pairs","Remember manually typed word pairs and confirmed corrections on this device. Turn on Word suggestions to see them. Turning this off stops learning and use.",PersonalWords.LEARN,true);
        learning.entry("close","Clear learned words","Erase learned word pairs and corrections across both keyboards.",()->
                new AlertDialog.Builder(this).setTitle("Clear learned words?")
                .setMessage("Remove all word pairs stored on this device?")
                .setNegativeButton("Cancel",null).setPositiveButton("Clear",(dialog,which)->{
                    store.prefs.edit().remove(PersonalWords.DATA).putLong(PersonalWords.CLEAR,System.nanoTime()).apply();msg("Learned words cleared");
                }).show());
        LinearLayout height=ui.column();
        height.setPadding(dp(16),dp(12),dp(16),dp(8));
        int current=store.prefs.getInt("height",48);
        TextView label=ui.text("Key height · "+current+" dp",16,ui.ink);
        heightLabel=label;
        height.addView(label);
        SeekBar slider=new SeekBar(this);
        heightSlider=slider;
        slider.setContentDescription("Key height in dp");
        slider.setMin(40);
        slider.setMax(64);
        slider.setProgress(current);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
            public void onProgressChanged(SeekBar s,int value,boolean user){
                if(user){
                    store.prefs.edit().putInt("height",value).apply();
                }
            }
        });
        height.addView(slider,-1,dp(48));
        group.add(height);
        SettingsUi.Group backup=ui.group("Backup and restore");
        backup.entry("files","Export keyboard backup","Save settings and, optionally, learned words to a local file.",this::askExportBackup);
        backup.entry("files","Restore keyboard backup","Review a local file before applying settings and learned entries.",()->chooseBackupFile(false,false));
        SettingsUi.Group gestures=ui.group("Gestures");
        gestures.entry("keyboard","Space","Tap for one space. Swipe horizontally to move the cursor.",null);
        gestures.entry("globe","Typing language key","Tap to switch typing language. Hold to choose an Android keyboard. Tools also has the Android picker.",null);
    }
    private void askExportBackup(){
        new AlertDialog.Builder(this).setTitle("Export keyboard backup")
                .setMessage("Choose a local file. Learned words are optional and readable in the file. "
                        +"Model files and clipboard history are excluded.")
                .setNegativeButton("Cancel",null)
                .setNeutralButton("Settings and words",(dialog,which)->chooseBackupFile(true,true))
                .setPositiveButton("Settings only",(dialog,which)->chooseBackupFile(true,false)).show();
    }

    private void chooseBackupFile(boolean export,boolean words){
        if(backupBusy)return;
        if(export)includeBackupWords=words;
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .setType("application/json").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        if(export)intent.putExtra(Intent.EXTRA_TITLE,"TinyASR-keyboard-backup.json");
        try{startActivityForResult(intent,export?EXPORT_BACKUP:IMPORT_BACKUP);}
        catch(ActivityNotFoundException|SecurityException unavailable){msg("Android file picker unavailable");}
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT_BACKUP&&request!=IMPORT_BACKUP||result!=RESULT_OK||data==null||store==null)return;
        Uri file=data.getData();
        if(file==null||!"content".equals(file.getScheme())||backupBusy){
            msg("Choose a file in the Android file picker");
            return;
        }
        backupBusy=true;
        boolean words=includeBackupWords;
        new Thread(()->{
            try{
                if(request==EXPORT_BACKUP){
                    byte[] bytes=KeyboardBackup.encode(store.prefs,store.languages(),words);
                    try(OutputStream out=getContentResolver().openOutputStream(file,"wt")){
                        if(out==null)throw new java.io.IOException("File unavailable");
                        out.write(bytes);
                    }
                    runOnUiThread(()->{backupBusy=false;if(!isDestroyed())msg("Keyboard backup saved");});
                }else{
                    KeyboardBackup.Document backup;
                    try(InputStream in=getContentResolver().openInputStream(file)){
                        backup=KeyboardBackup.decode(in,store.languages());
                    }
                    runOnUiThread(()->{backupBusy=false;if(!isDestroyed()&&!isFinishing())reviewBackup(backup);});
                }
            }catch(Exception failed){
                runOnUiThread(()->{
                    backupBusy=false;
                    if(!isDestroyed())msg(request==EXPORT_BACKUP?"Could not save the backup":"Invalid or unsupported keyboard backup");
                });
            }
        },"keyboard-backup").start();
    }

    private void reviewBackup(KeyboardBackup.Document backup){
        String learned=backup.words==null?"This file has no learned words.":backup.words.size()+" learned entries.";
        AlertDialog.Builder confirm=new AlertDialog.Builder(this).setTitle("Restore keyboard backup?")
                .setMessage(backup.settings.size()+" settings. "+learned
                        +" Settings in the file replace matching settings. Other settings and existing words stay on this device.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Merge",(dialog,which)->restoreBackup(backup,false));
        if(backup.words!=null&&!backup.words.isEmpty())
            confirm.setNeutralButton("Replace matching counts",(dialog,which)->restoreBackup(backup,true));
        confirm.show();
    }

    private void restoreBackup(KeyboardBackup.Document backup,boolean replaceCounts){
        List<String> previous=typing();
        String wanted=(String)backup.settings.get("typingLayouts");
        List<String> requested=wanted==null?previous:TypingLayouts.sanitize(wanted);
        String active=(String)backup.settings.get("typingActive");
        Map<String,Object> remaining=new LinkedHashMap<>(backup.settings);
        if(active!=null&&!requested.contains(active))remaining.remove("typingActive");
        if(previous.containsAll(requested)){
            commitBackup(new KeyboardBackup.Document(remaining,backup.words),replaceCounts,"");
            return;
        }
        if(backupBusy)return;
        backupBusy=true;
        TypingDictionaries dictionaries=new TypingDictionaries(this,store.prefs);
        new Thread(()->{
            List<TypingDictionaries.Pack> downloads=null;
            try{downloads=dictionaries.verifyNeeded(requested,previous);}
            catch(Exception unavailable){/* Keep the previous typing choices. */}
            List<TypingDictionaries.Pack> missing=downloads;
            runOnUiThread(()->{
                backupBusy=false;
                if(isDestroyed()||isFinishing())return;
                boolean current=previous.equals(typing());
                if(missing==null||!current||!missing.isEmpty()){
                    remaining.remove("typingLayouts");
                    remaining.remove("typingActive");
                }
                KeyboardBackup.Document checked=new KeyboardBackup.Document(remaining,backup.words);
                if(missing==null||!current){
                    commitBackup(checked,replaceCounts," Typing layout choices need review.");
                }else if(missing.isEmpty()){
                    commitBackup(checked,replaceCounts,"");
                }else{
                    commitBackup(checked,replaceCounts," Typing layout choices are pending dictionary downloads.");
                    confirmTypingDownload(missing,DownloadService.typing(previous,requested,active));
                }
            });
        },"TinyASR-backup-dictionaries").start();
    }

    private void commitBackup(KeyboardBackup.Document backup,boolean replaceCounts,String typingStatus){
        int skipped=KeyboardBackup.apply(store.prefs,backup,replaceCounts);
        msg((skipped==0?"Keyboard backup restored.":"Settings restored. Some learned entries were skipped.")+typingStatus);
        if(page!=null)show(page);
    }

    private void theme(){
        preview();
        if(previewLanguage!=null)example.demonstrateLanguage(previewLanguage);
        LinearLayout languages=new LinearLayout(this);
        for(String id:List.of("en","fa")){
            String language=id.equals("fa")?"فارسی":"English";
            Button button=ui.pill(language,id.equals(previewLanguage),()->{
                previewLanguage=id;
                example.demonstrateLanguage(id);
                for(int i=0;i<languages.getChildCount();i++)
                    languages.getChildAt(i).setSelected(i==(id.equals("fa")?1:0));
            });
            button.setContentDescription("Preview in "+language);
            button.setSelected(id.equals(previewLanguage));
            languages.addView(button,new LinearLayout.LayoutParams(0,-2,1));
        }
        ui.block(languages,8);
        TextView heading=ui.text("Appearance",13,ui.accent);
        heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(dp(8),0,0,0);
        ui.block(heading,20);
        LinearLayout choices=new LinearLayout(this);
        String[] names={"System","Light","Dark","Blue"};
        int selected=store.prefs.getInt("theme",0);
        for(int i=0;i<names.length;i++){
            int index=i;
            Button b=ui.pill(names[i],i==selected,()->{
                if(index==selected)return;
                if(busy){msg("Finish or cancel the current download first");return;}
                store.prefs.edit().putInt("theme",index).apply();
                recreate();
            });
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)cell.setMarginStart(dp(5));
            choices.addView(b,cell);
        }
        ui.block(choices,8);
        SettingsUi.Group presets=ui.group("Layouts and key styles");
        KeyboardDesign.Geometry geometry=KeyboardDesign.geometry(store.prefs);
        KeyboardDesign.Style style=KeyboardDesign.style(store.prefs);
        TextView layoutValue=presets.entry("keyboard","Typing layout",geometry.label,()->{
            KeyboardDesign.Geometry[] layouts=KeyboardDesign.Geometry.values();
            new AlertDialog.Builder(this).setTitle("Typing layout")
                .setSingleChoiceItems(Arrays.stream(layouts).map(x->x.label).toArray(String[]::new),
                        KeyboardDesign.geometry(store.prefs).ordinal(),(dialog,which)->{
                    store.prefs.edit().putString(KeyboardDesign.LAYOUT,layouts[which].name()).apply();
                    dialog.dismiss();
                }).setNegativeButton("Cancel",null).show();
        });
        TextView styleValue=presets.entry("theme","Key style",style.label,()->{
            KeyboardDesign.Style[] styles=KeyboardDesign.Style.values();
            new AlertDialog.Builder(this).setTitle("Key style")
                .setSingleChoiceItems(Arrays.stream(styles).map(x->x.label).toArray(String[]::new),
                        KeyboardDesign.style(store.prefs).ordinal(),(dialog,which)->{
                    store.prefs.edit().putString(KeyboardDesign.STYLE,styles[which].name()).apply();
                    dialog.dismiss();
                }).setNegativeButton("Cancel",null).show();
        });
        layoutValue.setTag(KeyboardDesign.LAYOUT);
        styleValue.setTag(KeyboardDesign.STYLE);
        borderSwitch=ui.group(null).toggle("borders","Key borders","Outline typing and voice pad keys.","keyBorders",false);
        SettingsUi.dependent(ui.body.findViewWithTag("Key borders"),!style.forceBorder());
        testField();
    }
    private void clipboard(){
        SettingsUi.Group g=ui.group("Editor actions");
        g.conditionalToggle("clipboard","Clipboard actions","Allow clipboard actions and recent previews. Password fields only offer a masked item when Android allows it.","clipboardActions",true,
                nested->nested.toggle("copy","Recent history","Keep up to 4 short copies in memory for 3 minutes. Adds new copies while the keyboard is visible and can access them. Turning history off clears it. Avoid copying secrets.",
                        ClipHistory.KEY,false));
        g.entry("lock","Current copy","One-minute preview. Private items are masked. Tap once to ask the app to paste. History needs Clipboard actions.",null);
    }
    private void ai(){
        LanguageSettings config=new LanguageSettings(this,store.prefs);
        LanguageModel active=config.selected();
        SettingsUi.Group controls=ui.group("On-device typing and writing");
        boolean readyForAI=config.ready(active);
        if(readyForAI)controls.toggle("writing","Writing tools","Review local drafts in Tools → Writing. Check wording and facts before applying.",LanguageSettings.ENABLE,false);
        controls.toggle("keyboard","Word suggestions","Show local completions and next words. An active model can add a suggestion.",LanguageSettings.PREDICT,false);
        String correction="Fix clear spelling errors at word boundaries. Backspace restores what you typed.";
        if(!readyForAI)controls.toggle("writing","Word autocorrection",correction,LanguageSettings.AUTOCORRECT,false);
        else controls.conditionalToggle("writing","Word autocorrection",correction,LanguageSettings.AUTOCORRECT,false,
                nested->nested.toggle("compose","AI assist for word autocorrection","Let a ready local model choose among dictionary spellings or keep yours after Space.",LanguageSettings.SPELL_ASSIST,false));
        controls.conditionalToggle("feedback","Adjacent key correction","Correct clear typos involving neighboring keys in the active layout. Backspace restores what you typed.",LanguageSettings.TOUCH,false,nested->{
            nested.touchStrictness();
            if(readyForAI)nested.toggle("compose","AI assist for adjacent keys","Let a ready local model choose among dictionary spellings from the touched key’s neighbors after Space.",LanguageSettings.TOUCH_ASSIST,false);
        });
        if(readyForAI)controls.toggle("battery","Keep model in memory","Faster repeats while the keyboard is visible. Voice and low memory release it.",LanguageSettings.WARM,false);
        controls.entry("keyboard","Try your keyboard",readyForAI?"Use a sample to check suggestions and Writing.":"Use a sample to check local typing.",()->openTest(Page.AI));
        controls.entry("info","Writing information","Model terms, dictionary credits, and optional diagnostics",()->show(Page.AI_INFO));
        if(!config.files.storageAvailable()){
            ui.group("Active model").entry("info","Model storage unavailable",
                    "Reopen this screen when app storage is available.",null);
            return;
        }
        if(!config.ready(active)){
            boolean installed=Arrays.stream(LanguageModel.values()).anyMatch(config.files::installed);
            ui.group("Active model").entry("info","No active model",installed
                    ?"Choose Use model when an installed file is ready."
                    :"Download a model, then choose Use model when it is ready.",null);
        }
        resumeControls(true);
        for(LanguageModel choice:LanguageModel.values()){
            boolean ready=config.ready(choice), damaged=config.damaged(choice), check=config.checkNeeded(choice);
            SettingsUi.Group model=ui.group(choice.label);
            String state=ready?(choice==active?"Active":"Ready"):damaged?"File damaged":
                    check?"Installed · waiting for local verification":
                    config.files.partial(choice).length()>0?"Partial · "+mib(config.files.partial(choice).length())+" saved":"Not downloaded";
            model.entry(choice.avatar,state,choice.description+" · "+mib(choice.bytes)+"\n"+choice.bytes+" bytes",null);
            if(busy)continue;
            if(ready&&choice!=active)model.entry("check","Use model",choice.label,()->{
                if(config.activate(choice))aiStatus="";
                refresh();
            });
            if(check&&Objects.equals(autoChecks.get(choice),config.files.path(choice).lastModified()))
                model.entry("info","Retry local check",choice.label,()->{
                    autoChecks.remove(choice);
                    autoCheckLanguageFile(config,choice);
                });
            boolean pending=DownloadService.pending(this).equals(DownloadService.writing(choice,damaged));
            if(!pending&&!ready&&!check)model.entry(damaged?"files":"download",damaged?"Repair":
                    config.files.partial(choice).length()>0?"Resume":"Download",mib(choice.bytes),
                    ()->confirmModelDownload(config,choice,damaged));
            if(config.files.any(choice))model.entry("close","Remove",choice.label,()->new AlertDialog.Builder(this)
                .setTitle("Remove "+choice.label+"?").setNegativeButton("Keep",null)
                .setPositiveButton("Remove",(d,i)->aiTransfer(config,choice,true,false)).show());
        }
        if(busy){
            downloadStatus=ui.group("Transfer").entry("download","Transfer",progress,null);
            ui.block(ui.pill(operation==null?"Pause download":"Cancel check",false,this::stopDownload),8);
        }else{
            if(!aiStatus.isEmpty())ui.group(null).entry("info","Model status",aiStatus,null);
            for(LanguageModel choice:LanguageModel.values()){
                if(config.checkNeeded(choice)&&!Objects.equals(autoChecks.get(choice),config.files.path(choice).lastModified())){
                    autoCheckLanguageFile(config,choice);
                    break;
                }
            }
        }
    }

    private void confirmModelDownload(LanguageSettings config,LanguageModel model,boolean repair){
        new AlertDialog.Builder(this).setTitle(model.label)
            .setMessage((repair?"Re-download ":"Download ")+model.bytes+" bytes from "+model.source+
                ". Downloads continue in the background. Notifications show progress if allowed. Choose Use model after verification. By proceeding you agree to the Gemma Terms of Use and Prohibited Use Policy.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton(repair?"Agree and re-download":"Agree and download",
                (dialog,which)->aiTransfer(config,model,false,repair)).show();
    }

    private void aiInformation(){
        SettingsUi.Group credits=ui.group("Dictionary credits");
        credits.entry("info","Typing dictionary credits","wordfreq · CC BY-SA 4.0",this::showTypingCredits);
        credits.entry("info","Persian dictionary credits","WM Keyboard · Leipzig Corpora Collection · CC BY 4.0",()->{
            try(java.io.InputStream in=getAssets().open("Persian-NOTICE.txt")){
                new AlertDialog.Builder(this).setTitle("Persian dictionary credits")
                    .setMessage(new String(ModelStore.readAll(in),java.nio.charset.StandardCharsets.UTF_8))
                    .setPositiveButton("Close",null)
                    .setNeutralButton("License",(dialog,which)->aiLink("https://creativecommons.org/licenses/by/4.0/"))
                    .show();
            }catch(java.io.IOException e){msg("WM Keyboard · Leipzig Corpora Collection · CC BY 4.0");}
        });
        SettingsUi.Group links=ui.group("Model sources and terms");
        links.entry("info","Gemma Terms of Use","Read before downloading",()->aiLink(LanguageModel.TERMS));
        links.entry("lock","Prohibited Use Policy","Google Gemma",()->aiLink(LanguageModel.POLICY));
        for(LanguageModel model:LanguageModel.values())
            links.entry(model.avatar,model.label,"Model card",()->aiLink(model.card));
        if(store.prefs.getBoolean("developerMode",false)){
            LanguageModel active=new LanguageSettings(this,store.prefs).selected();
            SettingsUi.Group diagnostics=ui.group("Diagnostics");
            diagnostics.entry("info","Last word prediction",LanguageRunner.status(active,true),null);
            diagnostics.entry("info","Last writing request",LanguageRunner.status(active,false),null);
        }
    }

    private void aiLink(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException e){msg("No browser available");}
    }
    private String aiStatus="";
    private void showTypingCredits(){
        try(java.io.InputStream in=getAssets().open("Typing-NOTICE.txt")){
            new AlertDialog.Builder(this).setTitle("Typing dictionary credits")
                .setMessage(new String(ModelStore.readAll(in),java.nio.charset.StandardCharsets.UTF_8))
                .setPositiveButton("Close",null)
                .setNeutralButton("License",(dialog,which)->aiLink("https://creativecommons.org/licenses/by-sa/4.0/"))
                .show();
        }catch(java.io.IOException e){msg("wordfreq · CC BY-SA 4.0");}
    }
    private final Map<LanguageModel,Long> autoChecks=new EnumMap<>(LanguageModel.class);
    private void autoCheckLanguageFile(LanguageSettings config,LanguageModel model){
        long stamp=config.files.path(model).lastModified();
        if(busy||Objects.equals(autoChecks.get(model),stamp))return;
        autoChecks.put(model,stamp);
        getWindow().getDecorView().post(()->{
            if(isDestroyed()||page!=Page.AI||busy||!config.checkNeeded(model)){
                autoChecks.remove(model);return;
            }
            busy=true;
            progress="Verifying model…";
            show(Page.AI);
            operation=new Thread(()->{
                String result;
                try{
                    boolean good=config.verifyIfNeeded(model,this::postProgress,Thread.currentThread()::isInterrupted);
                    result=good?"Ready for local use":Thread.currentThread().isInterrupted()?
                        "Local check cancelled. The installed file is still available.":
                        config.damaged(model)?"Model needs Repair.":"The installed file could not be checked.";
                }catch(Exception failed){
                    result=Thread.currentThread().isInterrupted()?"Local check cancelled. The installed file is still available.":
                        "Could not check the installed file. Retry the local check.";
                }
                String status=result;
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    aiStatus=status;busy=false;operation=null;refresh();
                });
            },"language-check");
            operation.start();
        });
    }
    private void postProgress(String status){
        runOnUiThread(()->{if(!isDestroyed()&&busy)updateProgress(status);});
    }
    private void aiTransfer(LanguageSettings config,LanguageModel model,boolean remove,boolean repair){
        if(busy)return;
        if(!remove){beginTransfer(DownloadService.writing(model,repair));return;}
        DownloadService.forget(this,DownloadService.writing(model,false));
        DownloadService.forget(this,DownloadService.writing(model,true));
        busy=true;
        progress="Removing…";
        show(Page.AI);
        operation=new Thread(()->{
            String status;
            try{
                config.remove(model);
                status="Removed";
            }catch(Exception e){
                status="Could not remove file. Try again.";
            }
            final String result=status;
            runOnUiThread(()->{
                if(isDestroyed())return;
                aiStatus=result;busy=false;operation=null;refresh();
            });
        },"language-files");
        operation.start();
    }
    private void privacy(){
        SettingsUi.Group g=ui.group("On this device");
        g.entry("mic","Audio","Listening starts with a tap. Stop ends capture and finishes the text. Hiding the keyboard ends the take.",null);
        g.entry("mic","Voice note","Recording only runs in the visible panel. Live text is saved privately on this device. Closing stops recording and finishes the note. Open voice note to clear it. Paste requires a tap and never copies to the system clipboard.",null);
        g.entry("info","Show over other apps","Optional display permission and a foreground service keep a small shortcut visible until stopped. The notification opens a review or stops the orb. The service displays only the shortcut. It does not record or read other apps.",null);
        g.entry("wave","Text","Live typing shares revisions with the focused app. Turn it off to review first. The app may keep text it receives.",null);
        g.entry("lock","Private fields","Android password and private input flags block dictation. A terminal cannot reliably identify a hidden password prompt.",null);
        g.entry("download","Network access","Only files you request are downloaded. Speech and optional AI run locally. Browser links open only on tap.",null);
    }
    private void about(){
        String version;
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException e){version="Unknown";}
        SettingsUi.Group g=ui.group("TinyASR Keyboard");
        g.entry("info","Version "+version,"Offline speech recognition with TinyASR · Apache 2.0",null);
        ui.group("Advanced").toggle("code","Developer mode","Green suggestions are local rules or memory. Purple uses the model. Keep the last signal summary without audio or text. Turning this off clears the summary.","developerMode",false);
        SettingsUi.Group developer=ui.group(null);
        developerOptions=developer.container;
        developer.toggle("mic","Use alternate microphone source","Try Android’s speech input source first.",
                "recognitionMic",false);
        developer.entry("sliders","Show last capture diagnostics","Signal levels and processing details",()->{
            if(!store.prefs.getBoolean("developerMode",false))return;
            new AlertDialog.Builder(this).setTitle("Local diagnostics")
                    .setMessage(store.prefs.getString("lastCaptureSummary","No completed capture in Developer mode."))
                    .setPositiveButton("OK",null).show();
        });
        SettingsUi.dependent(developerOptions,store.prefs.getBoolean("developerMode",false));
    }

    private void languages(){
        SettingsUi.Group group=ui.group("Language selection");
        group.entry("mic","Speech languages",String.join(", ",store.speech()),()->selectMany(true));
        group.entry("keyboard","Typing layouts",String.join(", ",typing()),()->selectMany(false));
        dictionaryControls();
        group.entry("globe","Speech mode","Typing and speech lists are separate. With 3+ voices, switching layouts focuses Auto on a ready pair, preferring English. Cycle the chip back to Auto for all ready voices.",null);
        ModelStore.Plan plan=store.plan();
        SettingsUi.Group files=ui.group("Offline recognition");
        files.entry("files","Manage model files","See status, repair or remove files",()->show(Page.FILES));
        downloadControls(plan);
    }

    private void dictionaryControls(){
        SettingsUi.Group group=ui.group("Offline typing dictionaries");
        group.entry("files","Manage typing dictionaries","Local status, download sizes and source notices",this::manageTypingDictionaries);
        if(busy&&DownloadService.dictionary(DownloadService.pending(this))){
            dictionaryStatus=group.entry("download","Dictionary transfer",progress,null);
            ui.block(ui.pill("Pause download",false,this::stopDownload),8);
        }
        resumeControls(false,true);
    }

    private void manageTypingDictionaries(){
        TypingDictionaries dictionaries=new TypingDictionaries(this,store.prefs);
        List<TypingDictionaries.Pack> packs=TypingDictionaries.packs();
        CharSequence[] entries=packs.stream()
                .map(pack->pack.label+" · "+dictionaries.state(pack)+" · "+pack.bytes+" bytes")
                .toArray(CharSequence[]::new);
        new AlertDialog.Builder(this).setTitle("Typing dictionaries").setItems(entries,(dialog,index)->{
            TypingDictionaries.Pack pack=packs.get(index);
            AlertDialog detail=new AlertDialog.Builder(this).setTitle(pack.label)
                    .setMessage(pack.kind()+" · "+pack.bytes+" bytes\n"+dictionaries.state(pack)+"\n"+pack.license)
                    .setNeutralButton("Source and notice",(view,button)->aiLink(pack.notice))
                    .setNegativeButton("Close",null).setPositiveButton("Check pack",null).create();
            detail.setOnShowListener(ignored->detail.getButton(-1).setOnClickListener(view->
                    checkTypingSelection(detail,Collections.singletonList(pack.id),Collections.emptyList(),missing->{
                        detail.dismiss();
                        if(missing.isEmpty())msg("Dictionary ready offline.");
                        else confirmTypingDownload(missing,DownloadService.dictionaries(missing));
                    })));
            detail.show();
        }).setNegativeButton("Close",null).show();
    }

    private void checkTypingSelection(AlertDialog dialog,List<String> requested,List<String> previous,
                                      java.util.function.Consumer<List<TypingDictionaries.Pack>> complete){
        if(busy||DownloadService.busy()){msg("Finish or pause the active download first.");return;}
        Button action=dialog.getButton(-1);
        action.setEnabled(false);
        CharSequence label=action.getText();
        action.setText("Checking dictionaries…");
        TypingDictionaries dictionaries=new TypingDictionaries(this,store.prefs);
        new Thread(()->{
            try{
                List<TypingDictionaries.Pack> missing=dictionaries.verifyNeeded(requested,previous);
                runOnUiThread(()->{
                    if(isDestroyed()||!dialog.isShowing())return;
                    action.setText(label);
                    action.setEnabled(true);
                    if(busy||DownloadService.busy())msg("Finish or pause the active download first.");
                    else complete.accept(missing);
                });
            }catch(Exception unavailable){
                runOnUiThread(()->{
                    if(isDestroyed()||!dialog.isShowing())return;
                    action.setText(label);
                    action.setEnabled(true);
                    msg("Could not verify the typing dictionaries. Try again.");
                });
            }
        },"TinyASR-typing-check").start();
    }

    private void confirmTypingDownload(List<TypingDictionaries.Pack> packs,String job){
        if(busy){msg("Pause or finish the active download first.");return;}
        String pending=DownloadService.pending(this);
        if(!pending.isEmpty()&&!job.equals(pending)){
            msg("Resume or cancel the saved download first.");return;
        }
        StringBuilder detail=new StringBuilder();
        for(TypingDictionaries.Pack pack:packs){
            if(detail.length()>0)detail.append('\n');
            detail.append(pack.label).append(" · ").append(pack.kind()).append(" · ")
                    .append(pack.bytes).append(" bytes · ").append(pack.license);
        }
        detail.append("\n\nFiles are verified against their published version.");
        if(job.startsWith("typing:"))detail.append(" Your typing layout choices take effect after verification.");
        new AlertDialog.Builder(this).setTitle("Download typing dictionaries?").setMessage(detail)
                .setNegativeButton("Cancel",null).setPositiveButton("Download",(dialog,button)->beginTransfer(job)).show();
    }

    private void files(){
        ModelStore.Plan plan=store.plan();
        SettingsUi.Group required=ui.group("Required files");
        for(ModelStore.Pack p:plan.files)fileRow(required,p);
        downloadControls(plan);
        List<ModelStore.Pack> available=new ArrayList<>(store.packs);
        available.add(store.lid);
        available.add(store.vad);
        SettingsUi.Group extra=null;
        for(ModelStore.Pack p:available){
            if(!store.hasFile(p)||plan.files.contains(p))continue;
            if(extra==null)extra=ui.group("Other installed files");
            fileRow(extra,p);
        }
    }
    private void fileRow(SettingsUi.Group group,ModelStore.Pack p){
        boolean installed=store.hasFile(p);
        String state=store.damaged(p)?"File damaged · Repair":store.checked(p)?"Ready · "+mib(p.size):
            installed?"Installed · checks before use":"Missing · "+mib(p.compressedSize)+" download";
        group.entry(installed?"check":"download",store.shortFile(p),state,()->{
                    if(busy){msg("Finish or cancel the current download first");return;}
                    inspect(p);
                });
    }
    private void downloadControls(ModelStore.Plan plan){
        int missing=0;
        long bytes=0;
        for(ModelStore.Pack p:plan.files){
            if(store.present(p))continue;
            missing++;
            bytes+=p.compressedSize;
        }
        String state=missing==0?(plan.files.stream().allMatch(store::checked)?"Ready offline.":
                "Installed · checks before use. Use voice typing once to verify for parallel recognition."):missing+" missing · "+mib(bytes)+" to download";
        boolean dictionaryBusy=busy&&DownloadService.dictionary(DownloadService.pending(this));
        downloadStatus=ui.text(busy&&!dictionaryBusy?progress:!lastError.isEmpty()?lastError:state,14,ui.quiet);
        downloadStatus.setPaddingRelative(dp(8),0,dp(8),0);
        ui.block(downloadStatus,14);
        resumeControls(false);
        if(busy&&!dictionaryBusy)ui.block(ui.pill(operation==null?"Pause download":"Cancel check",false,this::stopDownload),12);
        else if(!busy&&missing>0&&!DownloadService.pending(this).equals(DownloadService.speech(
                plan.files.stream().filter(pack->!store.present(pack)).collect(java.util.stream.Collectors.toList()),false)))
            ui.block(ui.pill("Download missing files · "+mib(bytes),true,this::download),12);
    }
    private void refresh(){
        if(page==Page.VOICE||page==Page.AI||page==Page.LANGUAGES||page==Page.FILES||page==Page.HOME||page==Page.SETUP)show(page);
    }
    private void updateProgress(String status){
        progress=status;
        if(DownloadService.dictionary(DownloadService.pending(this))){
            if(dictionaryStatus!=null)dictionaryStatus.setText(status);
        }else if(downloadStatus!=null)downloadStatus.setText(status);
    }
    private void selectMany(boolean speech){
        if(busy){msg("Finish or cancel the current download first");return;}
        List<String> all=speech?store.languages():new ArrayList<>(TypingLayouts.all.keySet());if(speech)all.sort(Comparator.comparing(ModelStore::display));
        List<String> existing=speech?store.speech():typing();
        LinkedHashSet<String> selected=new LinkedHashSet<>(existing);List<String> visible=new ArrayList<>();
        TypingDictionaries dictionaries=speech?null:new TypingDictionaries(this,store.prefs);
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(14),dp(2),dp(14),dp(2));EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search name or language code");box.addView(search);
        ListView list=new ListView(this);list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);box.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
        Runnable filter=()->{String q=search.getText().toString().toLowerCase(Locale.ROOT);visible.clear();List<String> names=new ArrayList<>();for(String c:all){
            String name=speech?ModelStore.display(c):TypingLayouts.by(c).label;Locale l=Locale.forLanguageTag(c);
            if((c+" "+name+" "+l.getDisplayName(l)).toLowerCase(Locale.ROOT).contains(q)){
                if(!speech){
                    TypingDictionaries.Pack pack=TypingDictionaries.forLayout(c);
                    name+=pack==null?" · no verified dictionary":" · "+dictionaries.state(pack)+" · "+pack.bytes+" bytes";
                }
                visible.add(c);names.add(name);
            }}
            List<String> filtered=new ArrayList<>(visible);
            list.clearChoices();
            list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_multiple_choice,names){
                @Override public boolean areAllItemsEnabled(){return speech;}
                @Override public boolean isEnabled(int index){
                    String id=filtered.get(index);
                    return speech||existing.contains(id)||TypingDictionaries.forLayout(id)!=null;
                }
                @Override public View getView(int index,View recycled,ViewGroup parent){
                    View v=super.getView(index,recycled,parent);
                    boolean enabled=isEnabled(index);
                    v.setEnabled(enabled);v.setAlpha(enabled?1f:.55f);
                    return v;
                }
            });
            for(int i=0;i<visible.size();i++)list.setItemChecked(i,selected.contains(visible.get(i)));
        };filter.run();
        list.setOnItemClickListener((v,b,pos,id)->{
            String code=visible.get(pos);
            if(!list.isItemChecked(pos)){selected.remove(code);return;}
            if(!speech&&!existing.contains(code)&&TypingDictionaries.forLayout(code)==null){
                list.setItemChecked(pos,false);
                msg("A verified typing dictionary is not available for this layout.");
                return;
            }
            selected.add(code);
        });
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int c,int f){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence t,int a,int b,int c){filter.run();}});
        AlertDialog d=new AlertDialog.Builder(this).setTitle(speech?"Speech languages":"Typing layouts").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();d.setOnShowListener(ignore->d.getButton(-1).setOnClickListener(v->{
            if(selected.isEmpty()){msg("Choose at least one");return;}
            List<String> codes=new ArrayList<>(selected);
            if(speech){try{if(codes.size()>1)NativeLid.validate(codes,store.lidClasses);store.selectSpeech(codes);}catch(Exception|LinkageError bad){msg(bad.getMessage());return;}}
            else{
                List<String> previous=typing();
                checkTypingSelection(d,codes,previous,missing->{
                    if(!new ArrayList<>(selected).equals(codes)){
                        msg("Selection changed. Tap Save to check it.");
                        return;
                    }
                    if(!typing().equals(previous)){msg("Typing layouts changed. Open the picker again.");return;}
                    d.dismiss();
                    if(!missing.isEmpty())confirmTypingDownload(missing,DownloadService.typing(previous,codes));
                    else{
                        store.prefs.edit().putString("typingLayouts",String.join(",",codes)).apply();
                        lastError="";
                        refresh();
                    }
                });
                return;
            }
            lastError="";d.dismiss();refresh();
        }));d.show();d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void download(){if(busy)return;List<ModelStore.Pack> missing=new ArrayList<>();for(ModelStore.Pack p:store.plan().files)if(!store.present(p))missing.add(p);if(!missing.isEmpty())transfer(missing);}
    private void stopDownload(){
        if(operation!=null){operation.interrupt();updateProgress("Cancelling…");}
        else DownloadService.pause(this);
    }
    private void transfer(List<ModelStore.Pack> want){transfer(want,null);}
    private void transfer(List<ModelStore.Pack> want,ModelStore.Pack repair){
        if(!busy&&!want.isEmpty())beginTransfer(DownloadService.speech(want,repair!=null));
    }
    private void inspect(ModelStore.Pack p){
        boolean required=store.plan().files.contains(p);String info=(required?"Required by your current speech selection.":"Not needed by your current selection.")+"\n\n"+p.local()+"\nOn device: "+mib(p.size)+"\nDownload: "+mib(p.compressedSize)+"\nSupported: "+(p.codes.isEmpty()?"shared component":String.join(", ",p.codes));
        boolean installed=store.hasFile(p);
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(store.shortFile(p)).setMessage(info)
            .setNegativeButton("Back",null).setPositiveButton(installed?"Repair":"Download",(x,y)->{
                if(!installed){transfer(Collections.singletonList(p));return;}
                new AlertDialog.Builder(this).setTitle("Re-download "+store.shortFile(p)+"?")
                    .setMessage("Download "+mib(p.compressedSize)+" and replace this file after its integrity check.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Repair",(dialog,which)->transfer(Collections.singletonList(p),p)).show();
            });
        if(installed)d.setNeutralButton("Remove",(x,y)->new AlertDialog.Builder(this).setTitle(required?"Remove a required file?":"Remove model file?").setMessage(required?"This file is shared. Your selected speech languages will not work until you download it again.":"You can download this file again later.").setNegativeButton("Keep",null).setPositiveButton("Remove",(m,n)->{store.delete(p);lastError="";refresh();}).show());d.show();
    }
}
