package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageManager;
import android.content.res.Configuration;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;import android.provider.Settings;import android.text.*;import android.view.*;
import android.view.inputmethod.InputMethodManager;import android.widget.*;
import java.util.*;

public final class SettingsActivity extends Activity {
    private ModelStore store;private LinearLayout body;private boolean dark,busy;private TextView downloadStatus,langValue,packValue;
    private Button get,remove;private String selectedCode;private ModelStore.Pack selectedPack;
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
    private void toggle(LinearLayout g,String label,String key,boolean def){Switch s=new Switch(this);s.setText(label);s.setTextColor(ink());s.setTextSize(15);s.setMinHeight(dp(52));s.setChecked(store.prefs.getBoolean(key,def));s.setOnCheckedChangeListener((v,checked)->store.prefs.edit().putBoolean(key,checked).apply());g.addView(s);}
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
        LinearLayout setup=group("Setup");line(setup,"Enable keyboard","Android settings",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));line(setup,"Active keyboard","Choose",()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        button(setup,"Microphone permission",()->{if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)Toast.makeText(this,"Microphone allowed",Toast.LENGTH_SHORT).show();else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10);});
        LinearLayout voice=group("Voice · on this device");
        selectedCode=store.language();selectedPack=store.selected(selectedCode);
        langValue=line(voice,"Voice language","",this::languagePicker);packValue=line(voice,"Model pack","",this::packPicker);
        downloadStatus=text("",14,quiet());pad(downloadStatus,0,6);voice.addView(downloadStatus);
        get=button(voice,"Download",this::download);remove=button(voice,"Remove model",this::remove);refresh();
        LinearLayout keys=group("Keyboard");
        toggle(keys,"Voice only · hide letter keys","voiceOnly",false);toggle(keys,"Number row","numberRow",false);toggle(keys,"Key touch feedback","haptic",true);
        line(keys,"Typing layout",store.prefs.getBoolean("persianText",false)?"فارسی":"English",()->choose("Typing layout",new String[]{"English (QWERTY)","فارسی (Persian)"},store.prefs.getBoolean("persianText",false)?1:0,i->{store.prefs.edit().putBoolean("persianText",i==1).apply();recreate();}));
        String[] themes={"System","Light","Dark"};line(keys,"Theme",themes[theme],()->choose("Theme",themes,theme,i->{store.prefs.edit().putInt("theme",i).apply();recreate();}));
        TextView heightLabel=text("Key height   "+store.prefs.getInt("height",48)+" dp",15,ink());pad(heightLabel,0,7);keys.addView(heightLabel);SeekBar h=new SeekBar(this);h.setMax(24);h.setProgress(store.prefs.getInt("height",48)-40);keys.addView(h);h.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean user){if(user){store.prefs.edit().putInt("height",40+n).apply();heightLabel.setText("Key height   "+(40+n)+" dp");}}});
        LinearLayout test=group("Test and troubleshoot");test.addView(text("Tap here, then tap the toolbar microphone. Wait for Listening, say a phrase and tap Stop.",14,quiet()));EditText input=new EditText(this);input.setHint("Try your keyboard");input.setMinLines(2);input.setGravity(Gravity.TOP|Gravity.START);test.addView(input);
        toggle(test,"Use alternate microphone source","recognitionMic",false);
        button(test,"Show last capture diagnostics",()->new AlertDialog.Builder(this).setTitle("Local diagnostics").setMessage(store.prefs.getString("lastCaptureSummary","No completed capture yet.")+"\n\nOnly signal measurements are saved. No recording or transcript is logged.").setPositiveButton("OK",null).show());
        TextView privacy=text("Speech stays on your device. Network access is only for model files you choose to download. Password fields disable the microphone.",13,quiet());pad(privacy,6,16);body.addView(privacy);
        if("voice-language".equals(getIntent().getStringExtra("page"))&&saved==null)body.post(this::languagePicker);
    }
    private void refresh(){
        langValue.setText(ModelStore.display(selectedCode)+"  ›");packValue.setText(selectedPack==null?"—":selectedPack.label()+"  ›");
        boolean ok=selectedPack!=null&&store.present(selectedPack)&&store.present(store.vad);
        downloadStatus.setText(ok?"✓ Downloaded · ready offline":"Download once to dictate offline.");
        get.setText(ok?"Verify / repair files":"Download language pack");get.setEnabled(!busy&&selectedPack!=null);remove.setEnabled(!busy&&store.present(selectedPack));
    }
    private void languagePicker(){
        if(busy)return;List<String> all=store.languages();all.sort(Comparator.comparing(ModelStore::display));List<String> visible=new ArrayList<>(all);
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);pad(box,16,2);EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search name or language code");box.addView(search);
        ListView list=new ListView(this);box.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
        Runnable show=()->{String q=search.getText().toString().toLowerCase(Locale.ROOT);visible.clear();List<String> names=new ArrayList<>();for(String c:all){
            String name=ModelStore.display(c);Locale l=Locale.forLanguageTag(c.replace('_','-'));String nativeName=l.getDisplayName(l);
            if((name+" "+nativeName).toLowerCase(Locale.ROOT).contains(q)){visible.add(c);names.add((store.ready(c)?"✓   ":"")+name);}}
            list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,names));
        };show.run();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Voice language").setView(box).setNegativeButton("Cancel",null).create();
        list.setOnItemClickListener((a,b,pos,id)->{selectedCode=visible.get(pos);selectedPack=store.selected(selectedCode);store.choose(selectedCode,selectedPack);refresh();dialog.dismiss();});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){show.run();}public void afterTextChanged(Editable s){}});
        dialog.show();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void packPicker(){List<ModelStore.Pack> opts=store.choices(selectedCode);choose("Speech model for "+selectedCode,opts.stream().map(ModelStore.Pack::label).toArray(String[]::new),opts.indexOf(selectedPack),i->{selectedPack=opts.get(i);store.choose(selectedCode,selectedPack);refresh();});}
    private void download(){if(busy||selectedPack==null)return;busy=true;get.setEnabled(false);remove.setEnabled(false);downloadStatus.setText("Verifying…");ModelStore.Pack p=selectedPack;
        new Thread(()->{String message=null;try{store.download(p,s->runOnUiThread(()->{if(!isDestroyed())downloadStatus.setText(s);}));}catch(Exception e){message=e.getMessage();}
            final String result=message;runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();if(result!=null)downloadStatus.setText("Download failed: "+result);});},"model-download").start();}
    private void remove(){if(busy||selectedPack==null)return;ModelStore.Pack p=selectedPack;new AlertDialog.Builder(this).setTitle("Remove downloaded model?").setMessage("All languages in this pack share its files. You can download it again.").setNegativeButton("Cancel",null).setPositiveButton("Remove",(a,b)->{
        busy=true;get.setEnabled(false);remove.setEnabled(false);new Thread(()->{store.delete(p);runOnUiThread(()->{if(!isDestroyed()){busy=false;refresh();}});},"model-delete").start();
    }).show();}
}
