package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class LanguageSettings {
    static final String ENABLE="ai.writing", PREDICT="ai.predict", WARM="ai.warm", SELECT="ai.model";
    static final String PAIRS="ai.persianPairs";
    static final String AUTOCORRECT="ai.wordAutocorrect", TOUCH="ai.touchCorrection";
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
        return null;
    }
    boolean ready(LanguageModel model){
        return model!=null&&files.present(model)&&
            prefs.getLong("ai.checked."+model.sha,-1)==files.path(model).lastModified();
    }
    void checked(LanguageModel model,boolean verified){
        prefs.edit().putLong("ai.checked."+model.sha,verified?files.path(model).lastModified():-1)
            .remove("ai.damaged."+model.sha).apply();
    }
    boolean damaged(LanguageModel model){
        return model!=null&&files.any(model)&&(!files.present(model)||
            prefs.getLong("ai.damaged."+model.sha,-1)==files.path(model).lastModified());
    }
    boolean checkNeeded(LanguageModel model){
        return model!=null&&files.present(model)&&!ready(model)&&!damaged(model);
    }
    boolean verifyIfNeeded(LanguageModel model,Consumer<String> progress,BooleanSupplier cancelled)throws Exception{
        if(ready(model))return true;
        if(!checkNeeded(model)||cancelled.getAsBoolean())return false;
        long stamp=files.path(model).lastModified();
        boolean good=files.verify(model,progress,cancelled);
        if(cancelled.getAsBoolean()||!files.present(model)||files.path(model).lastModified()!=stamp)return false;
        prefs.edit().putLong(good?"ai.checked."+model.sha:"ai.damaged."+model.sha,stamp).apply();
        return good;
    }
    void invalidate(LanguageModel model){
        prefs.edit().putLong("ai.checked."+model.sha,-1)
            .putLong(FILES_CHANGED,System.nanoTime()).apply();
    }
    boolean enabled(String key){return prefs.getBoolean(key,false);}
}
