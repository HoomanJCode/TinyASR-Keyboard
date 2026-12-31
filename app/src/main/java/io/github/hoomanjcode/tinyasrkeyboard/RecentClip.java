package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.net.Uri;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

/** One transient label. Never retain ClipData, rich spans, URIs or a clipboard history. */
final class RecentClip {
    static final long TTL=60000;
    final long time;
    final String label;
    private final String image;
    private RecentClip(long time,String label,String image){
        this.time=time;
        this.label=label;
        this.image=image;
    }
    static boolean fresh(long stamp,long now){
        return stamp>0&&stamp<=now&&now-stamp<TTL;
    }
    private static String accepted(ClipDescription description,EditorInfo editor){
        if(editor.contentMimeTypes==null)return null;
        for(int i=0;i<description.getMimeTypeCount();i++){
            String type=description.getMimeType(i);
            if(type==null||!type.startsWith("image/")||type.contains("*"))continue;
            for(String allowed:editor.contentMimeTypes)
                if(allowed!=null&&ClipDescription.compareMimeTypes(type,allowed))return type;
        }
        return null;
    }
    private static String preview(CharSequence value){
        // Keep only short natural-language snippets. Hide digits, single tokens,
        // URLs, bidi controls and anything beyond the bounded inspection window.
        if(value==null||value.length()>256)return "Paste text";
        StringBuilder snippet=new StringBuilder();
        boolean space=false,separated=false;
        for(int i=0;i<value.length();){
            int cp=Character.codePointAt(value,i);
            i+=Character.charCount(cp);
            if(Character.isWhitespace(cp)){space=snippet.length()>0;continue;}
            if(!Character.isLetter(cp))return "Paste text";
            if(space&&snippet.length()<32){snippet.append(' ');separated=true;}
            space=false;
            if(snippet.length()<32)snippet.appendCodePoint(cp);
        }
        if(!separated)return "Paste text";
        return snippet.toString().trim()+(value.length()>32?"…":"");
    }
    static RecentClip inspect(ClipboardManager manager,EditorInfo editor,long dismissed){
        ClipDescription desc=manager.getPrimaryClipDescription();
        if(desc==null||desc.getTimestamp()==dismissed||
                !fresh(desc.getTimestamp(),System.currentTimeMillis()))return null;
        long stamp=desc.getTimestamp();
        boolean privateClip=desc.getExtras()!=null&&desc.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE);
        if(desc.hasMimeType("image/*")){
            String type=accepted(desc,editor);
            return type==null?null:new RecentClip(stamp,privateClip?"Paste":"Paste image",type);
        }
        if(!desc.hasMimeType("text/plain")&&!desc.hasMimeType("text/html"))return null;
        if(privateClip||NumberPad.requested(editor.inputType))return new RecentClip(stamp,"Paste",null);
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=stamp)return null;
        CharSequence value=data.getItemAt(0).getText();
        if(value==null||value.length()==0)return null;
        return new RecentClip(stamp,preview(value),null);
    }
    boolean paste(ClipboardManager manager,EditorInfo editor,InputConnection connection){
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=time||
                !fresh(time,System.currentTimeMillis()))return false;
        ClipData.Item item=data.getItemAt(0);
        if(image==null){
            CharSequence value=item.getText();
            return value!=null&&value.length()>0&&connection.commitText(value.toString(),1);
        }
        Uri uri=item.getUri();
        if(uri==null||!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())||
                !image.equals(accepted(data.getDescription(),editor)))return false;
        InputContentInfo content=new InputContentInfo(uri,new ClipDescription("",new String[]{image}),null);
        return connection.commitContent(content,InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,null);
    }
}
