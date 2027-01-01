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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** Transient current item. Holds display text and bounded parts, never ClipData, spans or a URI. */
final class RecentClip {
    static final long TTL=60000;
    static final String MASK="••••";
    private static final int PREVIEW_LIMIT=32, SCAN_LIMIT=256, TERMINAL_LIMIT=16384;
    final long time;
    final String label;
    private final String image;
    final boolean masked,password,whole,terminal;
    private final byte[] textFingerprint;
    final List<ClipboardParts.Part> parts;
    final ClipHistory.Item saved;
    RecentClip(ClipHistory.Item item){
        time=item.time;label=item.label;image=null;masked=password=false;saved=item;
        whole=true;terminal=false;textFingerprint=null;parts=Collections.emptyList();
    }
    private RecentClip(long time,String label,String image,boolean masked,boolean password){
        this(time,label,image,masked,password,true,Collections.emptyList(),false,null);
    }
    private RecentClip(long time,String label,String image,boolean masked,boolean password,boolean whole,
                       List<ClipboardParts.Part> parts){
        this(time,label,image,masked,password,whole,parts,false,null);
    }
    private RecentClip(long time,String label,String image,boolean masked,boolean password,boolean whole,
                       List<ClipboardParts.Part> parts,boolean terminal,byte[] fingerprint){
        saved=null;this.time=time;
        this.whole=whole;this.parts=Collections.unmodifiableList(new ArrayList<>(parts));
        this.terminal=terminal;this.textFingerprint=fingerprint;
        this.label=label;
        this.image=image;
        this.masked=masked;
        this.password=password;
    }
    boolean isImage(){return image!=null;}
    Uri thumbnailUri(ClipboardManager manager,EditorInfo editor){
        if(!isImage()||masked||maskedField(editor)||
                (editor.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0||
                !fresh(time,System.currentTimeMillis()))return null;
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1)return null;
        ClipDescription desc=data.getDescription();
        if(desc.getTimestamp()!=time||sensitive(desc)||!image.equals(accepted(desc,editor)))return null;
        Uri uri=data.getItemAt(0).getUri();
        return uri!=null&&ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())?uri:null;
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
            if(c==' '||c==' ')out.append(' ');
            else out.append(c>='۰'&&c<='۹'||c>='٠'&&c<='٩'?(char)('0'+Character.digit(c,10)):c);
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
        if(desc==null)return null;
        long stamp=desc.getTimestamp();
        long now=System.currentTimeMillis();
        boolean preview=stamp!=dismissed&&fresh(stamp,now);
        if(collecting!=null&&!collecting.canImport(stamp,now))collecting=null;
        if(!preview&&(collecting==null||!ClipHistory.fresh(stamp,now)))return null;
        // In a password field even checking whether a text clip is empty would read its payload.
        if(maskedField(editor))return preview&&text(desc)?masked(stamp,null,true):null;
        if((editor.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return null;
        if(desc.hasMimeType("image/*")){
            String type=accepted(desc,editor);
            if(!preview||type==null)return null;
            return sensitive(desc)?masked(stamp,type,false):new RecentClip(stamp,"Paste image",type,false,false);
        }
        if(!text(desc))return null;
        if(sensitive(desc))return preview?masked(stamp,null,false):null;
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=stamp)return null;
        if(!text(data.getDescription()))return null;
        if(sensitive(data.getDescription()))return preview?masked(stamp,null,false):null;
        CharSequence raw=data.getItemAt(0).getText();
        String label=preview(raw);
        if(label.isEmpty())return null;
        if(raw.length()>ClipboardParts.LIMIT)
            return !preview||(editor.inputType&InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT?null:
                    new RecentClip(stamp,label,null,false,false);
        if(!preview&&raw.length()>256)return null;
        String value=raw.toString();
        if(collecting!=null)collecting.remember(stamp,value,label);
        if(!preview)return null;
        List<ClipboardParts.Part> eligible=ClipboardParts.extract(value,part->partText(part,editor.inputType)!=null);
        boolean whole=compatible(value,editor.inputType);
        if(!whole&&eligible.isEmpty())return null;
        return new RecentClip(stamp,label,null,false,false,whole,eligible,
                false,!whole?null:fingerprint(value));
    }
    static RecentClip inspectTerminal(ClipboardManager manager,EditorInfo editor,long dismissed){
        if(!TermuxInput.eligible(editor))return null;
        ClipDescription desc=manager.getPrimaryClipDescription();
        if(desc==null||desc.getTimestamp()==dismissed||!fresh(desc.getTimestamp(),System.currentTimeMillis())
                ||!text(desc)||sensitive(desc))return null;
        String value=terminalText(manager,desc.getTimestamp());
        if(value==null)return null;
        String label=preview(value);
        if(label.isEmpty())return null;
        return new RecentClip(desc.getTimestamp(),label,null,false,false,true,Collections.emptyList(),
                true,fingerprint(value));
    }

    private static String terminalText(ClipboardManager manager,long stamp){
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=stamp||
                !text(data.getDescription())||sensitive(data.getDescription()))return null;
        CharSequence chars=data.getItemAt(0).getText();
        if(chars==null||chars.length()==0||chars.length()>TERMINAL_LIMIT)return null;
        String value=chars.toString();
        // A terminal can interpret Enter, escape and other controls as input actions.
        return value.codePoints().allMatch(cp->visibleCharacter(cp)&&cp!=0x2028&&cp!=0x2029)
                ?value:null;
    }

    private static byte[] fingerprint(String value){
        try{
            return java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }

    static String partText(ClipboardParts.Part part,int type){
        int category=type&InputType.TYPE_MASK_CLASS;
        if(category==InputType.TYPE_CLASS_TEXT){
            int variation=type&InputType.TYPE_MASK_VARIATION;
            if((variation==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                    ||variation==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)&&part.kind!=ClipboardParts.Kind.EMAIL)return null;
            if(variation==InputType.TYPE_TEXT_VARIATION_URI&&part.kind!=ClipboardParts.Kind.URL)return null;
            return part.value;
        }
        if(category==InputType.TYPE_CLASS_PHONE)
            return part.kind==ClipboardParts.Kind.PHONE&&compatible(part.value,type)?part.value:null;
        if(category!=InputType.TYPE_CLASS_NUMBER)return null;
        if(part.kind==ClipboardParts.Kind.CODE)return ClipboardParts.decimalDigits(part.value);
        return part.kind==ClipboardParts.Kind.NUMBER&&compatible(part.value,type)?part.value:null;
    }

    boolean pastePart(ClipboardManager manager,EditorInfo editor,InputConnection connection,ClipboardParts.Part part){
        String insertion=partText(part,editor.inputType);
        if(!parts.contains(part)||insertion==null||maskedField(editor)||(editor.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0
                ||!fresh(time,System.currentTimeMillis()))return false;
        ClipDescription desc=manager.getPrimaryClipDescription();
        if(desc==null||desc.getTimestamp()!=time||!text(desc)||sensitive(desc))return false;
        ClipData data=manager.getPrimaryClip();
        if(data==null||data.getItemCount()!=1||data.getDescription().getTimestamp()!=time||
                !text(data.getDescription())||sensitive(data.getDescription()))return false;
        CharSequence raw=data.getItemAt(0).getText();
        if(raw==null||raw.length()>ClipboardParts.LIMIT)return false;
        for(ClipboardParts.Part current:ClipboardParts.extract(raw.toString(),candidate->partText(candidate,editor.inputType)!=null)){
            if(part.kind==current.kind&&part.from==current.from&&part.to==current.to&&part.value.equals(current.value))
                return connection.commitText(insertion,1);
        }
        return false;
    }
    boolean paste(ClipboardManager manager,EditorInfo editor,InputConnection connection){
        if(!whole||!fresh(time,System.currentTimeMillis()))return false;
        if(terminal){
            if(!TermuxInput.eligible(editor))return false;
            ClipDescription desc=manager.getPrimaryClipDescription();
            if(desc==null||desc.getTimestamp()!=time||!text(desc)||sensitive(desc))return false;
            String value=terminalText(manager,time);
            return value!=null&&java.security.MessageDigest.isEqual(textFingerprint,fingerprint(value))
                    &&connection.commitText(value,1);
        }
        if(TermuxInput.terminal(editor)||password!=maskedField(editor))return false;
        // Use the editor's native paste handler once. Dispatch is not proof of insertion.
        if(image==null){
            ClipDescription desc=manager.getPrimaryClipDescription();
            if(desc==null||desc.getTimestamp()!=time||!text(desc))return false;
            if(textFingerprint!=null){
                if(sensitive(desc))return false;
                ClipData current=manager.getPrimaryClip();
                if(current==null||current.getItemCount()!=1||current.getDescription().getTimestamp()!=time||
                        !text(current.getDescription())||sensitive(current.getDescription()))return false;
                CharSequence value=current.getItemAt(0).getText();
                if(value==null||value.length()>ClipboardParts.LIMIT||
                        !java.security.MessageDigest.isEqual(textFingerprint,fingerprint(value.toString())))return false;
            }
            return connection.performContextMenuAction(android.R.id.paste);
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
