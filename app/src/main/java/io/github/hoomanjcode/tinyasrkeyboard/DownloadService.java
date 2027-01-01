package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/** A single user-confirmed transfer. Never persist redirect URLs, editor state or credentials. */
public class DownloadService extends Service {
    private static final String CHANNEL="model-transfers", ID="request", JOB="job", STATUS="status";
    private static final int NOTIFICATION=41;
    private static final ExecutorService transfers=Executors.newSingleThreadExecutor();
    private static String running="";
    private static DownloadService owner;
    private String id,job;
    private volatile Thread worker;
    private volatile boolean paused;
    private final Handler main=new Handler(Looper.getMainLooper());
    private long lastUpdate;
    private String phase="";
    private NotificationManager notifications;

    static SharedPreferences state(Context context){
        return context.getSharedPreferences("model-transfers",MODE_PRIVATE);
    }
    static boolean busy(){return !running.isEmpty();}
    static String status(Context context){return state(context).getString(STATUS,"");}
    static String pending(Context context){return state(context).getString(JOB,"");}
    static String writing(LanguageModel model,boolean repair){
        return (repair?"repair-ai:":"ai:")+model.name();
    }
    static String speech(List<ModelStore.Pack> files,boolean repair){
        List<String> names=new ArrayList<>();
        for(ModelStore.Pack file:files)names.add(file.file);
        return (repair?"repair-speech:":"speech:")+String.join(",",names);
    }
    static String dictionaries(List<TypingDictionaries.Pack> packs){
        List<String> codes=new ArrayList<>();
        for(TypingDictionaries.Pack pack:packs)codes.add(pack.id);
        return "dict:"+String.join(",",codes);
    }
    static String typing(List<String> before,List<String> after){return typing(before,after,null);}
    static String typing(List<String> before,List<String> after,String active){
        return "typing:"+String.join(",",before)+";"+String.join(",",after)+
                (active!=null&&after.contains(active)?";"+active:"");
    }
    static boolean dictionary(String job){return job.startsWith("dict:")||job.startsWith("typing:");}
    private static List<String> typingSelection(String job,boolean target)throws IOException{
        String[] lists=job.substring("typing:".length()).split(";",-1);
        if(lists.length<2||lists.length>3)throw new ModelTransfer.Invalid("Typing selection changed");
        String list=lists[target?1:0];
        List<String> clean=TypingLayouts.sanitize(list);
        if(!String.join(",",clean).equals(list))throw new ModelTransfer.Invalid("Typing selection changed");
        return clean;
    }
    static boolean ai(String job){return job.startsWith("ai:")||job.startsWith("repair-ai:");}
    static void start(Context context,String job){
        if(busy()||job.isEmpty())return;
        String id=UUID.randomUUID().toString();
        running=id;
        state(context).edit().putString(JOB,job).putString(ID,id).putString(STATUS,"Preparing…").apply();
        try{
            if(context.startForegroundService(new Intent(context,DownloadService.class).putExtra(ID,id))!=null)
                return;
        }catch(RuntimeException restricted){/* keep the confirmed request for manual resume */}
        running="";
        state(context).edit().remove(ID).putString(STATUS,"Android could not start the transfer. Tap Resume.").apply();
    }
    static void pause(Context context){
        if(owner!=null)owner.requestPause();
        else if(busy()){
            running="";
            state(context).edit().remove(ID).putString(STATUS,"Paused").apply();
        }
    }
    static void forget(Context context,String job){
        if(!busy()&&job.equals(pending(context))){
            state(context).edit().remove(JOB).remove(ID).remove(STATUS).apply();
            context.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
        }
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        String request=intent==null?null:intent.getStringExtra(ID);
        if("pause".equals(intent==null?null:intent.getAction())){
            if(owner==this&&request!=null&&request.equals(id))requestPause();
            if(owner==null)stopSelf(startId);
            return START_NOT_STICKY;
        }
        if(owner!=null)return START_REDELIVER_INTENT;
        if(request==null||!request.equals(state(this).getString(ID,""))||pending(this).isEmpty()){
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        owner=this;
        running=id=request;
        job=pending(this);
        paused=false;
        notifications=getSystemService(NotificationManager.class);
        try{
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"Offline downloads",
                    NotificationManager.IMPORTANCE_LOW));
            startForeground(NOTIFICATION,notification("Preparing…",true),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        }catch(RuntimeException restricted){
            finish("Android restricted this download. Tap Resume in Settings.",false);
            return START_NOT_STICKY;
        }
        state(this).edit().putString(STATUS,"Starting transfer…").apply();
        transfers.execute(this::runTransfer);
        return START_REDELIVER_INTENT;
    }
    private Notification notification(String status,boolean active){
        Intent open=new Intent(this,SettingsActivity.class).putExtra("page",ai(job)?"ai":"languages")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent settings=PendingIntent.getActivity(this,NOTIFICATION,open,
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(active?android.R.drawable.stat_sys_download:android.R.drawable.stat_sys_download_done)
                .setContentTitle(ai(job)?"TinyASR · Writing model":dictionary(job)?"TinyASR · Typing dictionaries":"TinyASR · Speech files")
                .setContentText(status).setContentIntent(settings).setOnlyAlertOnce(true)
                .setOngoing(active).setAutoCancel(!active);
        if(active){
            int value=-1;
            int marker=status.lastIndexOf(' ');
            if(marker>=0&&status.endsWith("%"))
                try{value=Integer.parseInt(status.substring(marker+1,status.length()-1));}catch(NumberFormatException ignored){}
            builder.setProgress(100,Math.max(value,0),value<0);
            Intent pause=new Intent(this,DownloadService.class).setAction("pause").putExtra(ID,id)
                    .setData(android.net.Uri.parse("tinyasr:pause/"+id));
            builder.addAction(new Notification.Action.Builder(null,"Pause",
                    PendingIntent.getService(this,0,pause,PendingIntent.FLAG_IMMUTABLE)).build());
        }
        return builder.build();
    }
    private void notifyStatus(String status,boolean active){
        try{if(notifications.areNotificationsEnabled())notifications.notify(NOTIFICATION,notification(status,active));}
        catch(RuntimeException restricted){/* status remains available in Settings */}
    }
    private void requestPause(){
        paused=true;
        state(this).edit().remove(ID).putString(STATUS,"Pausing…").apply();
        Thread thread=worker;
        if(thread!=null)thread.interrupt();
    }
    private void progress(String status){
        long now=SystemClock.elapsedRealtime();
        String stage=status.replaceFirst("[0-9]+%$","");
        if(now-lastUpdate<500&&stage.equals(phase)&&!status.endsWith("100%"))return;
        lastUpdate=now;phase=stage;
        main.post(()->{
            if(owner!=this||paused)return;
            state(this).edit().putString(STATUS,status).apply();
            notifyStatus(status,true);
        });
    }
    private void runTransfer(){
        worker=Thread.currentThread();
        String message="Paused · Tap Resume to continue";
        boolean success=false;
        try{
            for(int attempt=0;!paused;attempt++){
                try{
                    transfer(job,this::progress);
                    success=true;
                    message=ai(job)?"Verified · Choose Use model in Settings":
                            dictionary(job)?"Typing dictionaries ready":"Speech files ready";
                    break;
                }catch(ModelTransfer.Invalid invalid){
                    message=invalid.getMessage()+" · Tap to review";
                    break;
                }catch(IOException failure){
                    if(paused)break;
                    if(attempt==3){message="Check connection and storage · Tap to resume";break;}
                    progress("Connection interrupted · retrying…");
                    Thread.sleep(2000L<<attempt);
                }
            }
        }catch(InterruptedException interrupted){/* pause */}
        catch(Exception failure){message="Download unavailable · Tap to review";}
        finally{worker=null;}
        String result=message;
        boolean complete=success;
        main.post(()->finish(result,complete));
    }
    void transfer(String request,Consumer<String> update)throws Exception{
        ModelStore store=new ModelStore(this);
        boolean repair=request.startsWith("repair-");
        String names=request.substring(request.indexOf(':')+1);
        if(ai(request)){
            LanguageModel m=LanguageModel.valueOf(names);
            LanguageSettings settings=new LanguageSettings(this,store.prefs);
            settings.install(m,status->update.accept(m.label+" · "+status),repair);
        }else if(dictionary(request)){
            TypingDictionaries dictionaries=new TypingDictionaries(this,store.prefs);
            List<TypingDictionaries.Pack> packs=new ArrayList<>();
            if(request.startsWith("typing:"))
                packs=dictionaries.verifyNeeded(typingSelection(request,true),typingSelection(request,false));
            else for(String code:names.split(",",-1)){
                TypingDictionaries.Pack pack=TypingDictionaries.forLayout(code);
                if(pack==null)throw new ModelTransfer.Invalid("Dictionary catalog changed");
                packs.add(pack);
            }
            for(TypingDictionaries.Pack pack:packs){
                ModelTransfer.check();
                dictionaries.install(pack,ModelTransfer.https(pack.source),status->update.accept(pack.label+" · "+status));
            }
        }else{
            Map<String,ModelStore.Pack> all=new HashMap<>();
            for(ModelStore.Pack p:store.packs)all.put(p.file,p);
            all.put(store.vad.file,store.vad);
            all.put(store.lid.file,store.lid);
            for(String name:names.split(",")){
                ModelTransfer.check();
                ModelStore.Pack pack=all.get(name);
                if(pack==null)throw new ModelTransfer.Invalid("Speech catalog changed");
                if(repair)store.repair(pack,update::accept);
                else if(!store.checked(pack))store.fetchAll(Collections.singletonList(pack),update::accept);
            }
        }
    }
    private void finish(String result,boolean complete){
        if(owner!=this)return;
        if(paused&&complete){complete=false;result="Paused · Tap Resume to continue";}
        if(complete&&job.startsWith("typing:"))result=finishTypingSelection(this,job);
        owner=null;
        running="";
        SharedPreferences.Editor changes=state(this).edit().remove(ID).putString(STATUS,result);
        if(complete)changes.remove(JOB);
        changes.apply();
        stopForeground(STOP_FOREGROUND_REMOVE);
        notifyStatus(result,false);
        stopSelf();
    }
    static String finishTypingSelection(Context context,String request){
        try{
            ModelStore store=new ModelStore(context);
            List<String> previous=typingSelection(request,false);
            List<String> selected=typingSelection(request,true);
            if(!TypingLayouts.sanitize(store.prefs.getString("typingLayouts","en,fa")).equals(previous)||
                    !new TypingDictionaries(context,store.prefs).needed(selected,previous).isEmpty())
                return "Dictionaries ready · Review typing layouts";
            SharedPreferences.Editor changed=store.prefs.edit().putString("typingLayouts",String.join(",",selected));
            String[] requestParts=request.substring("typing:".length()).split(";",-1);
            if(requestParts.length==3&&selected.contains(requestParts[2]))
                changed.putString("typingActive",requestParts[2]);
            changed.apply();
            return "Dictionaries ready · Typing layouts updated";
        }catch(Exception unavailable){
            return "Review typing layouts in Settings";
        }
    }

    // Android 15 can time-limit dataSync services. Remain buildable with the pinned API 34 SDK.
    public void onTimeout(int startId,int type){
        if(owner==this){
            requestPause();
            finish("Android paused the download · Tap to resume",false);
        }else stopSelf(startId);
    }
    @Override public void onDestroy(){
        if(owner==this){
            requestPause();
            owner=null;
            running="";
            state(this).edit().putString(STATUS,"Paused · Tap Resume to continue").apply();
        }
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
