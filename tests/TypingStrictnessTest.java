package io.github.hoomanjcode.tinyasrkeyboard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class TypingStrictnessTest {
    private static final String ASSETS="app/src/main/assets/typing/";

    private static TypingLexicon lexicon(String id)throws Exception{
        return new TypingLexicon(id,Files.newInputStream(Path.of(ASSETS+id+".gz")));
    }
    private static void expect(Object expected,Object actual){
        if(!java.util.Objects.equals(expected,actual))throw new AssertionError(expected+" != "+actual);
    }
    public static void main(String[] args)throws Exception{
        TypingLexicon english=lexicon("en"),persian=lexicon("fa");
        TypingLayouts en=TypingLayouts.by("en"),fa=TypingLayouts.by("fa");
        expect(null,english.autocorrect("uw",en,false,Map.of(1,List.of("s")),TouchStrictness.BALANCED));
        expect("us",english.autocorrect("uw",en,false,Map.of(1,List.of("s")),TouchStrictness.LOW));
        expect("you",english.autocorrect("yoh",en,false,Map.of(2,List.of("u")),TouchStrictness.LOW));
        expect(null,english.autocorrect("was",en,false,Map.of(2,List.of("x")),TouchStrictness.LOW));
        expect(null,english.autocorrect("yo",en,false,Map.of(1,List.of("o")),TouchStrictness.LOW));
        expect("سلام",persian.autocorrect("سلاک",fa,false,Map.of(3,List.of("م")),TouchStrictness.BALANCED));
        expect(null,persian.autocorrect("سلکم",fa,false,Map.of(2,List.of("ل","م")),TouchStrictness.LOW));
        expect(null,english.autocorrect("dirg",en,false,Map.of(3,List.of("t")),TouchStrictness.BALANCED));
        expect(List.of("dirt"),english.correctionChoices("dirg",en,false,Map.of(3,List.of("t")),TouchStrictness.BALANCED));
        expect(Collections.emptyList(),english.correctionChoices("dirp",en,false,Map.of(3,List.of("o")),TouchStrictness.BALANCED));
        expect(Collections.emptyList(),english.correctionChoices("with",en,true,Collections.emptyMap(),TouchStrictness.BALANCED));
        expect(0,Writing.selectedSpelling(" 1 ",1));
        expect(-1,Writing.selectedSpelling("0",1));
        expect(-1,Writing.selectedSpelling("2",1));
        expect(-1,Writing.selectedSpelling("1. dirt",1));
        expect(TouchStrictness.BALANCED,TouchStrictness.from(-1));
        System.out.println("Typing strictness, geometry-constrained choice list and exact model answer checks passed");
    }
}
