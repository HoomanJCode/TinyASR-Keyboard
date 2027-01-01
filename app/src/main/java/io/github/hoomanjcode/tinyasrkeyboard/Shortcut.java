package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.*;

/** Display order doubles as the default pin order. Persist stable names, never translated labels. */
enum Shortcut {
    EMOJI("Emoji","emoji"), PASTE("Clipboard","clipboard"), EDIT("Text editing","edit"), SETTINGS("Settings","settings"),
    THEME("Theme","theme"), HAND("One-handed","hand"), RESIZE("Resize","resize"), LANGUAGE("Next language","globe"),
    VOICE("Voice pad","wave"), LAYOUTS("Layouts","layouts"), SPEECH("Speech","mic"), SYSTEM("System","switch"), AUDIO("Transcribe audio file","audioFile");

    final String label,icon;
    Shortcut(String label,String icon){this.label=label;this.icon=icon;}

    static List<Shortcut> pins(String saved){
        Set<Shortcut> unique=new LinkedHashSet<>();
        for(String key:saved.split(",")){
            try{unique.add(valueOf(key));}catch(IllegalArgumentException ignored){}
        }
        Collections.addAll(unique,values());
        return new ArrayList<>(unique).subList(0,4);
    }
    static String replace(String saved,int slot,Shortcut tool){
        List<Shortcut> list=pins(saved);
        int current=list.indexOf(tool);
        if(current>=0)Collections.swap(list,current,slot);
        else list.set(slot,tool);
        StringJoiner joined=new StringJoiner(",");
        for(Shortcut item:list)joined.add(item.name());
        return joined.toString();
    }
}
