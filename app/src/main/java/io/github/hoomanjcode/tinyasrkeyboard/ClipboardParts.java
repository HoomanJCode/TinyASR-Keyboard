package io.github.hoomanjcode.tinyasrkeyboard;

import java.net.URI;
import java.util.ArrayList;
import java.util.function.Predicate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded parsing of a plain-text clipboard item explicitly copied by the user. */
final class ClipboardParts {
    enum Kind {
        CODE("verification code"), PHONE("phone number"), URL("link"), EMAIL("email address"), NUMBER("number");
        final String label;
        Kind(String label){this.label=label;}
    }
    static final class Part {
        final Kind kind;
        final String value;
        final int from,to;
        Part(Kind kind,String value,int from,int to){
            this.kind=kind;this.value=value;this.from=from;this.to=to;
        }
    }

    static final int LIMIT=2048;
    private static final String D="[0-9۰-۹٠-٩]";
    private static final String S="[ \\u00a0\\u202f]";
    private static final String LEFT="(?<![\\p{L}\\p{N}_./@:+−-])";
    private static final String RIGHT="(?![\\p{L}\\p{N}_/@]|[.,٫٬-]"+D+")";
    private static final Pattern CODE=Pattern.compile(LEFT+"(?:"+D+"{3,4}[- ]"+D+"{3,4}|"+D+"{4,8})"+RIGHT);
    private static final Pattern PHONE=Pattern.compile(LEFT+"(?:\\+"+D+"{1,3}"+S+"?)?(?:\\("
            +D+"{2,4}\\)"+S+"?"+D+"{1,12}|"+D+"{1,16})(?:[- .\\u00a0\\u202f]"+D+"{1,16}){0,6}"+RIGHT);
    private static final Pattern NUMBER=Pattern.compile(LEFT+"[+−-]?(?:"+D+"{1,3}(?:[,٬ \\u00a0\\u202f]"
            +D+"{3}){1,4}|"+D+"{1,15})(?:[.٫,]"+D+"{1,4})?"+RIGHT);

    private static final String CODE_LABEL="(?:otp|verification code|login code|security code|authentication code|one[- ]time(?: verification)? code"
            +"|کد[ \\u200c]+ت[اأ]یید|کد[ \\u200c]+یک[ \\u200c]*بار[ \\u200c]*مصرف|رمز پویا|رمز التحقق|كود التحقق)";
    private static final Pattern CODE_BEFORE=Pattern.compile("(?iu)(?<!\\p{L})"+CODE_LABEL
            +"(?:\\s+(?:is|شما|عبارت است از|هو))?\\s*[:：=]?\\s*$");
    private static final Pattern CODE_AFTER=Pattern.compile("(?iu)^\\s*(?:is\\s+your\\s+)?"+CODE_LABEL+"(?!\\p{L})");
    private static final Pattern PHONE_BEFORE=Pattern.compile("(?iu)(?<!\\p{L})(?:phone(?: number)?|mobile(?: number)?|tel"
            +"|call|تلفن|شماره تماس|شماره موبایل|رقم الهاتف)\\s*[:：=]?\\s*$");
    private static final Pattern AMOUNT_BEFORE=Pattern.compile("(?iu)(?<!\\p{L})(?:amount(?: due)?|total|price|balance"
            +"|value|مبلغ|قیمت|جمع کل|المبلغ|السعر)\\s*[:：=]?\\s*[$€£]?\\s*$");
    private static final Pattern PRIVATE=Pattern.compile("(?iu)(?:\\b(?:password|passcode|pin|cvv2?|cvc|card number"
            +"|private key|access token)\\b|رمز عبور|گذرواژه|شماره کارت|کلمه عبور|كلمة المرور|رقم البطاقة)");
    private static final Pattern UNSTRUCTURED_BEFORE=Pattern.compile("(?iu)(?<!\\p{L})(?:version|reference|id|نسخه|شناسه)\\s*[:：=]?\\s*$");
    private static final Pattern URL=Pattern.compile("(?iu)\\b(?:https?|ftp)://\\S+|\\bwww\\.\\S+");

    private static final Pattern WEB=Pattern.compile("(?iu)\\b(?:https?://|www\\.)[^\\s<>\\p{Cc}\\p{Cf}\\x22\\x27]+");
    private static final Pattern EMAIL=Pattern.compile("(?i)(?<![a-z0-9._%+@-])[a-z0-9][a-z0-9._%+-]{0,63}"
            +"@(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,24}"
            +"(?![a-z0-9_@-]|\\.[a-z0-9])");
    private static final Pattern PRIVATE_ROUTE=Pattern.compile("(?i)"
            +"(?:^|/)(?:otp|auth|oauth|reset|reset-password|token|verify|verification|magic-link|invite|sign-in|signin)(?:/|$)");

    static List<Part> extract(String text){
        return extract(text,part->true);
    }

    static List<Part> extract(String text,Predicate<Part> compatible){
        if(text.length()>LIMIT||PRIVATE.matcher(text).find())return java.util.Collections.emptyList();
        List<Part> parts=new ArrayList<>(3);
        add(parts,text,CODE,Kind.CODE,compatible);
        add(parts,text,PHONE,Kind.PHONE,compatible);
        add(parts,text,WEB,Kind.URL,compatible);
        add(parts,text,EMAIL,Kind.EMAIL,compatible);
        add(parts,text,NUMBER,Kind.NUMBER,compatible);
        return parts;
    }

    private static void add(List<Part> parts,String text,Pattern pattern,Kind kind,Predicate<Part> compatible){
        Matcher matcher=pattern.matcher(text);
        while(parts.size()<3&&matcher.find()){
            int from=matcher.start(),to=matcher.end();
            if(kind==Kind.URL)while(to>from&&".,;!؟)]}".indexOf(text.charAt(to-1))>=0)to--;
            String value=text.substring(from,to);
            if(value.isEmpty()||value.equals(text.trim()))continue;
            if(kind==Kind.URL){
                if(!publicWebReference(value))continue;
            }else if(kind==Kind.EMAIL){
                if(value.contains("..")||insideUrl(text,from,to))continue;
            }else{
                if(insideUrl(text,from,to)||!matchesNumber(text,from,to,value,kind))continue;
            }
            Part part=new Part(kind,value,from,to);
            if(compatible.test(part)&&parts.stream().noneMatch(p->duplicate(p,part)))parts.add(part);
        }
    }

    private static boolean matchesNumber(String text,int from,int to,String value,Kind kind){
        String before=text.substring(Math.max(0,from-52),from);
        String after=text.substring(to,Math.min(text.length(),to+52));
        long digits=value.codePoints().filter(Character::isDigit).count();
        if(kind==Kind.CODE)return CODE_BEFORE.matcher(before).find()||CODE_AFTER.matcher(after).find();
        if(kind==Kind.PHONE)return digits>=7&&digits<=15&&(value.startsWith("+")&&!value.contains(".")
                ||value.contains("(")||PHONE_BEFORE.matcher(before).find());
        return digits<=12&&!UNSTRUCTURED_BEFORE.matcher(before).find()&&(AMOUNT_BEFORE.matcher(before).find()
                ||value.matches(".*[.٫]"+D+"{1,4}")||value.startsWith("−")||value.startsWith("-"));
    }

    private static boolean duplicate(Part a,Part b){
        if(a.from<b.to&&b.from<a.to||a.value.equals(b.value))return true;
        return a.kind==b.kind&&(a.kind==Kind.CODE||a.kind==Kind.PHONE)
                &&a.value.startsWith("+")==b.value.startsWith("+")
                &&decimalDigits(a.value).equals(decimalDigits(b.value));
    }

    static String decimalDigits(String value){
        StringBuilder result=new StringBuilder();
        value.codePoints().filter(Character::isDigit)
                .forEach(cp->result.append((char)('0'+Character.digit(cp,10))));
        return result.toString();
    }

    static boolean hasPrivateLink(String text){
        Matcher links=WEB.matcher(text);
        while(links.find()){
            int end=links.end();
            while(end>links.start()&&".,;!؟)]}".indexOf(text.charAt(end-1))>=0)end--;
            if(!publicWebReference(text.substring(links.start(),end)))return true;
        }
        return false;
    }

    private static boolean publicWebReference(String value){
        if(value.length()>256)return false;
        try{
            URI url=new URI(value.regionMatches(true,0,"www.",0,4)?"https://"+value:value);
            return url.getHost()!=null&&url.getHost().contains(".")&&url.getUserInfo()==null
                    &&url.getRawQuery()==null&&url.getRawFragment()==null
                    &&!PRIVATE_ROUTE.matcher(url.getPath()).find();
        }catch(java.net.URISyntaxException invalid){return false;}
    }

    private static boolean insideUrl(String text,int from,int to){
        Matcher uri=URL.matcher(text);
        while(uri.find())if(from<uri.end()&&to>uri.start())return true;
        return false;
    }
}
