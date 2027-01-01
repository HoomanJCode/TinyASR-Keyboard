package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.*;
import android.os.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Confined to the serial decoder queue. Only short, already-authorized prompts cross private Binder. */
final class WritingClient {
    private static final AtomicInteger sequence=new AtomicInteger();
    private final Context context;
    private Connection connection;
    WritingClient(Context context){this.context=context.getApplicationContext();}

    private static final class Connection implements ServiceConnection {
        final CompletableFuture<Messenger> ready=new CompletableFuture<>();
        volatile boolean dead;
        volatile CompletableFuture<String> pending;
        public void onServiceConnected(ComponentName name,IBinder binder){
            if(!dead)ready.complete(new Messenger(binder));
        }
        public void onServiceDisconnected(ComponentName name){
            dead=true;
            ready.completeExceptionally(new IOException());
            CompletableFuture<String> result=pending;
            if(result!=null)result.completeExceptionally(new IOException());
        }
        public void onNullBinding(ComponentName name){onServiceDisconnected(name);}
        public void onBindingDied(ComponentName name){onServiceDisconnected(name);}
    }
    private static <T> T waitFor(CompletableFuture<T> result,AtomicBoolean token,long millis)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+millis;
        while(!token.get()){
            try{return result.get(25,TimeUnit.MILLISECONDS);}
            catch(TimeoutException retry){if(SystemClock.elapsedRealtime()>=deadline)throw retry;}
        }
        return null;
    }
    String infer(LanguageModel model,long stamp,String prompt,NativeLanguage.Mode mode,AtomicBoolean token)throws Exception{
        return infer(model,stamp,prompt,mode,token,Long.MAX_VALUE);
    }
    private static long left(long deadline,long limit)throws TimeoutException{
        if(deadline==Long.MAX_VALUE)return limit;
        long ms=deadline-System.nanoTime()/1000000;
        if(ms<=0)throw new TimeoutException();
        return Math.min(limit,ms);
    }
    String infer(LanguageModel model,long stamp,String prompt,NativeLanguage.Mode mode,AtomicBoolean token,long deadline)throws Exception{
        if(connection==null){
            connection=new Connection();
            if(!context.bindService(new Intent(context,WritingService.class),connection,Context.BIND_AUTO_CREATE))
                throw new IOException();
        }
        Connection bound=connection;
        Messenger service=waitFor(bound.ready,token,left(deadline,5000));
        if(service==null||token.get())return "";
        int id=sequence.incrementAndGet();
        CompletableFuture<String> result=new CompletableFuture<>();
        bound.pending=result;
        if(bound.dead)throw new IOException();
        Message task=Message.obtain(null,WritingService.RUN,id,0);
        task.replyTo=new Messenger(new Handler(Looper.getMainLooper(),reply->{
            if(reply.arg1==id){
                if(reply.arg2==0)result.complete(reply.getData().getString("output",""));
                else result.completeExceptionally(new IOException());
            }
            return true;
        }));
        task.getData().putString("model",model.name());
        task.getData().putString("mode",mode.name());
        task.getData().putLong("stamp",stamp);
        task.getData().putString("input",prompt);
        try{
            service.send(task);
            String answer=waitFor(result,token,left(deadline,45000));
            return answer==null?"":answer;
        }finally{
            bound.pending=null;
            if(!result.isDone())try{service.send(Message.obtain(null,WritingService.CANCEL,id,0));}
            catch(RemoteException gone){/* unbinding also cancels */}
        }
    }
    void close(){
        if(connection!=null){
            try{context.unbindService(connection);}catch(IllegalArgumentException gone){/* bind failed */}
            connection=null;
        }
    }
}
