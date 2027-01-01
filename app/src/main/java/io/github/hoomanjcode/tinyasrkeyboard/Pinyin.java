package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.util.*;

/** Single-syllable conversion. Only replace the exact Latin suffix visible in the editor. */
final class Pinyin {
    static final String ID="zh-Hans";
    private final Map<String,String> index=new HashMap<>();
    Pinyin(InputStream stream)throws IOException{
        try(BufferedReader rows=new BufferedReader(new InputStreamReader(stream,"UTF-8"))){
            for(String line;(line=rows.readLine())!=null;){
                int tab=line.indexOf('\t');
                if(tab>0)index.put(line.substring(0,tab),line.substring(tab+1));
            }
        }
    }
    String chars(String syllable){return index.getOrDefault(syllable,"");}
    static String syllable(LanguageEditor field){
        if(field.start!=field.end||(!field.after.isEmpty()&&latin(field.after.charAt(0))))return "";
        int end=field.before.length(),i=end;
        while(i>0&&latin(field.before.charAt(i-1)))i--;
        return end-i<=6?field.before.substring(i):"";
    }
    private static boolean latin(char c){return c>='a'&&c<='z';}
}
