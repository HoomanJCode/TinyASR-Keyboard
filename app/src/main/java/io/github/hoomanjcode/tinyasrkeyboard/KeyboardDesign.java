package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.SharedPreferences;

/** Saved typing geometry and key finish are independent of language and the base theme. */
final class KeyboardDesign {
    static final String LAYOUT = "typingGeometry";
    static final String STYLE = "keyStyle";

    enum Geometry {
        ORIGINAL("Original",3,0,2,3),
        SPACIOUS("Spacious",8,5,3,4),
        COMPACT("Compact",1,-4,1,2);

        final String label;
        final int side, heightDelta, gapX, gapY;
        Geometry(String label,int side,int heightDelta,int gapX,int gapY){
            this.label=label;
            this.side=side;
            this.heightDelta=heightDelta;
            this.gapX=gapX;
            this.gapY=gapY;
        }

        int height(int base,boolean landscape){
            int requested=Math.max(40,Math.min(68,base+heightDelta));
            return landscape?Math.min(this==COMPACT?35:37,requested):requested;
        }

        int letterGutter(){return Math.min(side,3);}
    }

    enum Style {
        CLASSIC("Classic",0,0,0,0,0,0,0,0,0,0,0),
        SOFT("Soft",16,0xffebe7f5,0xff252332,0xfffdfaff,0xff3e374e,0xffded3f0,0xff55486a,
                0xff322745,0xfff4edf9,0xffd8c6f3,0xffd8c6f3),
        MINIMAL("Minimal",2,0xffe7ebee,0xff252a2e,0xfff7f9fa,0xff353c43,0xffd5e0e8,0xff465560,
                0xff20313e,0xffedf3f7,0xffc6daea,0xffb6cee2),
        HIGH_CONTRAST("High Contrast",4,0xffffffff,0xff000000,0xffffffff,0xff000000,0xffededed,0xff202020,
                0xff000000,0xffffffff,0xff000000,0xffffffff);

        final String label;
        private final int radius,boardLight,boardDark,keyLight,keyDark,modifierLight,modifierDark,
                inkLight,inkDark,accentLight,accentDark;
        Style(String label,int radius,int boardLight,int boardDark,int keyLight,int keyDark,
                int modifierLight,int modifierDark,int inkLight,int inkDark,int accentLight,int accentDark){
            this.label=label;
            this.radius=radius;
            this.boardLight=boardLight;
            this.boardDark=boardDark;
            this.keyLight=keyLight;
            this.keyDark=keyDark;
            this.modifierLight=modifierLight;
            this.modifierDark=modifierDark;
            this.inkLight=inkLight;
            this.inkDark=inkDark;
            this.accentLight=accentLight;
            this.accentDark=accentDark;
        }
        int radius(int legacy){return this==CLASSIC?legacy:radius;}
        int board(boolean dark,int legacy){return this==CLASSIC?legacy:dark?boardDark:boardLight;}
        int key(boolean dark,int legacy){return this==CLASSIC?legacy:dark?keyDark:keyLight;}
        int modifier(boolean dark,int legacy){return this==CLASSIC?legacy:dark?modifierDark:modifierLight;}
        int ink(boolean dark,int legacy){return this==CLASSIC?legacy:dark?inkDark:inkLight;}
        int accent(boolean dark,int legacy){return this==CLASSIC?legacy:dark?accentDark:accentLight;}
        int accentInk(boolean dark,int legacy){
            if(this==CLASSIC)return legacy;
            if(this==HIGH_CONTRAST)return dark?0xff000000:0xffffffff;
            return inkLight;
        }
        boolean forceBorder(){return this==HIGH_CONTRAST;}
    }

    static Geometry geometry(SharedPreferences prefs){
        return read(prefs,LAYOUT,Geometry.ORIGINAL,Geometry.class);
    }

    static Style style(SharedPreferences prefs){
        return read(prefs,STYLE,Style.CLASSIC,Style.class);
    }

    private static <T extends Enum<T>> T read(SharedPreferences prefs,String key,T fallback,Class<T> type){
        if(prefs==null)return fallback;
        try{return Enum.valueOf(type,prefs.getString(key,fallback.name()));}
        catch(IllegalArgumentException|ClassCastException invalid){return fallback;}
    }

    private KeyboardDesign(){}
}
