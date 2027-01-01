package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Shares TinyASR's serial decoder queue. The IME invalidates a request before any voice capture. */
final class LanguageRunner {
    private static volatile Report lastWords,lastWriting;
    private static final class Report {
        final LanguageModel model;
        final String message;
        Report(LanguageModel model,String message){this.model=model;this.message=message;}
    }

    static String status(LanguageModel model,boolean words){
        Report report=words?lastWords:lastWriting;
        return report!=null&&(report.model==null||report.model==model)?report.message:"No request in this session. Try the keyboard in an ordinary text field.";
    }

    static void localFailure(){lastWords=new Report(null,"Candidate processing unavailable for this input.");}
    private static void record(LanguageModel model,boolean words,String message){
        Report report=new Report(model,message);
        if(words)lastWords=report;else lastWriting=report;
    }

    private final WritingClient nativeModel;
    private static volatile LanguageModel paused;
    private final LanguageSettings settings;
    private final Handler main;
    private final ExecutorService worker;
    private final ActivityManager manager;
    private AtomicBoolean active;
    LanguageRunner(Context context,Handler main,ExecutorService worker,LanguageSettings settings){
        this.main=main;this.worker=worker;this.settings=settings;
        nativeModel=new WritingClient(context);
        manager=context.getSystemService(ActivityManager.class);
    }
    void cancel(boolean release){
        if(active!=null){
            active.set(true);
            active=null;
        }
        if(release&&!worker.isShutdown())worker.execute(nativeModel::close);
    }
    private String memoryProblem(LanguageModel model){
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        if(manager.isLowRamDevice()||info.totalMem<3L*1024*1024*1024)
            return "This device is below the local model memory requirement (3 GiB total RAM).";
        if(info.lowMemory||info.availMem<=info.threshold+model.bytes+512L*1024*1024)
            return "Android reports too little free memory for local AI. Try again after freeing memory.";
        return "";
    }
    void submit(String prompt,boolean words,Consumer<String> complete,Consumer<String> error){
        submit(prompt,words?NativeLanguage.Mode.NEXT_WORD:NativeLanguage.Mode.WRITING,complete,error);
    }
    boolean predictionsAvailable(){
        return available()&&settings.selected()!=paused;
    }
    boolean available(){
        LanguageModel model=settings.selected();
        return settings.ready(model)||settings.checkNeeded(model);
    }
    boolean reviewAvailable(){
        LanguageModel model=settings.selected();
        return model!=paused&&settings.ready(model);
    }
    void review(String prompt,Consumer<String> result,Consumer<String> unavailable){
        request(prompt,NativeLanguage.Mode.WRITING,true,result,unavailable);
    }
    void submit(String prompt,NativeLanguage.Mode mode,Consumer<String> complete,Consumer<String> error){
        request(prompt,mode,false,complete,error);
    }
    private void request(String prompt,NativeLanguage.Mode mode,boolean review,Consumer<String> complete,Consumer<String> error){
        cancel(false);
        LanguageModel model=settings.selected();
        boolean words=mode==NativeLanguage.Mode.PREFIX||mode==NativeLanguage.Mode.NEXT_WORD;
        if(review?!reviewAvailable():!available()){
            String issue=!settings.files.storageAvailable()?"On-device model storage is unavailable.":
                    model==null?"Choose an available model in On-device AI.":
                    settings.damaged(model)?"Repair the selected model in On-device AI.":
                    "Download the selected model in On-device AI.";
            if(!review)record(model,words,issue);
            error.accept(issue);
            return;
        }
        AtomicBoolean token=new AtomicBoolean();
        active=token;
        worker.execute(()->{
            String result="",failure="";
            boolean keep=false;
            long started=System.nanoTime();
            try{
                if(token.get())return;
                failure=memoryProblem(model);
                if(failure.isEmpty()&&settings.selected()==model&&(review?settings.ready(model):
                        settings.verifyIfNeeded(model,unused->{},token::get))){
                    if(token.get()||settings.selected()!=model)return;
                    if(words&&paused==model)throw new java.io.IOException();
                    result=nativeModel.infer(model,settings.files.path(model).lastModified(),prompt,mode,token);
                    if(token.get())return;
                    if(paused==model)paused=null;
                    keep=settings.enabled(LanguageSettings.WARM)&&memoryProblem(model).isEmpty();
                    if(result.isEmpty())failure=words?"The model returned no usable word candidates.":
                            "The model returned no usable response or reached its limit. Try a shorter request or the other model.";
                }else if(failure.isEmpty())failure="Could not verify the selected model. Check its status in On-device AI.";
            }catch(LinkageError unavailable){
                failure="The local AI runtime could not load on this Android device.";
            }catch(OutOfMemoryError unavailable){
                failure="Android could not allocate memory for the local model.";
            }catch(Exception unavailable){
                if(!review&&!token.get())paused=model;
                failure="Writing service unavailable. Local typing stays on. Retry from Writing tools.";
            }finally{
                if(!keep)nativeModel.close();
            }
            if(token.get())return;
            final String output=result,reason=failure;
            final long elapsed=(System.nanoTime()-started)/1000000;
            main.post(()->{
                if(active!=token||token.get())return;
                active=null;
                if(!review)record(model,words,reason.isEmpty()?"Model responded in "+elapsed+" ms on this device.":reason);
                if(!reason.isEmpty())error.accept(reason);
                else complete.accept(output);
            });
        });
    }
}
