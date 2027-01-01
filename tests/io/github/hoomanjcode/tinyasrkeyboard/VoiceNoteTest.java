package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class VoiceNoteTest {
    private static int checks;
    private static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("tiny-note-");
        VoiceNote first=new VoiceNote(root.toFile());
        check(first.read().isEmpty());
        var empty=first.snapshot();
        String saved=first.append(empty,"  یادداشت آزمایشی  ");
        check(saved.equals("یادداشت آزمایشی"));
        var original=first.snapshot();
        check(first.append(original,"  ").equals(saved));
        VoiceNote next=new VoiceNote(root.toFile());
        check(next.read().equals(saved));
        String combined=next.append(next.snapshot(),"UI نمونه");
        check(combined.equals(saved+"\nUI نمونه"));
        try{first.append(original,"duplicate");throw new AssertionError();}catch(VoiceNote.Changed ok){}
        try{first.clear(original);throw new AssertionError();}catch(VoiceNote.Changed ok){}
        check(first.read().equals(combined));
        Files.write(root.resolve("voice-note.txt.new"),new byte[]{3,4});
        check(next.read().equals(combined));
        check(!Files.exists(root.resolve("voice-note.txt.new")));
        try{next.append(next.snapshot(),"a".repeat(VoiceNote.LIMIT));throw new AssertionError();}catch(VoiceNote.Full ok){}
        check(next.read().equals(combined));
        next.clear(next.snapshot());
        check(next.read().isEmpty());
        var emptyAgain=next.snapshot();
        first.clear(emptyAgain);
        try{next.append(emptyAgain,"late");throw new AssertionError();}catch(VoiceNote.Changed ok){check(true);}
        try{first.append(empty,"old");throw new AssertionError();}catch(VoiceNote.Changed ok){check(true);}
        check(first.read().isEmpty());
        next.append(next.snapshot(),saved);
        try{first.clear(original);throw new AssertionError();}catch(VoiceNote.Changed ok){check(true);}
        try{first.append(original,"late");throw new AssertionError();}catch(VoiceNote.Changed ok){check(true);}
        check(first.read().equals(saved));
        first.clear(first.snapshot());
        String full=next.append(next.snapshot(),"😀".repeat(VoiceNote.LIMIT/2));
        check(!VoiceNote.room(full)&&full.equals(first.read()));
        next.clear(next.snapshot());
        first.append(first.snapshot(),"one");
        VoiceNote.Draft take=next.new Draft(next.snapshot());
        take.update("tw");
        check(new VoiceNote(root.toFile()).read().equals("one\ntw"));
        take.update("two");take.update("two");take.update("");
        check(first.read().equals("one\ntwo"));
        try{take.update("x".repeat(VoiceNote.LIMIT));throw new AssertionError();}catch(VoiceNote.Full ok){}
        check(first.read().equals("one\ntwo"));
        take.clear();
        try{take.update("late");throw new AssertionError();}catch(VoiceNote.Changed ok){check(true);}
        check(Files.notExists(root.resolve("voice-note.txt")));
        Files.delete(root);
        check(!VoiceNote.drag(3,4,5));
        check(VoiceNote.drag(6,0,5));
        check(VoiceNote.dockY(300,56,10,-1)==10);
        check(VoiceNote.dockY(300,56,10,2)==234);
        check(VoiceNote.dockY(35,56,10,1)==0);
        check(VoiceNote.dockY(240,56,10,VoiceNote.fraction(83,240,56,10))==83);
        var gate=new CaptureOwner();
        Object keyboard=new Object(),panel=new Object();
        check(gate.claim(keyboard)&&!gate.claim(panel));
        gate.release(panel);check(gate.owns(keyboard));gate.release(keyboard);
        check(gate.claim(panel)&&!gate.claim(keyboard));
        gate.release(keyboard);check(gate.owns(panel));gate.release(panel);
        var ready=new CountDownLatch(1);
        var won=new AtomicInteger();
        Thread a=new Thread(()->contest(gate,keyboard,ready,won));
        Thread b=new Thread(()->contest(gate,panel,ready,won));
        a.start();b.start();ready.countDown();a.join();b.join();
        check(won.get()==1);
        DictationState phase=new DictationState();
        check(phase.start());int ticket=phase.awaitCapture();
        check(phase.accept()&&!phase.recording(ticket)&&!phase.accept());
        check(phase.complete()&&!phase.complete());
        phase=new DictationState();phase.start();phase.cancel();
        check(!phase.complete()&&phase.idle());
        System.out.println(checks+" note, gesture, ownership and lifecycle checks passed");
    }
    private static void contest(CaptureOwner g,Object o,CountDownLatch ready,AtomicInteger wins){
        try{ready.await();if(g.claim(o))wins.incrementAndGet();}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
