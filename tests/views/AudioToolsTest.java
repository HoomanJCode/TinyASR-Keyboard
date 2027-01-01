package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk={34,35},manifest=Config.NONE,qualifiers="w360dp-h720dp-xhdpi")
public class AudioToolsTest {
    private static void idle(){ShadowLooper.idleMainLooper(600,TimeUnit.MILLISECONDS);}
    private long time;
    private void touch(View v,int action,float x,float y,int ms){
        if(action==0)time=SystemClock.uptimeMillis();
        MotionEvent e=MotionEvent.obtain(time,time+ms,action,x,y,0);
        assertTrue(v.dispatchTouchEvent(e));e.recycle();
    }
    @Test public void fingerTracking(){
        for(int rtl:new int[]{0,1}){
            var host=Robolectric.buildActivity(Activity.class).setup();
            Activity a=host.get();
            int[] selected={0},clicks={0};
            ToolPager p=new ToolPager(a,0,240,rtl,i->selected[0]=i);
            p.setLayoutDirection(rtl);
            for(int i=0;i<3;i++){
                Button b=new Button(a);b.setOnClickListener(v->clicks[0]++);p.addPage(b);
            }
            a.setContentView(p);host.visible().windowFocusChanged(true);idle();
            float w=p.getWidth(),sign=rtl==1?1:-1;
            assertTrue(w>300);
            ViewGroup pages=(ViewGroup)p.getChildAt(0);
            touch(p,0,w*.5f,100,0);touch(p,2,w*(.5f+.22f*sign),100,120);
            assertEquals(sign*.22f*w,pages.getChildAt(0).getTranslationX(),1);
            assertEquals(-sign*.78f*w,pages.getChildAt(1).getTranslationX(),1);
            assertEquals(0,selected[0]);touch(p,3,w*.5f,100,130);idle();
            assertEquals(0,selected[0]);assertEquals(0,pages.getChildAt(0).getTranslationX(),.1);
            touch(p,0,w*.5f,100,0);touch(p,2,w*(.5f-.4f*sign),100,30);
            touch(p,1,w*(.5f-.4f*sign),100,70);idle();assertEquals(0,selected[0]);
            touch(p,0,w*.5f,100,0);touch(p,2,w*.5f,200,110);
            touch(p,1,w*.5f,200,200);idle();assertEquals(0,clicks[0]);
            touch(p,0,w*.5f,100,0);touch(p,2,w*(.5f+.45f*sign),100,240);
            touch(p,1,w*(.5f+.45f*sign),100,400);idle();
            assertEquals(1,selected[0]);assertEquals(0,clicks[0]);
            touch(p,0,w*.5f,100,0);touch(p,1,w*.5f,100,70);idle();
            assertEquals(1,clicks[0]);
            assertTrue(p.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null));idle();
            assertEquals(2,selected[0]);
            assertFalse(p.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null));
            assertTrue(p.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,null));idle();
            assertEquals(1,selected[0]);
            host.pause().stop().destroy();
        }
    }
    @Test public void waveDescriptorAndCancellation()throws Exception{
        java.io.File temp=java.io.File.createTempFile("tinyasr-signal",".bin");
        try{
            int n=44100;
            var bytes=java.nio.ByteBuffer.allocate(32+44+n*2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            bytes.position(32);
            bytes.putInt(0x46464952).putInt(n*2+36).putInt(0x45564157).putInt(0x20746d66).putInt(16)
                    .putShort((short)1).putShort((short)1).putInt(n).putInt(n*2)
                    .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(n*2);
            for(int i=0;i<n;i++)bytes.putShort((short)300);
            java.nio.file.Files.write(temp.toPath(),bytes.array());
            int[] count={0};
            try(var fd=new android.content.res.AssetFileDescriptor(
                    ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_READ_ONLY),32,44+n*2)){
                var pcm=new FilePcm((a,len)->{count[0]+=len;assertEquals(300,a[0]);},()->false,(s,t)->{},false);
                AudioDocument.decode(fd,fd.getStartOffset(),fd.getLength(),pcm);
                assertEquals(16000,pcm.finish());assertEquals(16000,count[0]);
            }
            assertArrayEquals(bytes.array(),java.nio.file.Files.readAllBytes(temp.toPath()));
            CancellationSignal signal=new CancellationSignal();signal.cancel();
            try{
                AudioDocument.transcribe(RuntimeEnvironment.getApplication(),android.net.Uri.parse("content://local/document/1"),
                        signal,(s,t)->fail("cancelled"));fail("accepted cancellation");
            }catch(OperationCanceledException expected){}
        }finally{java.nio.file.Files.deleteIfExists(temp.toPath());}
    }
    @Test @Config(qualifiers="fa-rIR-ldrtl-w300dp-h640dp-xhdpi")
    public void persianFileLabels(){
        assertEquals("تبدیل فایل صوتی به متن",AudioFileActivity.title(RuntimeEnvironment.getApplication()));
    }
    @Test public void reducedMotionAndFling(){
        var screen=Robolectric.buildActivity(Activity.class).setup();
        Activity a=screen.get();
        int[] index={0};
        ToolPager p=new ToolPager(a,0,180,View.LAYOUT_DIRECTION_LTR,i->index[0]=i);
        for(int i=0;i<2;i++)p.addPage(new Button(a));
        a.setContentView(p);screen.visible().windowFocusChanged(true);idle();
        float x=p.getWidth()/2f;
        touch(p,0,x,55,0);touch(p,2,x-58,55,15);touch(p,1,x-105,55,30);idle();
        assertEquals(1,index[0]);
        ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,"setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class,0f));
        try{p.go(0);assertEquals(0,index[0]);}
        finally{
            ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,"setDurationScale",
                    ReflectionHelpers.ClassParameter.from(float.class,1f));
        }
        screen.pause().stop().destroy();
    }
    @Test public void pickerCancellationAndStaleResults(){
        var service=Robolectric.buildService(VoiceTypingService.class).create();
        KeyboardService ime=service.get();
        FileTranscript request=FileTranscript.start(ime);
        var c=Robolectric.buildActivity(AudioFileActivity.class,
                new Intent(ime,AudioFileActivity.class).putExtra("request",request.id)).setup();
        AudioFileActivity activity=c.get();
        var picker=Shadows.shadowOf(activity).getNextStartedActivityForResult();
        assertNotNull(picker);
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.intent.getAction());
        assertEquals("audio/*",picker.intent.getType());
        assertTrue(picker.intent.hasCategory(Intent.CATEGORY_OPENABLE));
        assertTrue(picker.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
        assertEquals(0,picker.intent.getFlags()&(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION));
        activity.onActivityResult(picker.requestCode,Activity.RESULT_CANCELED,null);
        assertTrue(activity.isFinishing());assertNull(FileTranscript.get());
        assertFalse(request.publish("late"));
        c.pause().stop().destroy();service.destroy();
    }
    private static View find(View v,String name){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(name.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View result=find(g.getChildAt(i),name);if(result!=null)return result;
            }
        }
        return null;
    }
    private static void press(View root,String name){
        View button=find(root,name);assertNotNull(name,button);
        assertTrue(name,button.isEnabled());assertTrue(name,button.performClick());idle();
    }
    private void loadAssets()throws Exception{
        // Robolectric's native asset shadow expects a ZIP even for a directory.
        // Supply only the checked-in speech catalog, no packaged app or models.
        java.io.File archive=java.io.File.createTempFile("catalog",".zip");
        try(var zip=new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(archive))){
            zip.putNextEntry(new java.util.zip.ZipEntry("assets/catalog.json"));
            java.nio.file.Files.copy(java.nio.file.Path.of("app/src/main/assets/catalog.json"),zip);
            zip.closeEntry();
        }
        ReflectionHelpers.callInstanceMethod(RuntimeEnvironment.getApplication().getAssets(),"addAssetPath",
                ReflectionHelpers.ClassParameter.from(String.class,archive.getAbsolutePath()));
        archive.deleteOnExit();
        try(var stream=RuntimeEnvironment.getApplication().getAssets().open("catalog.json")){assertTrue(stream.read()>0);}
    }
    @Test public void actualToolsAndEditorReturn()throws Exception{
        loadAssets();
        var service=Robolectric.buildService(VoiceTypingService.class).create();
        KeyboardService ime=service.get();
        ModelStore models=ReflectionHelpers.getField(ime,"store");assertNotNull(models);
        var screen=Robolectric.buildActivity(Activity.class).setup();
        View root=ime.onCreateInputView();
        screen.get().setContentView(root,new ViewGroup.LayoutParams(-1,-2));
        screen.visible().windowFocusChanged(true);
        EditorInfo info=new EditorInfo();info.inputType=1;info.packageName="local.test";info.fieldId=12;
        android.text.Editable text=new android.text.SpannableStringBuilder("abc");
        android.text.Selection.setSelection(text,3);
        BaseInputConnection target=new BaseInputConnection(root,true){
            @Override public android.text.Editable getEditable(){return text;}
            @Override public SurroundingText getSurroundingText(int a,int b,int flags){
                return new SurroundingText(text.toString(),android.text.Selection.getSelectionStart(text),
                        android.text.Selection.getSelectionEnd(text),0);
            }
        };
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        ReflectionHelpers.setField(ime,"mStartedInputConnection",target);
        ime.onStartInput(info,false);ime.onStartInputView(info,false);idle();
        String title=AudioFileActivity.title(ime);
        press(root,"Open tools");
        press(root,"Tools page 2 of 2");
        ReflectionHelpers.callInstanceMethod(ime,"render");idle();
        assertTrue(find(root,"Tools page 2 of 2").isSelected());
        for(var geometry:KeyboardDesign.Geometry.values())for(var style:KeyboardDesign.Style.values()){
            models.prefs.edit().putString(KeyboardDesign.LAYOUT,geometry.name())
                    .putString(KeyboardDesign.STYLE,style.name()).putInt("theme",style.ordinal()).commit();
            ReflectionHelpers.callInstanceMethod(ime,"render");idle();
            assertTrue(find(root,"Tools page 2 of 2").isSelected());
            View audio=find(root,title);
            assertNotNull(title,audio);assertTrue(audio.isShown());assertTrue(audio.getWidth()>0);
        }
        press(root,title);
        Intent missing=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(),missing.getComponent().getClassName());
        assertNull(FileTranscript.get());
        // Sparse placeholders exercise picker readiness only. No native model runs.
        for(var pack:models.plan().files){
            try(var f=new java.io.RandomAccessFile(models.path(pack),"rw")){f.setLength(pack.size);}
        }
        for(String kind:new String[]{"same","edit","move","restart","switch","private","learning","selection","other","expired"}){
            assertNotNull(kind,find(root,"Open tools"));
            android.text.Selection.setSelection(text,text.length());
            press(root,"Open tools");press(root,"Tools page 2 of 2");press(root,title);
            Intent intent=Shadows.shadowOf(ime.getApplication()).getNextStartedActivity();
            assertEquals(AudioFileActivity.class.getName(),intent.getComponent().getClassName());
            FileTranscript request=FileTranscript.claim(intent.getLongExtra("request",0));
            assertNotNull(request);assertNull(FileTranscript.claim(request.id));
            ime.onFinishInputView(false);
            if(kind.equals("edit"))text.replace(0,1,"z");
            if(kind.equals("move"))android.text.Selection.setSelection(text,1);
            if(kind.equals("selection"))android.text.Selection.setSelection(text,0,1);
            if(kind.equals("other"))ReflectionHelpers.setField(ime,"mStartedInputConnection",new BaseInputConnection(root,true));
            if(kind.equals("restart"))ime.onStartInput(info,true);
            if(kind.equals("switch"))info.fieldId++;
            if(kind.equals("private"))info.inputType=0x81;
            if(kind.equals("learning"))info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            String previous=text.toString();
            assertTrue(request.publish(" متن؟"));assertFalse(request.publish("duplicate"));
            if(kind.equals("expired"))ShadowLooper.idleMainLooper(301,TimeUnit.SECONDS);
            ime.onStartInputView(info,false);idle();
            request.returned();idle();request.returned();idle();
            if(kind.equals("same")){
                assertEquals(previous+" متن؟",text.toString());assertNull(FileTranscript.get());
            }else{
                assertEquals(kind,previous,text.toString());
                if(kind.equals("private")||kind.equals("learning")){
                    press(root,"Open tools");press(root,"Tools page 2 of 2");
                    assertFalse(find(root,"Review transcript").isEnabled());press(root,"Close panel");
                    info.inputType=1;info.imeOptions=0;ime.onStartInput(info,false);ime.onStartInputView(info,false);idle();
                }
                if(kind.equals("switch")){
                    press(root,"Open tools");press(root,"Tools page 2 of 2");press(root,"Review transcript");
                    android.content.ClipboardManager clipboard=ime.getSystemService(android.content.ClipboardManager.class);
                    assertNull(clipboard.getPrimaryClip());
                    press(root,"Copy");
                    assertTrue(clipboard.getPrimaryClip().getDescription().getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE));
                    assertEquals(" متن؟",clipboard.getPrimaryClip().getItemAt(0).getText().toString());
                    press(root,"Insert");assertEquals(previous+" متن؟",text.toString());assertNull(FileTranscript.get());
                }
                if(kind.equals("other"))ReflectionHelpers.setField(ime,"mStartedInputConnection",target);
                if(kind.equals("selection")){
                    press(root,"Open tools");press(root,"Tools page 2 of 2");press(root,"Review transcript");
                    assertFalse(find(root,"Insert").isEnabled());press(root,"Clear");assertNull(FileTranscript.get());
                    press(root,"Close panel");
                }
                if(kind.equals("expired"))assertNull(FileTranscript.get());
                request.clear();
            }
        }
        ime.onFinishInputView(true);screen.pause().stop().destroy();service.destroy();
    }
}
