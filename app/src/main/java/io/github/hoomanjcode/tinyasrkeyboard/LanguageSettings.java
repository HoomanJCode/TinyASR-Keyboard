package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.content.SharedPreferences;

final class LanguageSettings {
    static final String ENABLE="ai.writing", PREDICT="ai.predict", WARM="ai.warm", SELECT="ai.model";
    static final String PAIRS="ai.persianPairs";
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
        prefs.edit().putLong("ai.checked."+model.sha,verified?files.path(model).lastModified():-1).apply();
    }
    boolean enabled(String key){return prefs.getBoolean(key,false);}
}
