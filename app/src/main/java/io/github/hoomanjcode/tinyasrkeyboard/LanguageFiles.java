package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;

/** Independent of editor state. Only the settings confirmation handler may request a transfer. */
final class LanguageFiles {
    final File root;
    LanguageFiles(File root){this.root=root;}
    File path(LanguageModel m){return new File(root,m.file);}
    File partial(LanguageModel m){return new File(root,m.file+".part");}
    boolean storageAvailable(){return root!=null&&root.isDirectory()&&root.canRead();}
    boolean installed(LanguageModel m){return storageAvailable()&&path(m).isFile();}
    boolean present(LanguageModel m){return installed(m)&&path(m).length()==m.bytes;}
    boolean any(LanguageModel m){return storageAvailable()&&(installed(m)||partial(m).exists());}
    private void requireStorage()throws IOException {
        if(!storageAvailable())throw new IOException("Model storage is unavailable");
    }

    private static void check() throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");
    }
    void remove(LanguageModel m)throws IOException {
        synchronized(LanguageFiles.class){
            requireStorage();
            Files.deleteIfExists(path(m).toPath());
            Files.deleteIfExists(partial(m).toPath());
        }
    }
    static boolean copy(InputStream in,OutputStream out,LanguageModel m,Consumer<String> progress)throws Exception{
        return copy(in,out,m,progress,()->false);
    }
    private static boolean copy(InputStream in,OutputStream out,LanguageModel m,Consumer<String> progress,
                                BooleanSupplier cancelled)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        long count=0;
        int n,last=-1;
        byte[] buffer=new byte[128*1024];
        while((n=in.read(buffer))!=-1){
            check();
            if(cancelled.getAsBoolean())throw new InterruptedIOException("Cancelled");
            count+=n;
            if(count>m.bytes)return false;
            digest.update(buffer,0,n);
            if(out!=null)out.write(buffer,0,n);
            int pct=(int)(100*count/m.bytes);
            if(last!=pct){
                last=pct;
                progress.accept((out==null?"Verifying":"Downloading")+" · "+pct+"%");
            }
        }
        check();
        return count==m.bytes&&new java.math.BigInteger(1,digest.digest()).equals(new java.math.BigInteger(m.sha,16));
    }
    boolean verify(LanguageModel model,Consumer<String> progress,BooleanSupplier cancelled)throws Exception{
        requireStorage();
        if(!present(model))return false;
        try(InputStream in=new FileInputStream(path(model))){
            return copy(in,null,model,progress,cancelled);
        }
    }
    void install(LanguageModel model,Consumer<String> progress)throws Exception{
        install(model,progress,false);
    }
    void install(LanguageModel model,Consumer<String> progress,boolean repair)throws Exception{
        requireStorage();
        check();
        if(!repair&&verify(model,progress,()->false))return;
        File tmp=partial(model);
        ModelTransfer.fetch(ModelTransfer.https(model.url),tmp,model.bytes,model.sha,progress);
        synchronized(LanguageFiles.class){
            check();
            Files.move(tmp.toPath(),path(model).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
