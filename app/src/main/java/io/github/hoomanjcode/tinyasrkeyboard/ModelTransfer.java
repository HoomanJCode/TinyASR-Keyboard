package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

/** One writer per request. The pinned SHA-256 is the identity across expiring redirect URLs. */
final class ModelTransfer {
    interface Source {HttpURLConnection open(long from)throws IOException;}
    static final class Invalid extends IOException {Invalid(String message){super(message);}}
    static void check()throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Paused");
    }
    static Source https(String source){
        return from->{
            URL url=new URL(source);
            boolean speech="raw.githubusercontent.com".equals(url.getHost());
            for(int i=0;i<6;i++){
                check();
                String host=url.getHost();
                if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||
                    (url.getPort()!=-1&&url.getPort()!=443)||
                    !(speech?"raw.githubusercontent.com".equals(host):"huggingface.co".equals(host)
                        ||host.endsWith(".huggingface.co")||host.endsWith(".hf.co")))
                    throw new Invalid("Unexpected download host");
                HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(25000);
                connection.setRequestProperty("Accept-Encoding","identity");
                if(from>0)connection.setRequestProperty("Range","bytes="+from+"-");
                try{
                    int status=connection.getResponseCode();
                    if(status<300||status>=400)return connection;
                    String next=connection.getHeaderField("Location");
                    if(next==null)throw new Invalid("Missing redirect");
                    url=new URL(url,next);
                }catch(IOException error){connection.disconnect();throw error;}
                connection.disconnect();
            }
            throw new Invalid("Too many redirects");
        };
    }

    static void fetch(Source source,File partial,long size,String sha,Consumer<String> progress)throws Exception{
        check();
        long offset=partial.length();
        if(offset==size&&verified(partial,size,sha,progress))return;
        if(offset>=size)offset=0; // Only a failed checksum or an oversized partial starts afresh.
        boolean retryFull=offset>0;
        for(;;){
            check();
            HttpURLConnection c=source.open(offset);
            try{
                int status=c.getResponseCode();
                if(status==416&&offset>0){offset=0;continue;}
                if(status==200)offset=0;
                else if(status==206){
                    String expected="bytes "+offset+"-"+(size-1)+"/"+size;
                    if(!expected.equals(c.getHeaderField("Content-Range")))
                        throw new Invalid("Server returned an incorrect range");
                }else throw new IOException("HTTP "+status);
                String encoding=c.getContentEncoding();
                long length=c.getContentLengthLong();
                if(encoding!=null&&!"identity".equalsIgnoreCase(encoding)||length>=0&&length!=size-offset)
                    throw new Invalid("Unexpected response size or encoding");
                long available=partial.getParentFile().getUsableSpace();
                if(available+partial.length()<size+32L*1024*1024)
                    throw new Invalid("Free more storage, then resume");
                check();
                try(InputStream in=c.getInputStream();RandomAccessFile out=new RandomAccessFile(partial,"rw")){
                    if(offset>0&&out.length()!=offset)throw new Invalid("Partial file changed");
                    if(offset==0)out.setLength(0);
                    out.seek(offset);
                    byte[] buffer=new byte[64*1024];
                    long total=offset;
                    int last=-1,n;
                    while((n=in.read(buffer))!=-1){
                        check();
                        if(n>size-total)throw new Invalid("Excess download data");
                        out.write(buffer,0,n);
                        total+=n;
                        int percent=(int)(total*100/size);
                        if(percent!=last){progress.accept("Downloading · "+percent+"%");last=percent;}
                    }
                    out.getFD().sync();
                    if(total!=size)throw new EOFException("Interrupted download");
                }
            }finally{c.disconnect();}
            if(verified(partial,size,sha,progress))return;
            if(!retryFull||offset==0)throw new Invalid("Integrity check failed");
            progress.accept("Partial file damaged · restarting");
            offset=0;
            retryFull=false;
        }
    }
    static boolean verified(File file,long size,String sha,Consumer<String> progress)throws Exception{
        try(InputStream in=new FileInputStream(file)){
            return verified(in,size,sha,progress);
        }
    }

    static boolean verified(InputStream in,long size,String sha,Consumer<String> progress)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        byte[] buffer=new byte[128*1024];
        long count=0;
        int n,last=-1;
        while((n=in.read(buffer))!=-1){
            check();
            count+=n;
            if(count>size)return false;
            digest.update(buffer,0,n);
            int percent=(int)(count*100/size);
            if(percent!=last){progress.accept("Verifying · "+percent+"%");last=percent;}
        }
        check();
        return count==size&&new java.math.BigInteger(1,digest.digest()).equals(new java.math.BigInteger(sha,16));
    }
}
