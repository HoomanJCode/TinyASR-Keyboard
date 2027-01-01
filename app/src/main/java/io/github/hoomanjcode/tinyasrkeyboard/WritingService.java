package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.io.File;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Private bound process. No editor handle, network client, preference access or user text on disk. */
public final class WritingService extends Service {
    static final int RUN=1, CANCEL=2;
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private final NativeLanguage engine=new NativeLanguage();
    private AtomicBoolean active;
    private boolean destroyed;
    private int current;
    private final Handler handler=new Handler(Looper.getMainLooper(),this::receive);
    private final Messenger inbox=new Messenger(handler);

    @Override public IBinder onBind(Intent intent){return inbox.getBinder();}
    private void cancel(){
        if(active!=null){
            active.set(true);
            engine.cancel();
            active=null;
        }
    }
    private boolean receive(Message request){
        if(request.sendingUid!=android.os.Process.myUid()||destroyed)return true;
        int id=request.arg1;
        if(request.what==CANCEL){
            if(id==current)cancel();
            return true;
        }
        if(request.what!=RUN||request.replyTo==null)return true;
        cancel();
        current=id;
        AtomicBoolean token=active=new AtomicBoolean();
        Messenger reply=request.replyTo;
        Bundle data=request.getData();
        queue.execute(()->{
            if(token.get())return;
            Message answer=Message.obtain(null,RUN,id,0);
            try{
                LanguageModel model=LanguageModel.valueOf(data.getString("model"));
                NativeLanguage.Mode mode=NativeLanguage.Mode.valueOf(data.getString("mode"));
                File file=new File(getNoBackupFilesDir(),model.file);
                String input=data.getString("input");
                if(input.length()>4096||file.length()!=model.bytes||file.lastModified()!=data.getLong("stamp"))
                    throw new IllegalArgumentException();
                String output=engine.infer(file.getAbsolutePath(),input,mode,token);
                answer.getData().putString("output",output);
            }catch(RuntimeException|LinkageError|OutOfMemoryError failure){
                answer.arg2=1;
            }
            if(!token.get())try{reply.send(answer);}catch(RemoteException disconnected){/* client gone */}
        });
        return true;
    }
    @Override public void onDestroy(){
        cancel();
        queue.execute(engine::close);
        destroyed=true;
        super.onDestroy();
    }
}
