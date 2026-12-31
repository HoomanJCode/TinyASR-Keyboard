package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.net.Uri;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

import android.text.InputType;
import java.util.regex.Pattern;

/** Transient current item. Keep only the display label, never ClipData, rich spans or a URI. */
final class RecentClip {
    static final long TTL=60000;
    static final String MASK="••••";
    private static final int PREVIEW_LIMIT=32, SCAN_LIMIT=256;
    final long time;
    final String label;
    private final String image;
    final boolean masked, password;
    final ClipHistory.Item saved;
    RecentClip(ClipHistory.Item item){
        time=item.time;label=item.label;image=null;masked=password=false;saved=item;
    }
    private RecentClip(long time,String label,String image,boolean masked,boolean password){
        saved=null;this.time=time;
        this.label=label;
        this.image=image;
        this.masked=masked;
        this.password=password;
    }
    static boolean fresh(long stamp,long now){
        return stamp>0&&stamp<=now&&now-stamp<TTL;
    }
    private static String accepted(ClipDescription description,EditorInfo editor){
        if(editor.contentMimeTypes==null||(editor.inputType&15)!=InputType.TYPE_CLASS_TEXT)return null;
        for(int i=0;i<description.getMimeTypeCount();i++){
            String type=description.getMimeType(i);
            if(type==null||!type.startsWith("image/")||type.contains("*"))continue;
            for(String allowed:editor.contentMimeTypes)
                if(allowed!=null&&ClipDescription.compareMimeTypes(type,allowed))return type;
        }
        return null;
    }
    static String preview(CharSequence value){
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
    private static final Pattern SECRET=Pattern.compile(
            "(?iu)(?:\\b(?:otp|pin|cvv2?|cvc|password|passcode|verification code|one.time code|secret|token)\\b|رمز|کد تأیید|کد تایید|گذرواژه|شماره کارت)");
    private static final Pattern PRIVATE_FIELD=Pattern.compile(
            "(?iu)(?:\\b(?:otp|pin|cvv2?|cvc|passcode|password)\\b|one.?time.?code|verification.?code|card.?number|رمز|کد تأیید|کد تایید|شماره کارت)");
    static boolean maskedField(EditorInfo e){
        if(e==null)return false;
        return KeyboardLogic.password(e.inputType)||privateHint(e.hintText)||privateHint(e.fieldName);
    }
    private static boolean privateHint(CharSequence hint){
        return hint!=null&&hint.length()<=128&&PRIVATE_FIELD.matcher(hint).find();
    }
    private static final Pattern PHONE=Pattern.compile("[+]?(?:[0-9]+[ .-]?)?[(][0-9]+[)][ .-]?[0-9]+(?:[ .-][0-9]+)*|[+]?[0-9]+(?:[ .-][0-9]+)*(?:[,;][0-9]+)*");
    private static final Pattern GROUPED=Pattern.compile("[0-9]{1,4}(?:[ -][0-9]{2,4})+");
    private static final Pattern NUMBER=Pattern.compile("(?:[0-9]+|[0-9]{1,3}(?:[,٬ ][0-9]{3})+)(?:[.٫,][0-9]+)?");
    // Use canonical digits only to classify. Paste the original string, including separators.
    private static String digits(String value){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            out.append(c>='۰'&&c<='۹'||c>='٠'&&c<='٩'?(char)('0'+Character.digit(c,10)):c);
        }
        return out.toString();
    }
    static boolean compatible(String value,int type){
        if(!NumberPad.requested(type))return (type&15)==InputType.TYPE_CLASS_TEXT;
        if(value.length()>64)return false;
        String n=digits(value);
        if((type&15)==InputType.TYPE_CLASS_PHONE)
            return PHONE.matcher(n).matches()||n.matches("[*#][0-9*#]+");
        if((type&15)==InputType.TYPE_CLASS_DATETIME)
            return n.matches("[0-9]{1,4}(?:[/:. -][0-9]{1,4}){1,4}");
        if(n.startsWith("-")||n.startsWith("+")||n.startsWith("−")){
            if((type&InputType.TYPE_NUMBER_FLAG_SIGNED)==0)return false;
            n=n.substring(1);
        }
        if(GROUPED.matcher(n).matches())return true;
        return (type&InputType.TYPE_NUMBER_FLAG_DECIMAL)!=0?NUMBER.matcher(n).matches():
                n.matches("[0-9]+|[0-9]{1,3}(?:[,٬ ][0-9]{3})+");
    }
    static boolean privateValue(String value){
        if(value.length()>2048||SECRET.matcher(value).find())return true;
        String ascii=digits(value);
        int count=0;
        boolean letters=false,symbols=false;
        for(int i=0;i<ascii.length();i++){
            char c=ascii.charAt(i);
            if(Character.isDigit(c))count++;
            else if(Character.isLetter(c))letters=true;
            else if(!Character.isWhitespace(c)&&c!=0x200c&&c!=0x200d)symbols=true;
        }
        // Err on the side of masking PANs, PINs, codes and mixed credential-like tokens.
        if(count>=12||ascii.contains("://")&&ascii.contains("?"))return true;
        if(count>=3&&count<=8&&!ascii.matches("[-+]?[0-9]+[.٫,][0-9]{1,2}"))return true;
        if(letters&&count>=3)return true;
        return letters&&ascii.indexOf(' ')<0&&(count>0||symbols&&value.length()>=8);
    }
    static RecentClip inspect(ClipboardManager manager,EditorInfo editor,long dismissed,ClipHistory collecting){
        ClipDescription desc=manager.getPrimaryClipDescription();
        if(desc==null||desc.getTimestamp()==dismissed||
                !fresh(desc.getTimestamp(),System.currentTimeMillis()))return null;
        long stamp=desc.getTimestamp();
        // In a password field even checking whether a text clip is empty would read its payload.
        if(maskedField(editor))return text(desc)?masked(stamp,null,true):null;
        if((editor.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return null;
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
        CharSequence raw=data.getItemAt(0).getText();
        String label=preview(raw);
        if(label.isEmpty())return null;
        if(raw.length()>2048)return NumberPad.requested(editor.inputType)?null:masked(stamp,null,false);
        String value=raw.toString();
        boolean secret=privateValue(value);
        if(!secret&&collecting!=null)collecting.remember(stamp,value,label);
        if(!compatible(value,editor.inputType))return null;
        return secret?masked(stamp,null,false):new RecentClip(stamp,label,null,false,false);
    }
    boolean paste(ClipboardManager manager,EditorInfo editor,InputConnection connection){
        if(password!=maskedField(editor)||!fresh(time,System.currentTimeMillis()))return false;
        // Use the editor's native paste handler once. Dispatch is not proof of insertion.
        if(image==null){
            ClipDescription desc=manager.getPrimaryClipDescription();
            return desc!=null&&desc.getTimestamp()==time&&text(desc)&&
                connection.performContextMenuAction(android.R.id.paste);
        }
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=time||
                !fresh(time,System.currentTimeMillis()))return false;
        ClipData.Item item=data.getItemAt(0);
        Uri uri=item.getUri();
        if(uri==null||!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())||
                !image.equals(accepted(data.getDescription(),editor)))return false;
        InputContentInfo content=new InputContentInfo(uri,new ClipDescription("",new String[]{image}),null);
        return connection.commitContent(content,InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,null);
    }
}
