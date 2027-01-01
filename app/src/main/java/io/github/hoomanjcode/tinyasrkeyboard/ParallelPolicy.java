package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.app.ActivityManager;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only constructed for an eligible plain-text field and explicit opt-in. */
final class ParallelPolicy implements ParallelSpeech.Policy {
    private final ActivityManager manager;
    private final LanguageSettings settings;
    private final LanguageModel model;
    private final long stamp;
    private final int count;
    private final WritingClient client;
    ParallelPolicy(Context context,LanguageSettings settings,int count){
        manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        this.settings=settings;this.count=count;
        model=settings.selected();
        stamp=model==null?0:settings.files.path(model).lastModified();
        client=new WritingClient(context);
    }
    public boolean allowed(){
        try{
            if(manager==null||manager.isLowRamDevice()||Runtime.getRuntime().availableProcessors()<count*2
                    ||!settings.prefs.getBoolean(ParallelSpeech.PREF,false)
                    ||model==null||settings.selected()!=model||!settings.ready(model)
                    ||settings.files.path(model).lastModified()!=stamp)return false;
            ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            return !info.lowMemory && info.totalMem>=3L*1024*1024*1024
                    && info.availMem>info.threshold+model.bytes+(384L+count*192L)*1024*1024;
        }catch(RuntimeException unavailable){return false;}
    }
    public String choose(MixedTail.Request r,AtomicBoolean stop)throws Exception{
        return client.infer(model,stamp,r.prompt,NativeLanguage.Mode.CONTINUE,stop,r.deadline);
    }
    public void close(){client.close();}
}
