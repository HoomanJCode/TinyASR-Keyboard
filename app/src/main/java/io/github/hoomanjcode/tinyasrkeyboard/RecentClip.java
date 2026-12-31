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
    static final String MASK="••••";
    private static final int PREVIEW_LIMIT=32, SCAN_LIMIT=256;
    final long time;
    final String label;
    private final String image;
    final boolean masked, password;
    private RecentClip(long time,String label,String image,boolean masked,boolean password){
        this.time=time;
        this.label=label;
        this.image=image;
        this.masked=masked;
        this.password=password;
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
        if(value==null)return "";
        StringBuilder snippet=new StringBuilder();
        int offset=0,count=0;
        boolean space=false,hasGlyph=false;
        while(offset<value.length()&&offset<SCAN_LIMIT){
            int cp=Character.codePointAt(value,offset);
            if(Character.isWhitespace(cp)||Character.isSpaceChar(cp)){
                space=snippet.length()>0;
            }else if(visibleCharacter(cp)){
                if(count+(space?2:1)>PREVIEW_LIMIT)break;
                if(space){snippet.append(' ');count++;}
                snippet.appendCodePoint(cp);
                hasGlyph|=Character.getType(cp)!=Character.FORMAT;
                count++;
                space=false;
            }
            offset+=Character.charCount(cp);
        }
        if(!hasGlyph)return "";
        if(offset<value.length())snippet.append('…');
        return snippet.toString();
    }
    private static boolean visibleCharacter(int code){
        int kind=Character.getType(code);
        return !Character.isISOControl(code)&&kind!=Character.SURROGATE&&
            (kind!=Character.FORMAT||code==0x200c||code==0x200d);
    }
    private static boolean text(ClipDescription description){
        return description.hasMimeType("text/plain")||description.hasMimeType("text/html");
    }
    private static boolean sensitive(ClipDescription description){
        return description.getExtras()!=null&&description.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE);
    }
    private static RecentClip masked(long stamp,String image,boolean password){
        return new RecentClip(stamp,MASK,image,true,password);
    }
    static RecentClip inspect(ClipboardManager manager,EditorInfo editor,long dismissed){
        ClipDescription desc=manager.getPrimaryClipDescription();
        if(desc==null||desc.getTimestamp()==dismissed||
                !fresh(desc.getTimestamp(),System.currentTimeMillis()))return null;
        long stamp=desc.getTimestamp();
        // In a password field even checking whether a text clip is empty would read its payload.
        if(KeyboardLogic.password(editor.inputType))return text(desc)?masked(stamp,null,true):null;
        if(desc.hasMimeType("image/*")){
            String type=accepted(desc,editor);
            if(type==null)return null;
            return sensitive(desc)?masked(stamp,type,false):new RecentClip(stamp,"Paste image",type,false,false);
        }
        if(!text(desc))return null;
        if(sensitive(desc))return masked(stamp,null,false);
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=stamp)return null;
        if(!text(data.getDescription()))return null;
        if(sensitive(data.getDescription()))return masked(stamp,null,false);
        String label=preview(data.getItemAt(0).getText());
        return label.isEmpty()?null:new RecentClip(stamp,label,null,false,false);
    }
    boolean paste(ClipboardManager manager,EditorInfo editor,InputConnection connection){
        if(password!=KeyboardLogic.password(editor.inputType)||!fresh(time,System.currentTimeMillis()))return false;
        if(password){
            ClipDescription desc=manager.getPrimaryClipDescription();
            return desc!=null&&desc.getTimestamp()==time&&text(desc)&&
                connection.performContextMenuAction(android.R.id.paste);
        }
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
