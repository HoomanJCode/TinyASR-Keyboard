package io.github.hoomanjcode.tinyasrkeyboard;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Objects;

/** Single credential-private, no-backup text note. No audio or transcript history. */
final class VoiceNote {
    static final String ENABLED="note.orb";
    static final String REVIEW_ONLY="note.reviewOnly";
    static final int LIMIT=8192;
    static final int START_ROOM=256;
    private static final String NAME="voice-note.txt";
    private static final Object LOCK=new Object();
    // The panel, writer and IME share one process and a single note. A callback
    // cannot survive process death. Rotate this identity even for empty clears.
    private static Object generation=new Object();
    static final class Snapshot {
        final String text;
        private final Object version;
        private Snapshot(String text){this.text=text;version=generation;}
        private void verify(String actual)throws Changed{
            if(version!=generation || !text.equals(actual))throw new Changed();
        }
    }
    Snapshot snapshot()throws IOException{
        synchronized(LOCK){return new Snapshot(read());}
    }
    private final Path file, pending;
    VoiceNote(File privateDirectory){
        file=privateDirectory.toPath().resolve(NAME);
        pending=privateDirectory.toPath().resolve(NAME+".new");
    }

    static final class Full extends IOException { private static final long serialVersionUID=1L; }
    static final class Changed extends IOException { private static final long serialVersionUID=1L; }
    static boolean room(String text){return text.length()<=LIMIT-START_ROOM-1;}

    String read()throws IOException{
        synchronized(LOCK){
            // A crash can leave a pending write. Only the atomically committed file counts.
            Files.deleteIfExists(pending);
            if(Files.notExists(file))return "";
            byte[] bytes=new byte[LIMIT*3+1];
            int n=0;
            try(InputStream in=Files.newInputStream(file)){
                for(int count;(count=in.read(bytes,n,bytes.length-n))!=-1;){
                    n+=count;
                    if(count<=0||n==bytes.length)throw new IOException("Note size");
                }
            }
            String value=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes,0,n)).toString();
            if(value.length()>LIMIT)throw new IOException("Note size");
            return value;
        }
    }

    String append(Snapshot expected,String finalText)throws IOException {
        return write(expected,expected.text,finalText);
    }

    // Serial note writer only. Every revision replaces this take's suffix,
    // never the prefix, and must still own the last successful file generation.
    final class Draft {
        private final String prefix;
        private Snapshot current;
        Draft(Snapshot original){current=original;prefix=original.text;}
        void update(String revision)throws IOException{
            synchronized(LOCK){current=new Snapshot(write(current,prefix,revision));}
        }
        void clear()throws IOException{VoiceNote.this.clear(current);}
    }
    private String write(Snapshot expected,String previous,String finalText)throws IOException{
        synchronized(LOCK){
            String actual=read();
            expected.verify(actual);
            String suffix=Objects.requireNonNull(finalText).trim();
            if(suffix.isEmpty())return actual;
            if(suffix.length()>LIMIT)throw new Full();
            String next=previous.isEmpty()?suffix:previous+"\n"+suffix;
            if(next.length()>LIMIT)throw new Full();
            if(next.equals(actual))return actual;
            if(!StandardCharsets.UTF_8.newEncoder().canEncode(next))throw new IOException("Invalid text");
            try{
                try(FileOutputStream stream=new FileOutputStream(pending.toFile())){
                    stream.write(next.getBytes(StandardCharsets.UTF_8));
                    stream.getFD().sync();
                }
                Files.move(pending,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(pending);}
            generation=new Object();
            return next;
        }
    }

    void clear(Snapshot expected)throws IOException {
        synchronized(LOCK){
            expected.verify(read());
            Files.deleteIfExists(file);
            generation=new Object();
        }
    }

    // Store a vertical fraction only. On every layout, clamp to this window's usable area.
    static int dockY(int height,int size,int margin,float fraction){
        int travel=Math.max(0,height-size-2*margin);
        return Math.min(Math.max(0,height-size),margin+Math.round(travel*Math.max(0f,Math.min(1f,fraction))));
    }
    static float fraction(float y,int height,int size,int margin){
        return Math.min(1f,Math.max(0f,(y-margin)/Math.max(1,height-size-2*margin)));
    }
    static boolean drag(float dx,float dy,int slop){return dx*dx+dy*dy>slop*slop;}
}
