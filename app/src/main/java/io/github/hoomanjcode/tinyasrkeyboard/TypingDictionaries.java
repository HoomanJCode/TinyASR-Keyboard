package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Pinned source and local readiness for each selectable typing dictionary. */
final class TypingDictionaries {
    static final String CHANGED="typingDictionariesChanged";
    private static final String LIBRE_REVISION="79195b017e6d70151337856c59e7d13d311d6630";
    private static final String BUNDLED_REVISION="4631e358d430ce85ce6e361b8b25b39c95ddf16e";
    private static final String RAW="https://raw.githubusercontent.com/";
    private static final String GITHUB="https://github.com/";
    private static final String APP_REPO="HoomanJCode/TinyASR-Keyboard/";
    private static final String LIBRE_REPO="LibreOffice/dictionaries/";
    private static final String ASSETS="app/src/main/assets/";
    private static final Map<String,Pack> catalog=new LinkedHashMap<>();
    private static final Map<AssetManager,Map<String,Boolean>> checkedAssets=new WeakHashMap<>();

    enum Format{
        RANKED(".gz"),PINYIN(".tsv"),HEADWORDS(".dic");
        final String suffix;
        Format(String suffix){this.suffix=suffix;}
    }

    static {
        bundled(Pinyin.ID,Format.PINYIN,"pinyin.tsv",65112L,
                "fce6c443fb9cdf7128dc2d48bcb9e984f39cb2255666dd3cef3d8e042e34c0b1");
        bundled("ar",Format.RANKED,"typing/ar.gz",37253L,
                "bf8d5a5621be8430786e68836c4dff6c4ac02945e5923c0a274f43594f491648");
        bundled("ca",Format.RANKED,"typing/ca.gz",35984L,
                "daa622f9716fb9a7ac90d4a0f81656665cc573257749769d8095f19d94bddd5d");
        bundled("cs",Format.RANKED,"typing/cs.gz",36339L,
                "880fa18a23fd0161ed88592b2c07fb877528a05c26304544266f6bd4b3c21b9e");
        bundled("da",Format.RANKED,"typing/da.gz",35336L,
                "9ef9515dc5c4313761c164d8176aeabc803a5fde8e1a15f776cb1d3e28d8e89f");
        bundled("de",Format.RANKED,"typing/de.gz",36687L,
                "a2408cdaa2aa27ab440fb4f354d636da724fb67ffaeb33dce58eaf09ed3dbee1");
        bundled("el",Format.RANKED,"typing/el.gz",41922L,
                "cf41ea130955ce81d8876c3b0cf97a922c6fa2b3d084f88d099b1b05c196a88c");
        bundled("en",Format.RANKED,"typing/en.gz",80020L,
                "2f98058232b14bd4de1fdbd9a5933ff210403f1cbb952897d083fe502fa1c9a7");
        bundled("es",Format.RANKED,"typing/es.gz",35636L,
                "ee6bfd9d19a82e8b7d7b45cf6bb1f262b26d5ab5c2266175b72412aa032c9892");
        bundled("fa",Format.RANKED,"typing/fa.gz",82438L,
                "5a75ce3dafc3d4f2f78012df12820e3477e200b21f51d02db866f30a60dec6ce");
        bundled("fi",Format.RANKED,"typing/fi.gz",34762L,
                "a0e2d152bc90a983427ef3e284aef647a690460e77cfb17f7a0ca4a35343b84e");
        bundled("fil",Format.RANKED,"typing/fil.gz",36975L,
                "b0d46f8fa13bbe04cf27c9ad9c62391324795252169ee07ebc2a4ef74a5b8872");
        bundled("fr",Format.RANKED,"typing/fr.gz",35750L,
                "f190a252996e4be17e953dccb81facf008bb45166829c72765197fd81e28efb3");
        bundled("he",Format.RANKED,"typing/he.gz",34949L,
                "603df9f76052036d2ae4aa278931756ea518cfccad84fbea97cfe8893d885cf6");
        bundled("hu",Format.RANKED,"typing/hu.gz",37166L,
                "48864b78917102eb1b4b74d8ce0197245107e29b4fab1504e48a06f3da6b0415");
        bundled("id",Format.RANKED,"typing/id.gz",37042L,
                "73fb801979cd2b9922f52fbdd2e0356f92df6b5a873b76daa4510e7ce3b7326a");
        bundled("it",Format.RANKED,"typing/it.gz",35148L,
                "944f4d5070321ef78d4d9c49d635864b5389d9ed10f33a599151e75da0ab6ad2");
        bundled("ms",Format.RANKED,"typing/ms.gz",36578L,
                "93426ab67c08c3f638786f0d54fe963e86b13d532d34921586edc82880b00ca8");
        bundled("nl",Format.RANKED,"typing/nl.gz",37070L,
                "6314b76f5bf157885ae636ba0b676991b518d7f40cc6e34e9b311c31025db574");
        bundled("no",Format.RANKED,"typing/no.gz",35285L,
                "6857431840741ea11c6d86259d1650b8d3f82424d4648b3a494f5aa60d763668");
        bundled("pl",Format.RANKED,"typing/pl.gz",35863L,
                "188a7c8133744806d216d3e568f900af65b294860aad16d680de3165dcdddfab");
        bundled("pt",Format.RANKED,"typing/pt.gz",35923L,
                "d087e4a46a70539ee24a71550b857feb735370193ec8e28b35464acac6f25cd7");
        bundled("ro",Format.RANKED,"typing/ro.gz",34858L,
                "39661d9d1dec990691741d625cb00996363c33d23b3468d6289576fa712bcb27");
        bundled("ru",Format.RANKED,"typing/ru.gz",39593L,
                "2687d72228523a548b602eca49bd1f69c654805de1e8b807a76a2a624d34f5a5");
        bundled("sv",Format.RANKED,"typing/sv.gz",35437L,
                "a6cf9b4d8d60c1453381128a478c21ad55c272b8827be387b8058fe7c395dedc");
        bundled("tr",Format.RANKED,"typing/tr.gz",35546L,
                "ab96027cccd0c5fdbb37ec8da6d9119f4102cc9c7d520202535e5c2d16340b39");
        bundled("uk",Format.RANKED,"typing/uk.gz",40158L,
                "055354c07366653c12c80b7a30577f97b994dc15d945698a9c7b48d7dce486ad");
        headwords("af","af_ZA",1214886L,
                "8d806f90146059ea18b49c2352d188bd27dcc571a06815794facaa176aa5a5de","LGPL 2.1");
        headwords("hr","hr_HR",731819L,
                "9c517653968a69389ee240b658b12c9db3ea00ce5415086ab76ade5a725e469d","MPL 1.1");
    }

    static final class Pack {
        final String id,label,revision,source,notice,license,sha,asset;
        final Format format;
        final long bytes;

        private Pack(String id,Format format,String revision,String asset,long bytes,String sha,
                     String source,String notice,String license){
            this.id=id;this.label=TypingLayouts.by(id).label.split(" · ",2)[0];
            this.format=format;this.revision=revision;this.asset=asset;this.bytes=bytes;this.sha=sha;
            this.source=source;this.notice=notice;this.license=license;
        }

        String kind(){
            if(format==Format.PINYIN)return "Pinyin character index";
            return format==Format.RANKED?"Ranked word list":"Dictionary headwords";
        }
    }

    private static void bundled(String id,Format format,String asset,long bytes,String sha){
        String notice=format==Format.PINYIN?"Unicode-LICENSE.txt":"Typing-NOTICE.txt";
        String license=format==Format.PINYIN?"Unicode License v3":"CC BY-SA 4.0";
        catalog.put(id,new Pack(id,format,BUNDLED_REVISION,asset,bytes,sha,
                RAW+APP_REPO+BUNDLED_REVISION+"/"+ASSETS+asset,
                GITHUB+APP_REPO+"blob/"+BUNDLED_REVISION+"/"+ASSETS+notice,license));
    }

    private static void headwords(String id,String code,long bytes,String sha,String license){
        String directory=code+"/";
        catalog.put(id,new Pack(id,Format.HEADWORDS,LIBRE_REVISION,null,bytes,sha,
                RAW+LIBRE_REPO+LIBRE_REVISION+"/"+directory+code+".dic",
                GITHUB+LIBRE_REPO+"blob/"+LIBRE_REVISION+"/"+directory+"README_"+code+".txt",license));
    }

    static Pack forLayout(String id){
        TypingLayouts layout=TypingLayouts.all.get(id);
        return layout==null?null:catalog.get(layout.wordList());
    }

    static List<Pack> packs(){return new ArrayList<>(catalog.values());}

    private final File root;
    private final SharedPreferences prefs;
    private final AssetManager assets;

    TypingDictionaries(Context context,SharedPreferences prefs){
        this(new File(context.getNoBackupFilesDir(),"typing-dicts"),prefs,context.getAssets());
    }

    TypingDictionaries(File root,SharedPreferences prefs,AssetManager assets){
        this.root=root;this.prefs=prefs;this.assets=assets;
    }

    File installed(Pack pack){return new File(root,pack.id+"-"+pack.sha.substring(0,12)+pack.format.suffix);}
    File partial(Pack pack){return new File(root,installed(pack).getName()+".part");}
    private String verifiedKey(Pack pack){return "dictionaryVerified."+pack.sha;}

    private Boolean checkedAsset(Pack pack){
        synchronized(checkedAssets){
            Map<String,Boolean> checks=checkedAssets.get(assets);
            return checks==null?null:checks.get(pack.sha);
        }
    }

    private boolean verifiedAsset(Pack pack)throws Exception{
        if(assets==null||pack.asset==null)return false;
        Boolean checked=checkedAsset(pack);
        if(checked!=null)return checked;
        boolean valid=false;
        try(InputStream input=assets.open(pack.asset)){
            valid=ModelTransfer.verified(input,pack.bytes,pack.sha,unused->{});
        }catch(IOException unavailable){
            ModelTransfer.check();
        }
        synchronized(checkedAssets){
            checkedAssets.computeIfAbsent(assets,unused->new HashMap<>()).put(pack.sha,valid);
        }
        return valid;
    }

    private boolean installedReady(Pack pack){
        File file=installed(pack);
        return file.isFile()&&file.length()==pack.bytes&&file.lastModified()>0&&
                prefs.getLong(verifiedKey(pack),-1)==file.lastModified();
    }

    boolean ready(Pack pack){return installedReady(pack)||Boolean.TRUE.equals(checkedAsset(pack));}

    String state(Pack pack){
        if(ready(pack))return "Ready offline";
        if(partial(pack).length()>0)return "Partial download saved";
        if(installed(pack).exists())return "File needs verification";
        if(pack.asset!=null&&assets!=null&&checkedAsset(pack)==null)return "Bundled · checks before use";
        return "Available to download";
    }

    private boolean verifiedFile(Pack pack,Consumer<String> progress)throws Exception{
        File file=installed(pack);
        if(!file.isFile()||file.length()!=pack.bytes)return false;
        long stamp=file.lastModified();
        boolean valid=ModelTransfer.verified(file,pack.bytes,pack.sha,progress)
                &&stamp==file.lastModified()&&stamp>0;
        if(valid){
            if(!installedReady(pack))prefs.edit().putLong(verifiedKey(pack),stamp).apply();
        }else if(prefs.contains(verifiedKey(pack))){
            prefs.edit().remove(verifiedKey(pack)).putLong(CHANGED,System.nanoTime()).apply();
        }
        return valid;
    }

    private List<Pack> additions(List<String> requested,List<String> existing)throws ModelTransfer.Invalid{
        LinkedHashSet<Pack> required=new LinkedHashSet<>();
        for(String id:requested){
            if(existing.contains(id))continue;
            Pack pack=forLayout(id);
            if(pack==null)throw new ModelTransfer.Invalid("A verified dictionary is unavailable for "+id);
            required.add(pack);
        }
        return new ArrayList<>(required);
    }

    List<Pack> needed(List<String> requested,List<String> existing)throws ModelTransfer.Invalid{
        List<Pack> missing=additions(requested,existing);
        missing.removeIf(this::ready);
        return missing;
    }

    List<Pack> verifyNeeded(List<String> requested,List<String> existing)throws Exception{
        List<Pack> missing=new ArrayList<>();
        for(Pack pack:additions(requested,existing)){
            ModelTransfer.check();
            if(!verifiedAsset(pack)&&!verifiedFile(pack,unused->{}))missing.add(pack);
        }
        return missing;
    }

    void install(Pack pack,ModelTransfer.Source source,Consumer<String> progress)throws Exception {
        if(verifiedAsset(pack)||verifiedFile(pack,progress))return;
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Dictionary storage unavailable");
        ModelTransfer.fetch(source,partial(pack),pack.bytes,pack.sha,progress);
        try(FileInputStream in=new FileInputStream(partial(pack))){
            if(pack.format==Format.PINYIN)new Pinyin(in);
            else parseWordList(pack,pack.id,in);
        }
        ModelTransfer.check();
        File file=installed(pack);
        Files.move(partial(pack).toPath(),file.toPath(),
                StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        prefs.edit().putLong(verifiedKey(pack),file.lastModified()).putLong(CHANGED,System.nanoTime()).apply();
    }

    private InputStream localStream(Pack pack)throws Exception{
        if(verifiedAsset(pack))return assets.open(pack.asset);
        return verifiedFile(pack,unused->{})?new FileInputStream(installed(pack)):null;
    }

    private static TypingLexicon parseWordList(Pack pack,String layout,InputStream source)throws IOException{
        return pack.format==Format.HEADWORDS?TypingLexicon.hunspell(layout,source):new TypingLexicon(layout,source);
    }

    TypingLexicon open(Pack pack)throws Exception{return open(pack,pack.id);}

    TypingLexicon open(Pack pack,String layout)throws Exception{
        if(pack.format==Format.PINYIN)return null;
        try(InputStream input=localStream(pack)){
            return input==null?null:parseWordList(pack,layout,input);
        }
    }

    Pinyin openPinyin(Pack pack)throws Exception{
        if(pack.format!=Format.PINYIN)return null;
        try(InputStream input=localStream(pack)){
            return input==null?null:new Pinyin(input);
        }
    }
}
