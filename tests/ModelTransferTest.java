package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;

public class ModelTransferTest {
    private static final byte[] data=new byte[480000];
    private static String sha;
    private static File part;
    private static void check(boolean v){if(!v)throw new AssertionError();}
    private static HttpURLConnection response(int status,int start,int end,String range)throws IOException{
        return new HttpURLConnection(new URL("https://example.invalid")){
            public boolean usingProxy(){return false;}
            public void connect(){}
            public void disconnect(){}
            public int getResponseCode(){return status;}
            public String getHeaderField(String name){return "Content-Range".equals(name)?range:null;}
            public long getContentLengthLong(){return data.length-start;}
            public InputStream getInputStream(){return new ByteArrayInputStream(data,start,end-start);}
        };
    }
    private static void fetch(ModelTransfer.Source source)throws Exception{
        ModelTransfer.fetch(source,part,data.length,sha,s->{});
    }
    public static void main(String[] args)throws Exception{
        new Random(70).nextBytes(data);
        sha=new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(data)).toString(16);
        part=File.createTempFile("fixture",".part");
        try{
            try{fetch(from->response(200,0,127000,null));throw new AssertionError();}catch(EOFException expected){}
            check(part.length()==127000);
            try{fetch(from->response(206,127000,data.length,"bytes 0-479999/480000"));throw new AssertionError();}
            catch(ModelTransfer.Invalid expected){}
            check(part.length()==127000);
            fetch(from->{check(from==127000);return response(206,127000,data.length,"bytes 127000-479999/480000");});
            fetch(from->{throw new AssertionError("already complete");});
            check(Arrays.equals(data,Files.readAllBytes(part.toPath())));
            Files.write(part.toPath(),new byte[123]); // server ignores Range
            fetch(from->{check(from==123);return response(200,0,data.length,null);});
            check(Arrays.equals(data,Files.readAllBytes(part.toPath())));
            Files.write(part.toPath(),new byte[123]); // stale partial, valid range, bad digest
            List<Long> requests=new ArrayList<>();
            fetch(from->{requests.add(from);return from==123?response(206,123,data.length,"bytes 123-479999/480000"):
                    response(200,0,data.length,null);});
            check(requests.equals(Arrays.asList(123L,0L)));
            check(Arrays.equals(data,Files.readAllBytes(part.toPath())));
            Files.write(part.toPath(),new byte[0]);
            try{
                ModelTransfer.fetch(from->response(200,0,data.length,null),part,data.length,sha,
                        s->Thread.currentThread().interrupt());
                throw new AssertionError();
            }catch(InterruptedIOException expected){check(Thread.interrupted());}
            check(part.length()>0&&part.length()<data.length);
            System.out.println("Range recovery, integrity, cancellation and completed-file reuse passed");
        }finally{Files.deleteIfExists(part.toPath());}
    }
}
