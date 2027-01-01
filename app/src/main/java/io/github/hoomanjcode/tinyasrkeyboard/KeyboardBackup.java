package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Portable versioned settings. Only user-selected data ever passes to the document picker. */
final class KeyboardBackup {
    static final int BYTE_LIMIT=65536;
    private static final int WORD_LIMIT=256;
    private static final String FORMAT="tinyasr-keyboard-settings";
    private static final Set<String> FLAGS=new HashSet<>(Arrays.asList(
            "quickSwitch","mirrorVoice","keepSymbols","numberRow","haptic","keyBorders",
            "clipboardActions","liveTyping",NumberPad.SHORTCUT,KeyPreview.ENABLED,ParallelSpeech.PREF,
            TermuxInput.PREFERENCE,ClipHistory.KEY,PersonalWords.LEARN,LanguageSettings.ENABLE,
            LanguageSettings.PREDICT,LanguageSettings.AUTOCORRECT,LanguageSettings.TOUCH,LanguageSettings.TOUCH_ASSIST,LanguageSettings.SPELL_ASSIST,LanguageSettings.WARM));

    static final class Document {
        final Map<String,Object> settings;
        final Map<String,Integer> words; // null means the file omitted this optional table.

        Document(Map<String,Object> settings,Map<String,Integer> words){
            this.settings=Collections.unmodifiableMap(new LinkedHashMap<>(settings));
            this.words=words==null?null:Collections.unmodifiableMap(new LinkedHashMap<>(words));
        }
    }

    private static boolean number(Object value,int minimum,int maximum){
        return value instanceof Integer&&(Integer)value>=minimum&&(Integer)value<=maximum;
    }

    private static boolean uniqueList(String text,Collection<String> allowed,int maximum){
        String[] values=text.split(",",-1);
        return values.length<=maximum&&allowed.containsAll(Arrays.asList(values))
                &&new HashSet<>(Arrays.asList(values)).size()==values.length;
    }

    private static boolean validSetting(String key,Object value,Collection<String> speechCodes){
        if(FLAGS.contains(key))return value instanceof Boolean;
        switch(key){
            case "theme":return number(value,0,3);
            case LanguageSettings.TOUCH_STRICTNESS:return number(value,0,2);
            case "hand":return number(value,0,2);
            case "height":return number(value,40,64);
        }
        if(!(value instanceof String)||((String)value).length()>1024)return false;
        String text=(String)value;
        switch(key){
            case KeyboardDesign.LAYOUT:
                return Arrays.stream(KeyboardDesign.Geometry.values()).anyMatch(x->x.name().equals(text));
            case KeyboardDesign.STYLE:
                return Arrays.stream(KeyboardDesign.Style.values()).anyMatch(x->x.name().equals(text));
            case "typingLayouts":return uniqueList(text,TypingLayouts.all.keySet(),TypingLayouts.all.size());
            case "typingActive":return TypingLayouts.all.containsKey(text);
            case "speechLanguages":return uniqueList(text,speechCodes,speechCodes.size());
            case "voiceLanguage":return speechCodes.contains(text);
            case "pins":
                Set<String> names=new HashSet<>();
                for(Shortcut shortcut:Shortcut.values())names.add(shortcut.name());
                return text.isEmpty()||uniqueList(text,names,4);
            default:return false;
        }
    }

    private static boolean validContext(String key){
        if(key.length()>128)return false;
        String[] values=key.split(" ",-1);
        if(values.length<3||values.length>4||!TypingLayouts.all.containsKey(values[0]))return false;
        boolean trigram="#".equals(values[1]);
        if(trigram!=(values.length==4))return false;
        int begin=trigram||"*".equals(values[1])||"!".equals(values[1])?2:1;
        for(int i=begin;i<values.length;i++){
            String word=values[i];
            if(word.length()<2||word.length()>24||!word.matches("\\p{L}[\\p{L}\\p{M}\\u200c]+")
                    ||RecentClip.privateValue(word))return false;
        }
        return true;
    }

    private static Map<String,Integer> portableRows(Object stored){
        Map<String,Integer> result=new LinkedHashMap<>();
        if(!(stored instanceof String)||((String)stored).length()>BYTE_LIMIT)return result;
        for(String row:((String)stored).split("\n")){
            if(result.size()==WORD_LIMIT)break;
            int space=row.lastIndexOf(' ');
            if(space<=0||row.length()-space>4)continue;
            String context=row.substring(0,space);
            if(!validContext(context))continue;
            try{
                int count=Integer.parseInt(row.substring(space+1));
                if(count>=1&&count<=255)result.put(context,count);
            }catch(NumberFormatException ignored){}
        }
        return result;
    }

    static byte[] encode(SharedPreferences prefs,Collection<String> speechCodes,boolean includeWords)throws Exception{
        Map<String,?> snapshot=prefs.getAll();
        JSONObject settings=new JSONObject();
        for(Map.Entry<String,?> entry:snapshot.entrySet()){
            if(validSetting(entry.getKey(),entry.getValue(),speechCodes))
                settings.put(entry.getKey(),entry.getValue());
        }
        JSONObject data=new JSONObject().put("format",FORMAT).put("version",1).put("settings",settings);
        if(includeWords)data.put("learnedWords",new JSONObject(portableRows(snapshot.get(PersonalWords.DATA))));
        byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>BYTE_LIMIT)throw new IOException("Backup is too large");
        return bytes;
    }

    static Document decode(InputStream input,Collection<String> speechCodes)throws Exception{
        if(input==null)throw new IOException("Backup is unavailable");
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        byte[] buffer=new byte[4096];
        for(int n;(n=input.read(buffer))!=-1;){
            if(raw.size()+n>BYTE_LIMIT)throw new IOException("Backup is too large");
            raw.write(buffer,0,n);
        }
        String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw.toByteArray())).toString();
        JSONTokener parser=new JSONTokener(text);
        Object root=parser.nextValue();
        if(!(root instanceof JSONObject)||parser.nextClean()!=0)throw new IOException("Invalid backup");
        JSONObject data=(JSONObject)root;
        if(!FORMAT.equals(data.opt("format"))||!Integer.valueOf(1).equals(data.opt("version"))
                ||data.length()!=(data.has("learnedWords")?4:3))throw new IOException("Unsupported backup");
        Map<String,Object> settings=new LinkedHashMap<>();
        JSONObject source=data.getJSONObject("settings");
        for(Iterator<String> keys=source.keys();keys.hasNext();){
            String key=keys.next();
            Object value=source.get(key);
            if(!validSetting(key,value,speechCodes))throw new IOException("Unsupported settings value");
            settings.put(key,value);
        }
        Map<String,Integer> words=null;
        if(data.has("learnedWords")){
            JSONObject sourceWords=data.getJSONObject("learnedWords");
            if(sourceWords.length()>WORD_LIMIT)throw new IOException("Too many learned entries");
            words=new LinkedHashMap<>();
            for(Iterator<String> keys=sourceWords.keys();keys.hasNext();){
                String key=keys.next();
                Object count=sourceWords.get(key);
                if(!validContext(key)||!number(count,1,255))throw new IOException("Invalid learned entry");
                words.put(key,(Integer)count);
            }
        }
        return new Document(settings,words);
    }

    static int apply(SharedPreferences prefs,Document backup,boolean useBackupCounts){
        SharedPreferences.Editor editor=prefs.edit();
        for(Map.Entry<String,Object> entry:backup.settings.entrySet()){
            String key=entry.getKey();
            Object value=entry.getValue();
            if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);
            else if(value instanceof Integer)editor.putInt(key,(Integer)value);
            else editor.putString(key,(String)value);
        }
        int skipped=0;
        if(backup.words!=null&&!backup.words.isEmpty()){
            Object existing=prefs.getAll().get(PersonalWords.DATA);
            Map<String,Integer> words=portableRows(existing);
            // A malformed legacy table is preserved verbatim. Import may still restore settings.
            if(existing!=null&&!PersonalWords.serialize(words).equals(existing)){
                editor.apply();
                return backup.words.size();
            }
            for(Map.Entry<String,Integer> entry:backup.words.entrySet()){
                String key=entry.getKey();
                Integer count=words.get(key);
                if(count==null&&words.size()>=WORD_LIMIT){skipped++;continue;}
                words.put(key,count==null||useBackupCounts?entry.getValue():Math.max(count,entry.getValue()));
            }
            editor.putString(PersonalWords.DATA,PersonalWords.serialize(words));
            editor.putLong(PersonalWords.CLEAR,System.nanoTime());
        }
        editor.apply();
        return skipped;
    }

    private KeyboardBackup(){}
}
