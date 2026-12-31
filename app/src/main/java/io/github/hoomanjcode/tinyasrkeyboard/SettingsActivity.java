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

public final class SettingsActivity extends Activity {
    private enum Page {
        HOME("TinyASR Keyboard"), AI("On-device AI"), VOICE("Voice typing"), LANGUAGES("Languages"),
        FILES("Model files"), PREFERENCES("Preferences"), THEME("Theme"),
        CLIPBOARD("Clipboard"), SETUP("Keyboard setup"), PRIVACY("Privacy"), ABOUT("About");
        final String title;
        Page(String title){this.title=title;}
    }

    private ModelStore store;
    private SettingsUi ui;
    private Page page;
    private boolean dark,busy,permissionGranted;
    private static final String SETUP_SEEN="keyboardSetupSeen";
    private TextView enableValue,activeValue,downloadStatus,setupTitle,setupHint;
    private Button setupDone;
    private ProgressBar setupProgress;
    private LinearLayout batteryOptions;
    private boolean setupFilesReady,permissionDenied;
    private List<String> setupLanguages;
    private Switch borderSwitch;
    private SeekBar heightSlider;
    private TextView heightLabel;
    private KeyboardPreview example;
    private LinearLayout developerOptions;
    private Thread operation;
    private String lastError="",progress="";
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private List<String> typing(){return TypingLayouts.sanitize(store.prefs.getString("typingLayouts","en,fa"));}
    private String mib(long bytes){return String.format(Locale.ROOT,"%.1f MiB",bytes/1048576.);}

    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if("keyBorders".equals(key)&&borderSwitch!=null){
            borderSwitch.setChecked(prefs.getBoolean(key,false));
        }
        if(example!=null&&("keyBorders".equals(key)||"theme".equals(key)||"height".equals(key)||
                "typingActive".equals(key)||"typingLayouts".equals(key)||"numberRow".equals(key)||
                NumberPad.SHORTCUT.equals(key)||"mirrorVoice".equals(key)||"openTyping".equals(key)))example.refresh();
        if("height".equals(key)&&heightSlider!=null){
            int value=prefs.getInt(key,48);
            heightSlider.setProgress(value);
            heightLabel.setText("Key height · "+value+" dp");
        }
        if("developerMode".equals(key)){
            boolean enabled=prefs.getBoolean(key,false);
            if(!enabled)prefs.edit().remove("lastCaptureSummary").apply();
            if(developerOptions!=null)developerOptions.setVisibility(enabled?View.VISIBLE:View.GONE);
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
        if(saved!=null)show(Page.valueOf(saved.getString("section","HOME")));
        else open(getIntent());
    }
    @Override protected void onSaveInstanceState(Bundle out){
        if(page!=null)out.putString("section",page.name());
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
            show(page==Page.FILES?Page.LANGUAGES:Page.HOME);
        }
    }
    @Override public void onResume(){
        super.onResume();
        if(page==Page.SETUP){
            if(permissionGranted!=allowed()||!setupLanguages.equals(store.speech())||
                    setupFilesReady!=store.ready(store.plan()))show(page);
            else updateSetup();
        }else if(page==Page.VOICE&&permissionGranted!=allowed())show(page);
        else if(!busy&&(page==Page.AI||page==Page.FILES||page==Page.LANGUAGES))refresh();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        // Android's keyboard picker can dismiss without pausing this activity.
        if(focused&&page==Page.SETUP&&setupDone!=null)updateSetup();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==10&&(page==Page.SETUP||page==Page.VOICE)){
            permissionDenied=!allowed()&&!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
            show(page);
        }
    }
    @Override public void onDestroy(){
        if(store!=null)store.prefs.unregisterOnSharedPreferenceChangeListener(changed);
        if(operation!=null)operation.interrupt();
        super.onDestroy();
    }

    private void show(Page next){
        page=next;
        enableValue=activeValue=downloadStatus=setupTitle=setupHint=null;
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
            case VOICE:voice();break;
            case LANGUAGES:languages();break;
            case FILES:files();break;
            case PREFERENCES:preferences();break;
            case THEME:theme();break;
            case CLIPBOARD:clipboard();break;
            case SETUP:setup();break;
            case PRIVACY:privacy();break;
            case ABOUT:about();break;
        }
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
    private boolean enabled(){
        InputMethodManager imm=getSystemService(InputMethodManager.class);
        ComponentName keyboard=new ComponentName(this,KeyboardService.class);
        for(InputMethodInfo info:imm.getEnabledInputMethodList())
            if(keyboard.equals(info.getComponent()))return true;
        return false;
    }
    private boolean selected(){
        ComponentName keyboard=new ComponentName(this,KeyboardService.class);
        if(Build.VERSION.SDK_INT>=34){
            InputMethodInfo active=getSystemService(InputMethodManager.class).getCurrentInputMethodInfo();
            if(active!=null)return keyboard.equals(active.getComponent());
        }
        String id=Settings.Secure.getString(getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return id!=null&&keyboard.equals(ComponentName.unflattenFromString(id));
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
    private void testField(){
        EditText input=new EditText(this);
        input.setSaveEnabled(false);
        input.setHint("Try your keyboard");
        input.setTextColor(ui.ink);
        input.setHintTextColor(ui.quiet);
        input.setBackground(ui.shape(ui.card,18));
        input.setMinLines(2);
        input.setGravity(Gravity.TOP|Gravity.START);
        input.setPadding(dp(16),dp(12),dp(16),dp(12));
        ui.block(input,20);
        TextView note=ui.text("Tap the microphone to speak. Tap Stop to finish without sending.",13,ui.quiet);
        note.setPaddingRelative(dp(8),0,dp(8),0);
        ui.block(note,8);
    }
    private void voice(){
        SettingsUi.Group g=ui.group("Dictation");
        g.toggle("wave","Live typing","Show and revise words in the app. Turn off to review privately until Stop. Hold Stop to discard.",
                "liveTyping",true);
        g.toggle("code","Termux voice typing","Tap Stop to review, then Insert for one line without Enter. Hidden password prompts cannot be detected. Avoid passwords, secrets and interactive or raw prompts. Even one character can trigger an action.",
                TermuxInput.PREFERENCE,false);
        microphone(ui.group("Access"));
        testField();
    }
    private void preview(){
        example=new KeyboardPreview(this,store.prefs);
        ui.block(example,14);
    }
    private void preferences(){
        preview();
        SettingsUi.Group group=ui.group("Opening surface");
        group.toggle("keyboard","Open on Keyboard","Off opens Voice. The microphone waits for a tap. Numeric and private fields use their own layout.",
                "openTyping",false);
        group.toggle("hand","Left-handed voice row","Mirror the voice shortcuts only. Letter keys stay in place.",
                "mirrorVoice",false);
        group.toggle("numbers","Keep ?123 open","Stay on symbols until you switch. Turn off to return to letters after Space.",
                "keepSymbols",true);
        group=ui.group("Keys");
        group.toggle("numbers","Number row","Show digits in a separate row instead of small number hints.",
                "numberRow",false);
        group.toggle("numbers","Number pad shortcut","Show 123 beside the keyboard key. Numeric fields always open the number pad.",
                NumberPad.SHORTCUT,true);
        group.toggle("feedback","Key touch feedback","Use the device’s keyboard vibration setting.",
                "haptic",true);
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
        ui.group("Gestures").entry("keyboard","Space","Hold for Android keyboards. Slide on the typing spacebar to move the cursor.",null);
    }
    private void theme(){
        preview();
        TextView heading=ui.text("Appearance",13,ui.accent);
        heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(dp(8),0,0,0);
        ui.block(heading,20);
        LinearLayout choices=new LinearLayout(this);
        String[] names={"System","Light","Dark"};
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
        borderSwitch=ui.group(null).toggle("borders","Key borders","Outline typing and voice pad keys.","keyBorders",false);
        testField();
    }
    private void clipboard(){
        SettingsUi.Group g=ui.group("Editor actions");
        g.toggle("clipboard","Clipboard actions","Allow clipboard actions and recent previews. Password fields only offer a masked item when Android allows it.","clipboardActions",true);
        g.toggle("copy","Recent history","Remember up to 4 short text copies made while the keyboard is visible for 3 minutes in memory. Turning it off clears them. Unmarked secrets may be hard to detect.",
                ClipHistory.KEY,false);
        g.entry("lock","Current copy","One-minute preview. Private items are masked. Tap once to ask the app to paste. History needs Clipboard actions.",null);
    }
    private void ai(){
        LanguageSettings config=new LanguageSettings(this,store.prefs);
        LanguageModel model=config.selected();
        SettingsUi.Group controls=ui.group("On-device typing and writing");
        controls.toggle("writing","Writing tools","Review drafts in Tools → Writing. Small models can invent facts or change meaning. Persian and translation are especially unreliable.",LanguageSettings.ENABLE,false);
        controls.toggle("keyboard","Word suggestions","Show local completions while you type. An installed model can add contextual words.",LanguageSettings.PREDICT,false);
        controls.toggle("writing","Word autocorrection","On Space, fix a clear letter swap. Backspace restores what you typed.",LanguageSettings.AUTOCORRECT,false);
        controls.toggle("feedback","Adjacent key correction","Use nearby key geometry for clear typos on edge taps. Backspace restores the tapped letter.",LanguageSettings.TOUCH,false);
        controls.toggle("globe","Persian dictionary aid",
            "With Word suggestions and the Persian layout, show up to two offline word pairs marked واژه‌نامه. Best for formal text. No extra download.",
            LanguageSettings.PAIRS,false);
        controls.entry("info","Typing dictionary credits","wordfreq · CC BY-SA 4.0",()->showTypingCredits());
        controls.toggle("battery","Keep model in memory","Faster repeats while the keyboard is visible. Uses hundreds of MB. Voice and low memory release it.",LanguageSettings.WARM,false);
        SettingsUi.Group models=ui.group("Choose one model");
        for(LanguageModel choice:LanguageModel.values()){
            String state=config.ready(choice)?"Ready":config.damaged(choice)?"File damaged · Repair":config.checkNeeded(choice)?
                "Checking file when selected":"Not downloaded";
            models.entry(choice==model?"check":"files",choice.label,
                (choice==model?"Selected · ":"")+state+"\n"+choice.bytes+" bytes · "+mib(choice.bytes),busy?null:()->{
                    store.prefs.edit().putString(LanguageSettings.SELECT,choice.name()).apply();
                    aiStatus="";
                    autoCheckAttempt=null;
                    show(Page.AI);
                });
        }
        if(busy){
            downloadStatus=models.entry("download","Transfer",progress,null);
            ui.block(ui.pill("Cancel transfer",false,this::stopDownload),10);
            return;
        }
        models.entry("info","Persian dictionary credits","WM Keyboard · Leipzig Corpora Collection · CC BY 4.0",()->{
            try(java.io.InputStream in=getAssets().open("Persian-NOTICE.txt")){
                new AlertDialog.Builder(this).setTitle("Persian dictionary credits")
                    .setMessage(new String(ModelStore.readAll(in),java.nio.charset.StandardCharsets.UTF_8))
                    .setPositiveButton("Close",null)
                    .setNeutralButton("License",(dialog,which)->aiLink("https://creativecommons.org/licenses/by/4.0/"))
                    .show();
            }catch(java.io.IOException e){msg("WM Keyboard · Leipzig Corpora Collection · CC BY 4.0");}
        });
        if(model==null)return;
        if(!aiStatus.isEmpty())models.entry("info","Model status",aiStatus,null);
        boolean installed=config.files.any(model);
        if(config.checkNeeded(model))autoCheckLanguageFile(config,model);
        ui.block(ui.pill(installed?"Repair":"Download · "+mib(model.bytes),!installed,()->{
            String warning=(installed?"Re-download ":"Download ")+model.bytes+" bytes from "+model.source+
                ". A successful install removes the other AI model.\n\n";
            new AlertDialog.Builder(this).setTitle(model.label)
                .setMessage(warning+"By proceeding you agree to "+model.license+
                    (model==LanguageModel.GEMMA?", including section 3.2 and Google’s Prohibited Use Policy.":"."))
                .setNegativeButton("Cancel",null)
                .setPositiveButton(installed?"Agree and re-download":"Agree and download",
                    (d,i)->aiTransfer(config,model,false,installed)).show();
        }),10);
        if(installed)ui.block(ui.pill("Remove",false,()->new AlertDialog.Builder(this)
            .setTitle("Remove "+model.label+"?").setNegativeButton("Keep",null)
            .setPositiveButton("Remove",(d,i)->aiTransfer(config,model,true,false)).show()),8);
        SettingsUi.Group links=ui.group("Open in browser");
        links.entry("info",model.license,"Read before downloading",()->aiLink(model.terms));
        if(model==LanguageModel.GEMMA)links.entry("lock","Prohibited Use Policy","Google Gemma",()->
            aiLink("https://gemma.ai/resources/prohibited_use_policy/"));
        links.entry("files","Model card",model.label,()->aiLink(model.card));
        links.entry("download","Quantized file",model.file,()->aiLink(model.source));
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
    private LanguageModel autoCheckAttempt;
    private long autoCheckStamp;
    private void autoCheckLanguageFile(LanguageSettings config,LanguageModel model){
        long stamp=config.files.path(model).lastModified();
        if(busy||(autoCheckAttempt==model&&autoCheckStamp==stamp))return;
        autoCheckAttempt=model;
        autoCheckStamp=stamp;
        getWindow().getDecorView().post(()->{
            if(isDestroyed()||page!=Page.AI||busy||model!=config.selected()||!config.checkNeeded(model)){
                autoCheckAttempt=null;return;
            }
            busy=true;
            progress="Verifying model…";
            show(Page.AI);
            operation=new Thread(()->{
                String result;
                try{
                    boolean good=config.verifyIfNeeded(model,this::postProgress,Thread.currentThread()::isInterrupted);
                    result=good?"Ready for local use":Thread.currentThread().isInterrupted()?
                        "Check cancelled. The model checks again before use.":"Model needs Repair.";
                }catch(Exception failed){
                    result=Thread.currentThread().isInterrupted()?"Check cancelled. The model checks again before use.":
                        "Could not check file. Try Repair.";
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
        if(busy||model!=config.selected())return;
        config.invalidate(model);
        busy=true;
        progress=remove?"Removing…":"Preparing…";
        show(Page.AI);
        operation=new Thread(()->{
            String status;
            try{
                if(remove){
                    config.files.remove(model);
                    status="Removed";
                }else{
                    config.files.install(model,this::postProgress,repair);
                    config.checked(model,true);
                    for(LanguageModel other:LanguageModel.values())if(other!=model){
                        config.checked(other,false);
                        config.files.remove(other);
                    }
                    status="File verified · ready for local use";
                }
            }catch(Exception e){
                status=Thread.currentThread().isInterrupted()?"Cancelled. Existing files are kept.":
                    remove?"Could not remove file. Try again.":"Check connection and free space, then retry the download.";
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
        ui.group("Advanced").toggle("code","Developer mode","Keep the last local signal summary. No audio or transcript. Turning this off clears the summary.","developerMode",false);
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
        developerOptions.setVisibility(store.prefs.getBoolean("developerMode",false)?View.VISIBLE:View.GONE);
    }

    private void languages(){
        SettingsUi.Group group=ui.group("Language selection");
        group.entry("mic","Speech languages",String.join(", ",store.speech()),()->selectMany(true));
        group.entry("keyboard","Typing layouts",String.join(", ",typing()),()->selectMany(false));
        group.entry("globe","Speech mode","Tap the chip beside the mic to choose a language or Auto. A single language follows the layout when its files are ready.",null);
        ModelStore.Plan plan=store.plan();
        SettingsUi.Group files=ui.group("Offline recognition");
        files.entry("files","Manage model files","See status, repair or remove files",()->show(Page.FILES));
        downloadControls(plan);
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
        String state=missing==0?"Ready offline.":missing+" missing · "+mib(bytes)+" to download";
        downloadStatus=ui.text(busy?progress:!lastError.isEmpty()?lastError:state,14,ui.quiet);
        downloadStatus.setPaddingRelative(dp(8),0,dp(8),0);
        ui.block(downloadStatus,14);
        if(busy)ui.block(ui.pill("Cancel download",false,this::stopDownload),12);
        else if(missing>0)ui.block(ui.pill("Download missing files · "+mib(bytes),true,this::download),12);
    }
    private void refresh(){
        if(page==Page.AI||page==Page.LANGUAGES||page==Page.FILES||page==Page.HOME||page==Page.SETUP)show(page);
    }
    private void updateProgress(String status){
        progress=status;
        if(downloadStatus!=null)downloadStatus.setText(status);
    }
    private void selectMany(boolean speech){
        if(busy){msg("Finish or cancel the current download first");return;}
        List<String> all=speech?store.languages():new ArrayList<>(TypingLayouts.all.keySet());if(speech)all.sort(Comparator.comparing(ModelStore::display));
        LinkedHashSet<String> selected=new LinkedHashSet<>(speech?store.speech():typing());List<String> visible=new ArrayList<>();
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(14),dp(2),dp(14),dp(2));EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search name or language code");box.addView(search);
        ListView list=new ListView(this);list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);box.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
        Runnable filter=()->{String q=search.getText().toString().toLowerCase(Locale.ROOT);visible.clear();List<String> names=new ArrayList<>();for(String c:all){
            String name=speech?ModelStore.display(c):TypingLayouts.by(c).label;Locale l=Locale.forLanguageTag(c);
            if((c+" "+name+" "+l.getDisplayName(l)).toLowerCase(Locale.ROOT).contains(q)){visible.add(c);names.add(name);}}
            list.clearChoices();list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_multiple_choice,names));for(int i=0;i<visible.size();i++)list.setItemChecked(i,selected.contains(visible.get(i)));
        };filter.run();
        list.setOnItemClickListener((v,b,pos,id)->{String c=visible.get(pos);if(list.isItemChecked(pos))selected.add(c);else selected.remove(c);});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int c,int f){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence t,int a,int b,int c){filter.run();}});
        AlertDialog d=new AlertDialog.Builder(this).setTitle(speech?"Speech languages":"Typing layouts").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();d.setOnShowListener(ignore->d.getButton(-1).setOnClickListener(v->{
            if(selected.isEmpty()){msg("Choose at least one");return;}
            List<String> codes=new ArrayList<>(selected);
            if(speech){try{if(codes.size()>1)NativeLid.validate(codes,store.lidClasses);store.selectSpeech(codes);}catch(Exception|LinkageError bad){msg(bad.getMessage());return;}}
            else{store.prefs.edit().putString("typingLayouts",String.join(",",codes)).apply();}
            lastError="";d.dismiss();refresh();
        }));d.show();d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void download(){if(busy)return;List<ModelStore.Pack> missing=new ArrayList<>();for(ModelStore.Pack p:store.plan().files)if(!store.present(p))missing.add(p);if(!missing.isEmpty())transfer(missing);}
    private void stopDownload(){if(operation!=null){operation.interrupt();updateProgress("Cancelling…");}}
    private void transfer(List<ModelStore.Pack> want){transfer(want,null);}
    private void transfer(List<ModelStore.Pack> want,ModelStore.Pack repair){
        if(busy||want.isEmpty())return;busy=true;lastError="";progress="Preparing…";refresh();
        operation=new Thread(()->{String outcome="";try{
            if(repair==null)store.fetchAll(want,this::postProgress);
            else store.repair(repair,this::postProgress);
        }catch(Exception e){outcome=Thread.currentThread().isInterrupted()?"Download cancelled. Completed files were kept.":"Could not finish: "+e.getMessage();}
            final String result=outcome;runOnUiThread(()->{if(isDestroyed())return;busy=false;operation=null;lastError=result;refresh();});
        },"model-download");operation.start();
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
