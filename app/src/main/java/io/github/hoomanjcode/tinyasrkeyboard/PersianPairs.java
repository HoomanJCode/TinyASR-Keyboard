package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Immutable word counts only. Never accepts learned words or stores a user's queries. */
final class PersianPairs {
    static final String ASSET="fa-pairs.gzip";
    private final String table;
    private final int[] offsets;
    // Cache only rows from the bundled table. Unknown input is never stored as a cache key.
    private final Map<Integer,List<String>> decoded=new LinkedHashMap<Integer,List<String>>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Integer,List<String>> row){return size()>64;}
    };
    PersianPairs(InputStream source)throws IOException{
        try(GZIPInputStream in=new GZIPInputStream(source)){
            byte[] data=new byte[1022965];
            new DataInputStream(in).readFully(data);
            if(in.read()!=-1)throw new IOException("Unexpected Persian table size");
            table=new String(data,StandardCharsets.UTF_8);
        }
        offsets=new int[39583];
        int start=0;
        for(int i=0;i<offsets.length;i++){
            offsets[i]=start;
            start=table.indexOf('\n',start)+1;
            if(start<=offsets[i])throw new IOException("Missing Persian table rows");
        }
        if(start!=table.length())throw new IOException("Unexpected Persian table rows");
    }
    static String normalize(String text){
        return Normalizer.normalize(text,Normalizer.Form.NFC)
            .replace('ك','ک').replace('ي','ی').replace('ى','ی');
    }
    private List<String> find(String key){
        int lo=0,hi=offsets.length;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            int start=offsets[mid],tab=table.indexOf('\t',start);
            int cmp=key.compareTo(table.substring(start,tab));
            if(cmp<0)hi=mid;
            else if(cmp>0)lo=mid+1;
            else return decoded.computeIfAbsent(mid, ignored->
                    Collections.unmodifiableList(Arrays.asList(table.substring(tab+1,table.indexOf('\n',tab)).split("\t"))));
        }
        return Collections.emptyList();
    }
    List<String> lookup(String context){
        String[] tokens=normalize(context).trim().split("\\s+");
        int last=tokens.length-1;
        if(last>0){
            List<String> pair=find(tokens[last-1]+" "+tokens[last]);
            if(!pair.isEmpty())return pair;
        }
        return find(tokens[last]);
    }
    static boolean applicable(String layout,String prefix){
        return "fa".equals(layout)&&prefix.matches("(?s).*[آ-ی]$");
    }
    static List<String> remaining(List<String> dictionary,List<String> generated){
        List<String> result=new ArrayList<>();
        for(String word:generated){
            String candidate=normalize(word);
            if(!dictionary.contains(candidate)&&!result.contains(candidate))result.add(candidate);
            if(dictionary.size()+result.size()>=3)break;
        }
        return result;
    }
}
