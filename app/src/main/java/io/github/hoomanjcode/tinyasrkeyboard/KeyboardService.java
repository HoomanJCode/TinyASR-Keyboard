package io.github.hoomanjcode.tinyasrkeyboard;
import android.Manifest;import android.content.*;import android.content.pm.PackageManager;import android.content.res.Configuration;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.inputmethodservice.InputMethodService;import android.media.*;import android.os.*;import android.view.*;import android.view.inputmethod.*;import android.widget.*;import java.util.Arrays;import java.util.concurrent.*;

public final class KeyboardService extends InputMethodService {
 final Handler main=new Handler(Looper.getMainLooper());final ExecutorService worker=Executors.newSingleThreadExecutor();ModelStore store;LinearLayout surface;TextView status;Button mic;boolean shown=false,fa=false,shift=false,caps=false;int mode=0,epoch=0;long lastShift=0;String message="";Capture active;boolean workerBusy=false;
 static final class Capture{final int epoch;final String lang;final ModelStore.Pack pack;volatile boolean stop=false,cancel=false;Capture(int e,String l,ModelStore.Pack p){epoch=e;lang=l;pack=p;}}
 int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
 boolean dark(){int t=store==null?0:store.prefs.getInt("theme",0);return t==2||(t==0&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);}
 int bg(){return dark()?0xff202428:0xffe6ebec;}int keyBg(){return dark()?0xff373f43:0xfffdfefe;}int ink(){return dark()?0xfff0f4f3:0xff263238;}int accent(){return dark()?0xff95d5c7:0xff126d67;}
 GradientDrawable rounded(int c,int radius){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));return d;}
 @Override public void onCreate(){super.onCreate();try{store=new ModelStore(this);}catch(Exception e){message="Catalog unavailable";}if(store!=null)fa=store.prefs.getBoolean("persianText",false);}
 @Override public View onCreateInputView(){surface=new LinearLayout(this);surface.setOrientation(1);surface.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);surface.setPadding(dp(3),dp(3),dp(3),dp(6));build();return surface;}
 @Override public boolean onEvaluateFullscreenMode(){return false;}
 @Override public void onStartInput(EditorInfo e,boolean restart){super.onStartInput(e,restart);invalidate();shift=false;caps=false;mode=0;}
 @Override public void onStartInputView(EditorInfo e,boolean restart){super.onStartInputView(e,restart);shown=true;message="";build();}
 @Override public void onFinishInputView(boolean finishing){shown=false;invalidate();super.onFinishInputView(finishing);}
 @Override public void onWindowHidden(){shown=false;invalidate();super.onWindowHidden();}
 @Override public void onFinishInput(){invalidate();super.onFinishInput();}
 @Override public void onDestroy(){invalidate();worker.shutdownNow();super.onDestroy();}
 void invalidate(){epoch++;if(active!=null){active.cancel=true;active.stop=true;active=null;}message="";}
 boolean sensitive(){EditorInfo e=getCurrentInputEditorInfo();return e==null||KeyboardLogic.password(e.inputType)||(e.inputType&15)==0;}
 void setStatus(String m){message=m;if(status!=null)status.setText(statusText());if(mic!=null){mic.setText(active==null?"🎙":active.stop?"…":"■");mic.setContentDescription(active==null?"Start dictation":"Stop dictation");mic.setEnabled(!sensitive());}}
 String statusText(){if(!message.isEmpty())return message;if(sensitive())return "Microphone off in protected field";if(store==null)return "Voice not ready";return store.ready(store.language())?"● "+store.language()+" · Offline ready":"↓ "+store.language()+" · Download model";}
 LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(0);r.setGravity(Gravity.CENTER);surface.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
 Button key(LinearLayout row,String text,String desc,float weight,int h,boolean special,Runnable action){Button b=new Button(this);b.setText(text);b.setTextSize(special?15:19);b.setTextColor(special?accent():ink());b.setAllCaps(false);b.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(0,0,0,0);b.setSingleLine(true);b.setBackground(rounded(special?(dark()?0xff2e514d:0xffd0e7e2):keyBg(),8));b.setContentDescription(desc);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),weight);p.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(b,p);b.setOnClickListener(v->{if(store==null||store.prefs.getBoolean("haptic",true))v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);action.run();});return b;}
 void build(){if(surface==null)return;surface.removeAllViews();surface.setBackgroundColor(bg());int h=store==null?48:Math.max(40,Math.min(64,store.prefs.getInt("height",48)));LinearLayout toolbar=row();key(toolbar,"⚙","Settings",1,42,true,this::settings);key(toolbar,fa?"فا":"EN","Switch typing language",1.1f,42,true,()->{abortForTyping();fa=!fa;mode=0;shift=false;if(store!=null)store.prefs.edit().putBoolean("persianText",fa).apply();build();});
 key(toolbar,"↔","Text editing tools",1,42,true,()->{abortForTyping();mode=mode==4?0:4;build();});
 status=new TextView(this);status.setTextColor(ink());status.setTextSize(13);status.setGravity(Gravity.CENTER);status.setText(statusText());toolbar.addView(status,new LinearLayout.LayoutParams(0,dp(42),5));status.setOnClickListener(v->settings());
 if(active!=null)key(toolbar,"×","Cancel dictation",1,42,true,()->{invalidate();build();});mic=key(toolbar,active==null?"🎙":active.stop?"…":"■",active==null?"Start dictation":"Stop dictation",1.3f,42,true,this::toggleMic);mic.setEnabled(!sensitive());
 if(mode==4){
  LinearLayout arrows=row();key(arrows,"←","Cursor left",1,h,true,()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));key(arrows,"↑","Cursor up",1,h,true,()->cursor(KeyEvent.KEYCODE_DPAD_UP));key(arrows,"↓","Cursor down",1,h,true,()->cursor(KeyEvent.KEYCODE_DPAD_DOWN));key(arrows,"→","Cursor right",1,h,true,()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
  LinearLayout edit=row();key(edit,"Select all","Select all",1.4f,h,true,()->edit(android.R.id.selectAll));key(edit,"Cut","Cut selected text",1,h,true,()->edit(android.R.id.cut));key(edit,"Copy","Copy selected text",1,h,true,()->edit(android.R.id.copy));key(edit,"Paste","Paste text",1,h,true,()->edit(android.R.id.paste));
  LinearLayout last=row();key(last,"Undo","Undo",1,h,true,()->edit(android.R.id.undo));key(last,"Redo","Redo",1,h,true,()->edit(android.R.id.redo));key(last,"ABC","Return to typing",1,h,true,()->{mode=0;build();});return;
 }
 // Number row on letter layout; symbols have a dedicated number row of their own.
 if(mode==0){LinearLayout numbers=row();String seq=fa?"۱۲۳۴۵۶۷۸۹۰":"1234567890";for(int i=0;i<seq.length();i++){String k=seq.substring(i,i+1);key(numbers,k,k,1,32,false,()->type(k));}}
 String[][] rows=KeyboardLogic.rows(fa,mode);for(int ri=0;ri<rows.length;ri++){LinearLayout r=row();if(ri==2&&mode==0)key(r,fa?"ٔ":caps?"⇪":"⇧","Shift",1.2f,h,true,()->{if(fa)type("ٔ");else {long now=SystemClock.elapsedRealtime();if(now-lastShift<350){caps=!caps;shift=caps;}else {caps=false;shift=!shift;}lastShift=now;build();}});
  for(String raw:rows[ri]){String k=KeyboardLogic.key(raw,shift,fa,mode);key(r,k,k,1,h,false,()->type(k));}
  if(ri==2){Button del=key(r,"⌫","Delete",1.3f,h,true,this::erase);del.setOnLongClickListener(v->{erase();return true;});repeatOnHold(del);}}
 LinearLayout bottom=row();key(bottom,mode==0?"?123":mode==1?"=\\<":"ABC","Change keyboard layout",1.3f,h,true,()->{abortForTyping();mode=mode==0?1:mode==1?2:0;build();});key(bottom,"🌐","Switch to another keyboard",1,h,true,this::picker);key(bottom,"☺","Emoji",1,h,true,()->{abortForTyping();mode=mode==3?0:3;build();});key(bottom,fa?"،":",","Comma",.8f,h,false,()->type(fa?"،":","));
 Button space=key(bottom,fa?"فاصله":"English","Space",3.8f,h,false,()->type(" "));space.setOnLongClickListener(v->{picker();return true;});key(bottom,fa?"‌":".",fa?"Half space":"Period",.8f,h,false,()->type(fa?"\u200c":"."));key(bottom,"↵","Enter / editor action",1.3f,h,true,this::enter);
 }
 void repeatOnHold(Button b){final Runnable[] run={null};run[0]=()->{if(!b.isPressed())return;erase();main.postDelayed(run[0],65);};b.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)main.postDelayed(run[0],450);if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)main.removeCallbacks(run[0]);return false;});}
 void picker(){invalidate();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();}
 void settings(){invalidate();Intent i=new Intent(this,SettingsActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{startActivity(i);}catch(Exception e){setStatus("Open TinyASR Keyboard settings");}}
 void abortForTyping(){if(active!=null){invalidate();build();}}
 void cursor(int code){abortForTyping();sendDownUpKeyEvents(code);}
 void edit(int action){abortForTyping();if(sensitive()&&(action==android.R.id.cut||action==android.R.id.copy))return;InputConnection c=getCurrentInputConnection();if(c!=null)c.performContextMenuAction(action);}
 void type(String text){abortForTyping();InputConnection c=getCurrentInputConnection();if(c!=null)c.commitText(text,1);if(shift&&!caps){shift=false;build();}}
 void erase(){abortForTyping();InputConnection c=getCurrentInputConnection();if(c==null)return;CharSequence s=c.getSelectedText(0);if(s!=null&&s.length()>0)c.commitText("",1);else c.deleteSurroundingTextInCodePoints(1,0);}
 void enter(){abortForTyping();InputConnection c=getCurrentInputConnection();EditorInfo e=getCurrentInputEditorInfo();if(c==null||e==null)return;int a=e.imeOptions&EditorInfo.IME_MASK_ACTION;if(a!=EditorInfo.IME_ACTION_NONE&&a!=EditorInfo.IME_ACTION_UNSPECIFIED&&(e.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0)c.performEditorAction(e.actionId!=0?e.actionId:a);else c.commitText("\n",1);}
 void toggleMic(){if(active!=null){if(!active.stop){active.stop=true;setStatus("Transcribing…");}return;}if(workerBusy){setStatus("Finishing previous dictation…");return;}if(sensitive()||!shown)return;if(store==null){settings();return;}if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){setStatus("Allow microphone in settings");settings();return;}String lang=store.language();ModelStore.Pack p=store.selected(lang);if(!store.ready(lang)){setStatus("Download the language model first");settings();return;}
 Capture cap=new Capture(epoch,lang,p);active=cap;message="Listening… tap ■ to stop";build();workerBusy=true;worker.execute(()->{try{record(cap);}finally{main.post(()->{workerBusy=false;if(shown&&active==null)build();});}});}
 void record(Capture cap){short[] pcm=new short[16000*60];int total=0;AudioRecord audio=null;String result=null,error=null;try{
  // No model loading or disk/network work before explicit capture. No audio files are created.
  int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);if(min<=0)throw new IllegalStateException("Microphone unsupported");
  if(cap.cancel)return;audio=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,6400));if(audio.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Cannot open microphone");if(cap.cancel)return;audio.startRecording();
  while(!cap.stop&&!cap.cancel&&total<pcm.length){int n=audio.read(pcm,total,Math.min(1600,pcm.length-total),AudioRecord.READ_BLOCKING);if(n<0)throw new IllegalStateException("Microphone error "+n);total+=n;}
  audio.stop();audio.release();audio=null;if(cap.cancel)return;
  main.post(()->{if(active==cap){cap.stop=true;setStatus("Transcribing locally…");}});
  if(total<1600)throw new IllegalStateException("Hold for a longer phrase");
  short[] input=Arrays.copyOf(pcm,total);try{synchronized(ModelStore.LOCK){store.verify(cap.pack);store.verify(store.vad);if(cap.cancel)return;result=NativeSpeech.transcribe(store.path(cap.pack).getAbsolutePath(),store.path(store.vad).getAbsolutePath(),cap.lang,input);}}finally{Arrays.fill(input,(short)0);}
 }catch(Exception|LinkageError e){error=e.getMessage()==null?"Local recognition failed":e.getMessage();}finally{if(audio!=null){try{audio.stop();}catch(Exception ignored){}audio.release();}Arrays.fill(pcm,(short)0);}
 final String text=result,problem=error;main.post(()->{if(cap.cancel||active!=cap||epoch!=cap.epoch||!shown||sensitive())return;active=null;message=problem!=null?problem:text==null||text.isEmpty()?"No speech recognized":"";if(problem==null&&text!=null&&!text.isEmpty()){InputConnection c=getCurrentInputConnection();if(c!=null)c.commitText(KeyboardLogic.prefix(c.getTextBeforeCursor(1,0),text),1);}build();});}
}
