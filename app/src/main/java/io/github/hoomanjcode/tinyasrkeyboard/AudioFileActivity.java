package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only a visible user-selected import. URI permission ends with the activity task. */
public final class AudioFileActivity extends Activity {
    private static final int PICK=67;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final CancellationSignal cancel=new CancellationSignal();
    private FileTranscript job;
    private TextView label;
    private ProgressBar progress;
    private Button close;
    private boolean picking,running,published;
    private Uri selected;
    private Thread worker;
    private final AtomicBoolean updatePending=new AtomicBoolean();

    static String tr(Context c,String en,String fa){
        return "fa".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage())?fa:en;
    }
    static String title(Context c){return tr(c,"Transcribe audio file","تبدیل فایل صوتی به متن");}
    static Intent picker(){
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    private String t(String en,String fa){return tr(this,en,fa);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setFinishOnTouchOutside(false);
        job=state==null?FileTranscript.claim(getIntent().getLongExtra("request",-1)):null;
        if(job==null||!VoiceNoteActivity.unlocked(this)){stopImport();return;}
        setTitle(title(this));
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int margin=Math.round(20*getResources().getDisplayMetrics().density);
        box.setPadding(margin,margin,margin,margin);
        label=new TextView(this);label.setTextSize(16);
        label.setText(t("Choose audio on this device","یک فایل صوتی از دستگاه انتخاب کنید"));
        box.addView(label,-1,-2);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        box.addView(progress,-1,-2);
        close=new Button(this);
        close.setFilterTouchesWhenObscured(true);
        close.setText(t("Cancel","لغو"));
        close.setOnClickListener(v->stopImport());
        box.addView(close,-1,-2);
        setContentView(box);
        picking=true;
        try{startActivityForResult(picker(),PICK);}
        catch(RuntimeException missing){
            picking=false;failure(t("File picker unavailable.","انتخاب فایل در دسترس نیست."));
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=PICK||!picking||isFinishing())return;
        picking=false;
        if(result!=RESULT_OK){stopImport();return;}
        selected=data==null?null:data.getData();
        ClipData clips=data==null?null:data.getClipData();
        if(clips!=null&&clips.getItemCount()==1&&selected==null)selected=clips.getItemAt(0).getUri();
        if(selected==null||!"content".equals(selected.getScheme())||clips!=null&&
                (clips.getItemCount()!=1||!selected.equals(clips.getItemAt(0).getUri()))){
            selected=null;failure(t("Choose one local audio document.","یک فایل صوتی محلی انتخاب کنید."));return;
        }
        if(hasWindowFocus())begin();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)begin();
    }
    @Override protected void onResume(){
        super.onResume();
        if(hasWindowFocus())begin();
    }
    private void begin(){
        if(selected==null||running||isFinishing()||cancel.isCanceled())return;
        if(job!=FileTranscript.get()||!VoiceNoteActivity.unlocked(this)){stopImport();return;}
        Uri uri=selected;selected=null;running=true;
        label.setText(t("Checking audio and speech models…","در حال بررسی فایل و مدل‌های گفتار…"));
        worker=new Thread(()->{
            try{
                String text=AudioDocument.transcribe(getApplicationContext(),uri,cancel,this::update);
                main.post(()->{
                    if(!running||cancel.isCanceled()||isFinishing()||isDestroyed())return;
                    if(!VoiceNoteActivity.unlocked(this)||!job.publish(text)){stopImport();return;}
                    running=false;published=true;
                    Toast.makeText(this,t("Transcript ready. If needed, open Tools → Review transcript.",
                            "متن آماده است. در صورت نیاز ابزارها ← مرور متن را باز کنید."),Toast.LENGTH_LONG).show();
                    finish();
                });
            }catch(Exception|LinkageError e){
                main.post(()->{
                    if(!running||isFinishing()||isDestroyed()||cancel.isCanceled())return;
                    if(e instanceof AudioDocument.Missing)failure(t("Download or verify your speech language in Languages.","مدل گفتار را در زبان‌ها دریافت یا بررسی کنید."));
                    else if(e instanceof AudioDocument.Busy)failure(t("Finish the current recording first.","ابتدا ضبط در حال اجرا را پایان دهید."));
                    else if(e instanceof AudioDocument.NoSpeech)failure(t("No speech detected. Check your language.","گفتاری پیدا نشد. زبان انتخابی را بررسی کنید."));
                    else if(e instanceof FilePcm.Limit)failure(t("Limit exceeded. Try a shorter file (512 MiB, 2 hours, 96k characters).","فایل کوتاه‌تری انتخاب کنید. حداکثر ۵۱۲ مگابایت، ۲ ساعت یا ۹۶ هزار نویسه."));
                    else failure(t("Cannot read this audio. Try a local, unencrypted 16-bit PCM WAV file.","فایل قابل خواندن نیست. فایل WAV محلی و بدون رمز با PCM شانزده‌بیتی را امتحان کنید."));
                });
            }
        },"TinyASR-file");
        worker.start();
    }
    private void update(long samples,long total){
        if(!updatePending.compareAndSet(false,true))return;
        main.post(()->{
            updatePending.set(false);
            if(!running||cancel.isCanceled()||isFinishing())return;
            if(!VoiceNoteActivity.unlocked(this)||job!=FileTranscript.get()){stopImport();return;}
            label.setText(t("Transcribing locally · ","تبدیل روی دستگاه · ")+samples/16000+t(" s"," ثانیه"));
            if(total>0){progress.setIndeterminate(false);progress.setProgress((int)Math.min(99,samples*100/total));}
        });
    }
    private void failure(String message){
        running=false;job.clear();
        label.setText(message);progress.setVisibility(View.GONE);close.setText(t("Close","بستن"));
    }
    private void cancelWork(){
        running=false;selected=null;
        if(job!=null&&!published)job.clear();
        if(worker!=null)worker.interrupt();
        cancel.cancel();
    }
    private void stopImport(){cancelWork();finish();}
    @Override public void onBackPressed(){stopImport();}
    @Override protected void onPause(){
        if(!picking&&!published&&!isFinishing())stopImport();
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(!published)cancelWork();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
        if(published)job.returned();
    }
}
