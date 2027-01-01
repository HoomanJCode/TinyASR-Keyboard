package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.List;

public final class ClipboardPartsTest {
    private static void check(String text,String... expected){
        List<String> values=new java.util.ArrayList<>();
        for(ClipboardParts.Part part:ClipboardParts.extract(text))values.add(part.value);
        if(!values.equals(List.of(expected)))throw new AssertionError("Unexpected synthetic matches: "+values);
    }
    public static void main(String[] args){
        check("Verification code: ۱۲۳۴۵۶. Phone: +1 (415) 555-0132. Amount: -۱٬۲۳۴٫۵۰.",
                "۱۲۳۴۵۶","+1 (415) 555-0132","-۱٬۲۳۴٫۵۰");
        check("رمز التحقق: ١٢٣٤٥٦","١٢٣٤٥٦");
        check("۱۲۳۴۵۶ کد تأیید شماست","۱۲۳۴۵۶");
        check("Phone: +44 20 7946 0958","+44 20 7946 0958");
        check("Amount: 90.15","90.15");
        check("Agenda 123456 is the reference.");
        check("Card number: 4111 1111 1111 1111");
        check("موارد: گذرواژه: Example. Verification code: 123456");
        check("Version 1.2 at https://example.test/otp/123456.");
        check("Date 2026-01-01, IPv4 192.168.0.5");
        check("See https://example.test/docs. Contact desk@example.test",
                "https://example.test/docs","desk@example.test");
        check("Visit https://user:pass@example.test/doc and https://example.test/account?key=abc");
        if(!ClipboardParts.hasPrivateLink("Use https://example.test/reset/abcd to continue"))
            throw new AssertionError("Reset links must be masked");
        if(ClipboardParts.hasPrivateLink("Read https://example.test/docs."))
            throw new AssertionError("Ordinary public link was masked");
        check("Verification code: 123-456. Login code: ۱۲۳۴۵۶.","123-456");
        check("529941");
        check("Verification code: 1234567890123456");
        check("Phone: 1111-2222-3333-4444");
        System.out.println("Structured clipboard matching and privacy exclusions passed");
    }
}
