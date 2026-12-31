package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

public class IndexTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Path file=Paths.get("app/src/main/assets",PersianPairs.ASSET);
        PersianPairs pairs=new PersianPairs(Files.newInputStream(file));
        check(PersianPairs.normalize("مي‌روم كه").equals("می‌روم که"));
        check(PersianPairs.applicable("fa","متن"));
        check(!PersianPairs.applicable("ar","متن"));
        check(!PersianPairs.applicable("fa","متن English"));
        check(pairs.lookup("با توجه").get(0).equals("به"));
        check(PersianPairs.remaining(List.of("که","این"),List.of("كه","نیست","آن")).equals(List.of("نیست")));
        check(Writing.proposal(Writing.Action.CORRECT,"قیمت ۱۲ تومان","قیمت ۱۳ تومان").isEmpty());
        check(Writing.proposal(Writing.Action.CORRECT,"تیتر فارسی","This is a title").isEmpty());
        check(Writing.proposal(Writing.Action.CORRECT,"به مدرسه رفتمم.","به مدرسه رفتم.").equals("به مدرسه رفتم."));
        int rows=0;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(file)),StandardCharsets.UTF_8))){
            String line,last="";
            while((line=r.readLine())!=null){
                List<String> fields=Arrays.asList(line.split("\t"));
                check(fields.size()>=2&&fields.size()<=3);
                String key=fields.get(0);
                check(last.compareTo(key)<0);
                check(pairs.lookup(key).equals(fields.subList(1,fields.size())));
                last=key;
                rows++;
            }
        }
        check(rows==39583);
        System.out.println("Persian dictionary verified · "+rows+" prefixes");
    }
}
