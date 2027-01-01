package io.github.hoomanjcode.tinyasrkeyboard;

/** Opt-in light preset for a blue surface, white key faces and high-contrast icons. */
final class BlueKeyboardTheme {
    static final int ID=3;
    static final int BOARD=0xffd9e9f8;
    static final int KEY=0xfffcfdff;
    static final int INK=0xff19354c;
    static final int ACCENT=0xff0876cf;
    static final int LINE=0xffabc5dc;
    static final int RADIUS=6;
    static final float NUMBER=1f, COMMA=1f, SPACE=3.5f, SWITCH=1.15f, PERIOD=1f, ENTER=1.55f;
    static final float LEFT=2.35f, RIGHT=5.30f;
    static final int SPEECH_WIDTH=70;

    static String compactCodes(SpeechMode mode) {
        java.util.List<String> routes=mode.routes();
        if(routes.size()>2)return Integer.toString(routes.size());
        String first=compactCode(routes.get(0));
        if(routes.size()==1)return first;
        String second=compactCode(routes.get(1));
        return first.equals(second)?"2":first+" · "+second;
    }
    private static String compactCode(String code) {
        return code.split("[-_]",2)[0].toUpperCase(java.util.Locale.ROOT);
    }
}
