package io.github.hoomanjcode.tinyasrkeyboard;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.os.*;
import android.provider.Settings;
import android.widget.Toast;

/** One explicitly started display session. No microphone, models, editor or note access. */
public final class VoiceOrbService extends Service {
    private static final int ID=7321;
    private static final String CHANNEL="tinyasr.voice.orb";
    private static final String STOP="tinyasr.orb.STOP";
    // All entry points run on the main looper. Never persist or replay a start.
    private static VoiceOrbService current;
    private static SettingsActivity settings;
    private static VoiceNoteActivity panel;
    private static int sequence,pending;
    private OverlayOrb orb;
    private SharedPreferences prefs;
    private AppOpsManager ops;
    private boolean watching,screenOff,registered;
    private final Handler main=new Handler(Looper.getMainLooper());

    static boolean active(){return current!=null||pending!=0;}
    static boolean running(){return current!=null && current.permitted();}
    static void settingsFocus(SettingsActivity a,boolean focus){
        if(focus)settings=a;
        else if(settings==a)settings=null;
        refresh();
    }
    static void panelVisible(VoiceNoteActivity a,boolean visible){
        if(visible)panel=a;
        else if(panel==a)panel=null;
        refresh();
    }
    static void refresh(){
        if(current!=null)current.update();
    }
    static boolean notifications(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(nm==null||!nm.areNotificationsEnabled()||(Build.VERSION.SDK_INT>=33 &&
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED))return false;
        NotificationChannel channel=nm.getNotificationChannel(CHANNEL);
        return channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static boolean allowed(Context c){
        return Settings.canDrawOverlays(c) && notifications(c)
                && c.getSharedPreferences("keyboard",MODE_PRIVATE).getBoolean(VoiceNote.ENABLED,false);
    }
    static boolean start(SettingsActivity a){
        if(active()||!a.hasWindowFocus()||a.isFinishing()||!VoiceNoteActivity.unlocked(a)||!allowed(a))return false;
        pending=++sequence;
        try{
            Intent intent=new Intent(a,VoiceOrbService.class).putExtra("session",pending);
            if(a.startForegroundService(intent)!=null)return true;
        }catch(RuntimeException blocked){/* Keep the in-app route available. */}
        pending=0;
        return false;
    }
    static void stop(){
        pending=0;
        if(current!=null)current.end();
    }
    private void end(){
        if(current==this)current=null;
        VoiceNoteActivity.disarm();
        remove();
        if(panel!=null)panel.orbStopped();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if(settings!=null)settings.orbStatus();
    }
    private void remove(){
        if(orb!=null){orb.remove();orb=null;}
    }
    private boolean permitted(){return prefs!=null && allowed(this);}
    private void update(){
        try{syncWindow();}
        catch(RuntimeException denied){end();}
    }
    private void syncWindow(){
        if(current!=this)return;
        if(!permitted()){end();return;}
        if(screenOff||settings!=null||panel!=null||!VoiceNoteActivity.unlocked(this)){remove();return;}
        if(orb!=null)return;
        try{
            orb=new OverlayOrb(this,prefs,this::tap,this::end);
            orb.show();
        }catch(RuntimeException blocked){
            end();
            Toast.makeText(this,"Floating orb unavailable. Use Open voice note in TinyASR.",Toast.LENGTH_LONG).show();
        }
    }
    private void tap(){
        if(current!=this||orb==null||!permitted()||!VoiceNoteActivity.unlocked(this)){refresh();return;}
        // Keep the actual window visible until the dialog opens. A silent BAL denial
        // leaves the notification's direct, manual-review action available.
        VoiceNoteActivity.openFromOrb(this);
    }
    private Notification notification(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Voice note orb",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        nm.createNotificationChannel(channel);
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent review=PendingIntent.getActivity(this,ID,
                new Intent(this,VoiceNoteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),flags);
        PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,VoiceOrbService.class).setAction(STOP),flags);
        Notification.Builder n=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("TinyASR · Voice note orb")
                .setContentText("Tap to open the note. Press Record there to listen.")
                .setVisibility(Notification.VISIBILITY_SECRET).setOngoing(true).setOnlyAlertOnce(true)
                .setContentIntent(review).setDeleteIntent(stop)
                .addAction(new Notification.Action.Builder(null,"Stop orb",stop).build());
        if(Build.VERSION.SDK_INT>=31)n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return n.build();
    }
    private final BroadcastReceiver events=new BroadcastReceiver(){
        public void onReceive(Context c,Intent intent){
            String action=intent.getAction();
            if(Intent.ACTION_SCREEN_OFF.equals(action)){screenOff=true;VoiceNoteActivity.disarm();}
            if(Intent.ACTION_USER_PRESENT.equals(action)||Intent.ACTION_SCREEN_ON.equals(action))screenOff=false;
            update();
        }
    };
    private final AppOpsManager.OnOpChangedListener changed=(op,pkg)->main.post(this::update);
    private final SharedPreferences.OnSharedPreferenceChangeListener preference=(p,k)->{
        if(k==null||VoiceNote.ENABLED.equals(k))update();
    };
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null && STOP.equals(intent.getAction())){stop();stopSelf();return START_NOT_STICKY;}
        int ticket=intent==null?0:intent.getIntExtra("session",0);
        if(ticket==0||ticket!=pending){
            if(current==null)stopSelf();
            return START_NOT_STICKY;
        }
        pending=0;
        current=this;
        screenOff=false;
        prefs=getSharedPreferences("keyboard",MODE_PRIVATE);
        try{
            if(!permitted()||!VoiceNoteActivity.unlocked(this)){end();return START_NOT_STICKY;}
            Notification n=notification();
            if(Build.VERSION.SDK_INT>=34)startForeground(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(ID,n);
            if(registered){update();return START_NOT_STICKY;}
            prefs.registerOnSharedPreferenceChangeListener(preference);
            IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED);
            f.addAction(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(events,f,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(events,f);
            registered=true;
            ops=getSystemService(AppOpsManager.class);
            ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,getPackageName(),changed);
            watching=true;
            update();
            if(settings!=null)settings.orbStatus();
        }catch(RuntimeException blocked){
            end();
            Toast.makeText(this,"Cannot show the orb. Open Voice typing in TinyASR.",Toast.LENGTH_LONG).show();
        }
        return START_NOT_STICKY;
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        remove();update();
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        if(current==this){
            current=null;
            VoiceNoteActivity.disarm();
            if(panel!=null)panel.orbStopped();
        }
        remove();
        if(registered)unregisterReceiver(events);
        if(watching)ops.stopWatchingMode(changed);
        if(prefs!=null)prefs.unregisterOnSharedPreferenceChangeListener(preference);
        main.removeCallbacksAndMessages(null);
        if(settings!=null)settings.orbStatus();
        super.onDestroy();
    }
}
