package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Shares TinyASR's serial decoder queue. The IME invalidates a request before any voice capture. */
final class LanguageRunner {
    private final NativeLanguage nativeModel=new NativeLanguage();
    private final LanguageSettings settings;
    private final Handler main;
    private final ExecutorService worker;
    private final ActivityManager manager;
    private AtomicBoolean active;
    LanguageRunner(Context context,Handler main,ExecutorService worker,LanguageSettings settings){
        this.main=main;this.worker=worker;this.settings=settings;
        manager=context.getSystemService(ActivityManager.class);
    }
    void cancel(boolean release){
        if(active!=null){
            active.set(true);
            nativeModel.cancel();
            active=null;
        }
        if(release&&!worker.isShutdown())worker.execute(nativeModel::close);
    }
    private boolean enoughMemory(LanguageModel model){
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return !manager.isLowRamDevice()&&!info.lowMemory&&info.totalMem>=3L*1024*1024*1024
            &&info.availMem>info.threshold+model.bytes+512L*1024*1024;
    }
    void submit(String prompt,boolean words,Consumer<String> complete,Consumer<String> error){
        cancel(false);
        LanguageModel model=settings.selected();
        if(!settings.ready(model)){error.accept("Verify the model in On-device AI");return;}
        AtomicBoolean token=new AtomicBoolean();
        active=token;
        worker.execute(()->{
            String result="",failure="";
            boolean keep=false;
            try{
                if(token.get())return;
                if(!enoughMemory(model))failure="Not enough free memory for this model";
                else if(settings.ready(model)&&settings.selected()==model){
                    result=nativeModel.infer(settings.files.path(model).getAbsolutePath(),prompt,words,token);
                    keep=settings.enabled(LanguageSettings.WARM)&&enoughMemory(model);
                }else failure="Check the selected model";
            }catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){
                failure="Local AI unavailable. Check memory and verify the model.";
            }finally{
                if(!keep)nativeModel.close();
            }
            if(token.get())return;
            final String output=result,reason=failure;
            main.post(()->{
                if(active!=token||token.get())return;
                active=null;
                if(!reason.isEmpty())error.accept(reason);
                else complete.accept(output);
            });
        });
    }
}
