package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import javax.net.ssl.HttpsURLConnection;

/** Independent of editor state. Only the settings confirmation handler may request a transfer. */
final class LanguageFiles {
    final File root;
    LanguageFiles(File root){this.root=root;}
    File path(LanguageModel m){return new File(root,m.file);}
    private File partial(LanguageModel m){return new File(root,m.file+".part");}
    boolean present(LanguageModel m){File file=path(m);return file.isFile()&&file.length()==m.bytes;}
    boolean any(LanguageModel m){return path(m).exists()||partial(m).exists();}

    private static void check() throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");
    }
    void remove(LanguageModel m)throws IOException {
        synchronized(LanguageFiles.class){
            Files.deleteIfExists(path(m).toPath());
            Files.deleteIfExists(partial(m).toPath());
        }
    }
    private static HttpsURLConnection connect(LanguageModel m)throws IOException {
        URL url=new URL(m.url);
        for(int i=0;i<6;i++){
            check();
            String host=url.getHost();
            if(!url.getProtocol().equals("https")||!(host.equals("huggingface.co")||
                    host.endsWith(".huggingface.co")||host.endsWith(".hf.co")))
                throw new IOException("Unexpected model host");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);c.setReadTimeout(15000);
            c.setRequestProperty("Accept-Encoding","identity");
            try{
                int code=c.getResponseCode();
                if(code==200)return c;
                String next=c.getHeaderField("Location");
                if(code<300||code>=400||next==null)throw new IOException("Model unavailable");
                url=new URL(url,next);
            }catch(IOException e){c.disconnect();throw e;}
            c.disconnect();
        }
        throw new IOException("Too many redirects");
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
        if(!present(model))return false;
        try(InputStream in=new FileInputStream(path(model))){
            return copy(in,null,model,progress,cancelled);
        }
    }
    void install(LanguageModel model,Consumer<String> progress)throws Exception{
        install(model,progress,false);
    }
    void install(LanguageModel model,Consumer<String> progress,boolean repair)throws Exception{
        synchronized(LanguageFiles.class){
            File tmp=partial(model);
            Files.deleteIfExists(tmp.toPath());
            if(!repair&&verify(model,progress,()->false))return;
            if(root.getUsableSpace()<model.bytes+32*1024*1024L)throw new IOException("Low storage");
            HttpsURLConnection c=connect(model);
            try{
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(tmp)){
                    if(!copy(in,out,model,progress))throw new IOException("Failed integrity check");
                    out.getFD().sync();
                }
                check();
                progress.accept("Verifying · checksum complete");
                Files.move(tmp.toPath(),path(model).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{
                c.disconnect();
                Files.deleteIfExists(tmp.toPath());
            }
        }
    }
}
