package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class LanguageSettings {
    static final String ENABLE="ai.writing", PREDICT="ai.predict", WARM="ai.warm", SELECT="ai.model";
    static final String AUTOCORRECT="ai.wordAutocorrect", TOUCH="ai.touchCorrection";
    static final String TOUCH_STRICTNESS="ai.touchStrictness";
    static final String TOUCH_ASSIST="ai.touchAssist", SPELL_ASSIST="ai.spellAssist";
    static final String FILES_CHANGED="ai.filesChanged";
    final SharedPreferences prefs;
    final LanguageFiles files;
    LanguageSettings(Context context,SharedPreferences prefs){
        this.prefs=prefs;
        files=new LanguageFiles(context.getNoBackupFilesDir());
    }
    LanguageModel selected(){
        String id=prefs.getString(SELECT,"");
        for(LanguageModel model:LanguageModel.values())if(model.name().equals(id))return model;
        if("QWEN".equals(id)){
            // Keep downloaded files intact. Only a previously verified Gemma can take over.
            for(LanguageModel model:LanguageModel.values())if(activate(model))return model;
        }
        return null;
    }
    boolean activate(LanguageModel model){
        if(!ready(model))return false;
        prefs.edit().putString(SELECT,model.name()).apply();
        return true;
    }
    void install(LanguageModel model,Consumer<String> progress,boolean repair)throws Exception{
        if(!repair&&ready(model))return;
        files.install(model,progress,repair);
        checked(model,true);
    }
    void remove(LanguageModel model)throws java.io.IOException{
        synchronized(LanguageFiles.class){
            files.remove(model);
            SharedPreferences.Editor edit=prefs.edit()
                .remove("ai.checked."+model.sha).remove("ai.damaged."+model.sha);
            if(model.name().equals(prefs.getString(SELECT,"")))
                edit.remove(SELECT).putLong(FILES_CHANGED,System.nanoTime());
            edit.apply();
        }
    }
    boolean ready(LanguageModel model){
        if(model==null||!files.present(model))return false;
        long stamp=files.path(model).lastModified();
        return stamp>0&&prefs.getLong("ai.checked."+model.sha,-1)==stamp
                &&prefs.getLong("ai.damaged."+model.sha,-1)!=stamp;
    }
    void checked(LanguageModel model,boolean verified){
        prefs.edit().putLong("ai.checked."+model.sha,verified?files.path(model).lastModified():-1)
            .remove("ai.damaged."+model.sha).apply();
    }
    boolean damaged(LanguageModel model){
        return model!=null&&files.installed(model)&&(!files.present(model)||
            prefs.getLong("ai.damaged."+model.sha,-1)==files.path(model).lastModified());
    }
    boolean checkNeeded(LanguageModel model){
        return model!=null&&files.present(model)&&!ready(model)&&!damaged(model);
    }
    boolean verifyIfNeeded(LanguageModel model,Consumer<String> progress,BooleanSupplier cancelled)throws Exception{
        // A verified model can run while a different model is downloading.
        if(ready(model))return true;
        synchronized(LanguageFiles.class){
            if(ready(model))return true;
            if(!checkNeeded(model)||cancelled.getAsBoolean())return false;
            long stamp=files.path(model).lastModified();
            boolean good=files.verify(model,progress,cancelled);
            if(cancelled.getAsBoolean()||!files.present(model)||files.path(model).lastModified()!=stamp)return false;
            prefs.edit().putLong(good?"ai.checked."+model.sha:"ai.damaged."+model.sha,stamp).apply();
            return good;
        }
    }
    TouchStrictness strictness(){
        try{return TouchStrictness.from(prefs.getInt(TOUCH_STRICTNESS,TouchStrictness.BALANCED.ordinal()));}
        catch(ClassCastException invalid){return TouchStrictness.BALANCED;}
    }

    static boolean verificationKey(String key){
        return key!=null&&(key.startsWith("ai.checked.")||key.startsWith("ai.damaged."));
    }
    boolean enabled(String key){
        if(!prefs.getBoolean(key,false))return false;
        if(TOUCH_ASSIST.equals(key)&&!enabled(TOUCH))return false;
        if(SPELL_ASSIST.equals(key)&&!enabled(AUTOCORRECT))return false;
        if(ENABLE.equals(key)||WARM.equals(key)||TOUCH_ASSIST.equals(key)||SPELL_ASSIST.equals(key))
            return ready(selected());
        return true; // Local predictions and dictionary corrections also work without Gemma.
    }
}
