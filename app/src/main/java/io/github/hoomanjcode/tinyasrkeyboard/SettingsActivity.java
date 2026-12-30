package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageManager;
import android.content.res.Configuration;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;import android.provider.Settings;import android.text.*;import android.view.*;
import android.view.inputmethod.InputMethodManager;import android.widget.*;
import java.util.*;

public final class SettingsActivity extends Activity {
    private ModelStore store;private LinearLayout body;private boolean dark,busy;private TextView downloadStatus,langValue,typingValue,enableValue,activeValue,packSummary;private Button get,cancel,permission;private Thread operation;private String lastError="";
    private void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private int ink(){return dark?0xffe6edf2:0xff22303b;}private int quiet(){return dark?0xffb7c4ce:0xff516471;}
    private int card(){return dark?0xff303740:0xffffffff;}private int bg(){return dark?0xff20252d:0xfff0f4f8;}private int accent(){return dark?0xffa6d6e8:0xff285f7a;}
    private GradientDrawable shape(int color,int r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;}
    private TextView text(String value,int sp,int color){TextView v=new TextView(this);v.setTextColor(color);v.setTextSize(sp);v.setText(value);v.setIncludeFontPadding(true);return v;}
    private void pad(View v,int h,int y){v.setPadding(dp(h),dp(y),dp(h),dp(y));}
    private LinearLayout group(String name){TextView title=text(name,14,accent());title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);title.setPadding(dp(8),dp(17),0,dp(6));body.addView(title);
        LinearLayout g=new LinearLayout(this);g.setOrientation(1);g.setBackground(shape(card(),17));pad(g,14,6);body.addView(g,new LinearLayout.LayoutParams(-1,-2));return g;}
    private Button button(LinearLayout g,String name,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(name);b.setOnClickListener(v->action.run());g.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;}
    private TextView line(LinearLayout g,String title,String value,Runnable pick){LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setMinimumHeight(dp(52));item.addView(text(title,15,ink()),new LinearLayout.LayoutParams(0,-2,1.1f));TextView right=text(value+"  ›",14,accent());right.setGravity(Gravity.END);item.addView(right,new LinearLayout.LayoutParams(0,-2,1));item.setOnClickListener(v->pick.run());item.setFocusable(true);g.addView(item);return right;}
    private Switch borderSwitch;
    private final SharedPreferences.OnSharedPreferenceChangeListener appearanceChanged=(prefs,key)->{
        if("keyBorders".equals(key))borderSwitch.setChecked(prefs.getBoolean(key,false));
    };
    private Switch toggle(LinearLayout g,String label,String key,boolean def){
        Switch s=new Switch(this);
        s.setText(label);
        s.setTextColor(ink());
        s.setTextSize(15);
        s.setMinHeight(dp(52));
        s.setChecked(store.prefs.getBoolean(key,def));
        s.setOnCheckedChangeListener((v,checked)->{
            if(checked!=store.prefs.getBoolean(key,def))store.prefs.edit().putBoolean(key,checked).apply();
        });
        g.addView(s);
        return s;
    }
    private void choose(String title,String[] names,int current,java.util.function.IntConsumer done){if(!busy)new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(names,current,(dialog,index)->{dialog.dismiss();done.accept(index);}).setNegativeButton("Cancel",null).show();}
    @Override public void onCreate(Bundle saved){
        int theme=getSharedPreferences("keyboard",MODE_PRIVATE).getInt("theme",0);
        dark=theme==2||(theme==0&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        setTheme(dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);getWindow().setStatusBarColor(bg());getWindow().setNavigationBarColor(bg());
        if(!dark)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(bg());body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(16),dp(20),dp(16),dp(28));scroll.addView(body);setContentView(scroll);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        Glyph logo=new Glyph(this,"wave",0xffffffff,33);logo.setBackground(shape(0xff285f7a,15));header.addView(logo,new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout titles=new LinearLayout(this);titles.setOrientation(1);pad(titles,12,0);TextView title=text("TinyASR Keyboard",24,ink());title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        titles.addView(title);titles.addView(text("Offline voice typing",14,quiet()));header.addView(titles);body.addView(header);
        try{store=new ModelStore(this);}catch(Exception e){body.addView(text("Model catalog unavailable",16,ink()));return;}
        LinearLayout setup=group("Setup");enableValue=line(setup,"Enable keyboard","",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));activeValue=line(setup,"Active keyboard","",()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        permission=button(setup,"Allow microphone",()->requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10));
        LinearLayout voice=group("Speech · on this device");
        toggle(voice,"Live typing","liveTyping",true);
        voice.addView(text("Show and correct words in the app as you speak. Turn off to keep a private preview until you tap ✓.",14,quiet()));
        toggle(voice,"Termux voice typing",TermuxInput.PREFERENCE,false);
        voice.addView(text("Termux can’t identify hidden password prompts. Avoid passwords, secrets and interactive or raw prompts. Even one character can trigger an action. Tap ✓ to review, then Insert for one line without Enter.",14,quiet()));
        langValue=line(voice,"Speech languages","",()->selectMany(true));
        voice.addView(text("Tap the keyboard speech chip to cycle through your languages and Auto. A single language follows the typing layout when its files are ready. Auto listens for sustained changes in speech.",14,quiet()));
        packSummary=text("",14,ink());pad(packSummary,0,8);voice.addView(packSummary);
        downloadStatus=text("",14,quiet());voice.addView(downloadStatus);
        get=button(voice,"Download missing files",this::download);cancel=button(voice,"Cancel download",this::stopDownload);
        line(voice,"Manage model files","Inspect / repair",this::manage);
        LinearLayout keys=group("Keyboard");
        keys.addView(text("Tap the keyboard key for letters and the wave beside Space to return. For outlines, open Theme → Key borders.",14,quiet()));
        toggle(keys,"Number row","numberRow",false);toggle(keys,"Key touch feedback","haptic",true);
        typingValue=line(keys,"Typing layouts","",()->selectMany(false));
        TextView heightLabel=text("Key height   "+store.prefs.getInt("height",48)+" dp",15,ink());pad(heightLabel,0,7);keys.addView(heightLabel);SeekBar h=new SeekBar(this);h.setMax(24);h.setProgress(store.prefs.getInt("height",48)-40);keys.addView(h);h.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean user){if(user){store.prefs.edit().putInt("height",40+n).apply();heightLabel.setText("Key height   "+(40+n)+" dp");}}});
        LinearLayout appearance=group("Theme");
        String[] themes={"System","Light","Dark"};line(appearance,"Appearance",themes[theme],()->choose("Theme",themes,theme,i->{store.prefs.edit().putInt("theme",i).apply();recreate();}));
        borderSwitch=toggle(appearance,"Key borders","keyBorders",false);
        store.prefs.registerOnSharedPreferenceChangeListener(appearanceChanged);
        LinearLayout test=group("Test and troubleshoot");test.addView(text("Tap here to open the voice pad. Tap the microphone to record. Speak when the waveform appears. Pause to take a break. Tap ✓ to finish without sending. With Live typing off, × discards the preview.",14,quiet()));EditText input=new EditText(this);input.setHint("Try your keyboard");input.setMinLines(2);input.setGravity(Gravity.TOP|Gravity.START);test.addView(input);
        LinearLayout advanced=group("Advanced");Switch developer=new Switch(this);developer.setText("Developer mode");developer.setTextColor(ink());developer.setMinHeight(dp(52));developer.setChecked(store.prefs.getBoolean("developerMode",false));advanced.addView(developer);
        LinearLayout dev=new LinearLayout(this);dev.setOrientation(1);advanced.addView(dev);dev.setVisibility(developer.isChecked()?View.VISIBLE:View.GONE);
        toggle(dev,"Use alternate microphone source","recognitionMic",false);
        button(dev,"Show last capture diagnostics",()->new AlertDialog.Builder(this).setTitle("Local diagnostics").setMessage(store.prefs.getString("lastCaptureSummary","No completed capture in Developer mode.")+"\n\nSignal measurements only; no recording or transcript.").setPositiveButton("OK",null).show());
        developer.setOnCheckedChangeListener((v,on)->{android.content.SharedPreferences.Editor edit=store.prefs.edit().putBoolean("developerMode",on);if(!on)edit.remove("lastCaptureSummary");edit.apply();dev.setVisibility(on?View.VISIBLE:View.GONE);});
        TextView privacy=text("Speech stays on your device. Network access is only for model files you choose to download. Android password and private input flags disable the microphone.",13,quiet());pad(privacy,6,16);body.addView(privacy);
        if("voice-language".equals(getIntent().getStringExtra("page"))&&saved==null)body.post(()->selectMany(true));
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(store!=null&&"voice-language".equals(intent.getStringExtra("page")))selectMany(true);
    }
    @Override public void onResume(){super.onResume();refresh();}
    @Override public void onRequestPermissionsResult(int code,String[] perms,int[] results){super.onRequestPermissionsResult(code,perms,results);refresh();}
    @Override public void onDestroy(){
        if(store!=null)store.prefs.unregisterOnSharedPreferenceChangeListener(appearanceChanged);
        if(operation!=null)operation.interrupt();
        super.onDestroy();
    }
    private List<String> typing(){return TypingLayouts.sanitize(store.prefs.getString("typingLayouts","en,fa"));}
    private String mib(long bytes){return String.format(Locale.ROOT,"%.1f MiB",bytes/1048576.);}
    private void refresh(){
        if(store==null||get==null)return;InputMethodManager imm=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        boolean enabled=false;for(android.view.inputmethod.InputMethodInfo info:imm.getEnabledInputMethodList())if(getPackageName().equals(info.getPackageName()))enabled=true;
        enableValue.setText(enabled?"Enabled  ✓":"Enable  ›");String active=Settings.Secure.getString(getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        activeValue.setText(active!=null&&active.startsWith(getPackageName()+"/")?"Selected  ✓":"Choose  ›");
        permission.setVisibility(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED?View.GONE:View.VISIBLE);
        langValue.setText(String.join(", ",store.speech())+"  ›");typingValue.setText(String.join(", ",typing())+"  ›");
        ModelStore.Plan plan=store.plan();StringBuilder s=new StringBuilder("Required files");int missing=0;long bytes=0;
        for(ModelStore.Pack p:plan.files){boolean installed=store.present(p);s.append("\n").append(installed?"✓  ":"↓  ").append(store.shortFile(p)).append("  ·  ").append(mib(p.compressedSize)).append(installed?"  ·  Installed":"  ·  Missing");if(!installed){bytes+=p.compressedSize;missing++;}}
        packSummary.setText(s.toString());if(!busy)downloadStatus.setText(!lastError.isEmpty()?lastError:missing==0?"Ready offline.":"Downloads stay on this device.");
        get.setText((!lastError.isEmpty()?"Retry":"Download missing files")+"  ·  "+mib(bytes));get.setVisibility(missing>0&&!busy?View.VISIBLE:View.GONE);cancel.setVisibility(busy?View.VISIBLE:View.GONE);
    }
    private void selectMany(boolean speech){
        if(busy){msg("Finish or cancel the current download first");return;}
        List<String> all=speech?store.languages():new ArrayList<>(TypingLayouts.all.keySet());if(speech)all.sort(Comparator.comparing(ModelStore::display));
        LinkedHashSet<String> selected=new LinkedHashSet<>(speech?store.speech():typing());List<String> visible=new ArrayList<>();
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);pad(box,14,2);EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search name or language code");box.addView(search);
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
    private void stopDownload(){if(operation!=null){operation.interrupt();downloadStatus.setText("Cancelling…");}}
    private void transfer(List<ModelStore.Pack> want){
        if(busy||want.isEmpty())return;busy=true;lastError="";refresh();downloadStatus.setText("Preparing…");
        operation=new Thread(()->{String outcome="";try{store.fetchAll(want,s->runOnUiThread(()->{if(!isDestroyed())downloadStatus.setText(s);}));}catch(Exception e){outcome=Thread.currentThread().isInterrupted()?"Download cancelled. Completed files were kept.":"Could not finish: "+e.getMessage();}
            final String result=outcome;runOnUiThread(()->{if(isDestroyed())return;busy=false;operation=null;lastError=result;refresh();});
        },"model-download");operation.start();
    }
    private void manage(){
        if(busy){msg("Finish or cancel the current download first");return;}
        List<ModelStore.Pack> files=new ArrayList<>(store.plan().files);List<ModelStore.Pack> extra=new ArrayList<>(store.packs);extra.add(store.lid);extra.add(store.vad);for(ModelStore.Pack p:extra)if(store.present(p)&&!files.contains(p))files.add(p);
        String[] items=new String[files.size()];for(int i=0;i<items.length;i++){ModelStore.Pack p=files.get(i);items[i]=store.shortFile(p)+"  ·  "+(store.present(p)?"Installed":"Missing")+"  ·  "+mib(p.size);}
        new AlertDialog.Builder(this).setTitle("Model files").setItems(items,(d,i)->inspect(files.get(i))).setNegativeButton("Close",null).show();
    }
    private void inspect(ModelStore.Pack p){
        boolean required=store.plan().files.contains(p);String info=(required?"Required by your current speech selection.":"Not needed by your current selection.")+"\n\n"+p.local()+"\nOn device: "+mib(p.size)+"\nDownload: "+mib(p.compressedSize)+"\nSupported: "+(p.codes.isEmpty()?"shared component":String.join(", ",p.codes));
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(store.shortFile(p)).setMessage(info).setNegativeButton("Back",(x,y)->manage()).setPositiveButton(store.present(p)?"Verify / repair":"Download",(x,y)->transfer(Collections.singletonList(p)));
        if(store.present(p))d.setNeutralButton("Remove",(x,y)->new AlertDialog.Builder(this).setTitle(required?"Remove a required file?":"Remove model file?").setMessage(required?"This file is shared. Your selected speech languages will not work until you download it again.":"You can download this file again later.").setNegativeButton("Keep",null).setPositiveButton("Remove",(m,n)->{store.delete(p);lastError="";refresh();}).show());d.show();
    }
}
