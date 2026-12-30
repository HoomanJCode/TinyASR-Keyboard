package io.github.hoomanjcode.tinyasrkeyboard;
import android.app.Instrumentation;
import android.os.Bundle;
import android.text.*;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import java.io.*;import java.nio.*;import java.util.*;

/** Separate test-only APK, same signing key. Launches a native replay on an Android device. */
public final class ReplayInstrumentation extends Instrumentation {
    private InputStream fixture(String name)throws IOException{
        if(!name.matches("[A-Za-z0-9._-]+")||name.contains(".."))throw new IOException("Invalid test fixture name");
        return new android.os.ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand("cat /data/local/tmp/tinyasr-qa/"+name));
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle out=new Bundle();try{
            ModelStore store=new ModelStore(getTargetContext());ModelStore.Pack pack=null;
            for(ModelStore.Pack p:store.packs)if(p.file.equals("en-fa.tzf.gz"))pack=p;
            if(pack==null)throw new AssertionError("Missing en-fa catalog");
            for(ModelStore.Pack p:new ModelStore.Pack[]{store.vad,pack}){
                try(InputStream src=fixture(p.local());OutputStream dest=new FileOutputStream(store.path(p))){
                    byte[] buf=new byte[65536];int n;while((n=src.read(buf))!=-1)dest.write(buf,0,n);
                }store.verify(p);
            }
            store.choose("fa",pack);
            String en=replay(store,pack,"en","jfk.pcm","country");
            String fa=replay(store,pack,"fa","fa-sample.pcm","این");
            out.putString("result","PASS: "+en+" | "+fa);finish(-1,out);
        }catch(Throwable e){out.putString("result","FAIL: "+e);finish(0,out);}
    }
    private String replay(ModelStore store,ModelStore.Pack pack,String code,String sample,String expected)throws Exception{
        byte[] binary;try(InputStream in=fixture(sample)){binary=ModelStore.readAll(in);}short[] audio=new short[Math.min(binary.length/2,8*16000)];
        ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(audio);
        final Editable editable=new SpannableStringBuilder("existing ");
        final VoiceComposition[] composition=new VoiceComposition[1];final int[] commitCount={0};
        runOnMainSync(()->{
            View target=new View(getTargetContext());BaseInputConnection ic=new BaseInputConnection(target,true){@Override public Editable getEditable(){return editable;}};
            Selection.setSelection(editable,editable.length());
            composition[0]=new VoiceComposition(new VoiceComposition.Editor(){
                public boolean compose(String s){return ic.setComposingText(s,1);}
                public boolean commit(String s){commitCount[0]++;return ic.commitText(s,1);}
                public boolean finish(){return ic.finishComposingText();}
            },false);
        });
        String last="";int first=-1,nEdits=0;StreamingText text=new StreamingText(code);
        try(NativeSpeech nativeSession=new NativeSpeech(store.path(pack).toString(),store.path(store.vad).toString(),code)){
            for(int i=0;i<audio.length;i+=1600){int n=Math.min(1600,audio.length-i);
                text.apply(nativeSession.push(Arrays.copyOfRange(audio,i,i+n),n));String current=text.preview();
                if(!current.equals(last)){if(first<0&&!current.isEmpty())first=i+n;runOnMainSync(()->composition[0].preview(current));last=current;nEdits++;}
            }text.apply(nativeSession.finish());
        }
        runOnMainSync(()->composition[0].finish(text.finalText()));
        if(first<=0||first>=audio.length||nEdits<2||!text.finalText().toLowerCase(Locale.ROOT).contains(expected)||!editable.toString().equals("existing "+text.finalText())||commitCount[0]!=1)throw new AssertionError(code+" replay/editor failed: "+first+"/"+nEdits+"/"+commitCount[0]);
        return code+" first="+first/16000.+"s edits="+nEdits+" commits="+commitCount[0];
    }
}
