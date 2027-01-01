package io.github.hoomanjcode.tinyasrkeyboard;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.ParcelFileDescriptor;
import java.io.*;
import org.robolectric.shadows.ShadowContentResolver;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.TextView;
import java.util.List;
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
@Config(sdk={34,35},manifest=Config.NONE,qualifiers="fa-rIR-ldrtl-w360dp-h720dp-xhdpi")
public class ClipboardViewsTest {
    @Test public void visibleImeClipboard()throws Exception{
        SettingsDependenciesTest.catalog();
        var service=Robolectric.buildService(VoiceTypingService.class).create();
        KeyboardService ime=service.get();
        ModelStore models=ReflectionHelpers.getField(ime,"store");
        models.prefs.edit().putInt("theme",2).putString("typingLayouts","fa,en")
                .putString("typingActive","fa").putBoolean(ClipHistory.KEY,true).apply();
        var screen=Robolectric.buildActivity(Activity.class).setup();
        View root=ime.onCreateInputView();
        screen.get().setContentView(root,new ViewGroup.LayoutParams(-1,-2));
        screen.visible().windowFocusChanged(true);
        int[] commits={0};
        ReflectionHelpers.setField(ime,"mStartedInputConnection",new BaseInputConnection(root,true){
            @Override public boolean commitContent(InputContentInfo item,int flags,android.os.Bundle opts){
                assertEquals("content://fixture/image",item.getContentUri().toString());
                assertEquals(InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,flags);
                commits[0]++;
                return true;
            }
        });
        ClipboardManager system=ime.getSystemService(ClipboardManager.class);
        try{
            editor(ime,InputType.TYPE_CLASS_TEXT,0,"image/png");
            copy(ime,system,ClipData.newPlainText("fixture","Project 2027 — notes"));
            assertEquals("Project 2027 — notes",preview(root,"Paste recent clipboard item").getText().toString());
            copy(ime,system,ClipData.newPlainText("fixture","First public note"));
            copy(ime,system,ClipData.newPlainText("fixture","Second public note"));
            copy(ime,system,ClipData.newPlainText("fixture","First public note"));
            ClipHistory history=ReflectionHelpers.getField(ime,"history");
            assertEquals(List.of("First public note","Second public note"),history.matching(1,0)
                    .stream().map(i->i.value).collect(java.util.stream.Collectors.toList()));
            ClipData flagged=ClipData.newPlainText("fixture","Private fixture");
            PersistableBundle extras=new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
            flagged.getDescription().setExtras(extras);
            copy(ime,system,flagged);
            assertEquals(RecentClip.MASK,preview(root,"Insert masked clipboard item").getText().toString());
            assertEquals(2,history.matching(1,0).size());
            for(int variation:new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD}){
                editor(ime,1|variation,0);
                copy(ime,system,ClipData.newPlainText("fixture","Password field fixture"));
                assertEquals(RecentClip.MASK,preview(root,"Insert masked clipboard item").getText().toString());
                assertTrue(history.matching(1,0).stream().noneMatch(i->i.value.equals("Password field fixture")));
            }
            editor(ime,1,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            copy(ime,system,ClipData.newPlainText("fixture","Incognito fixture"));
            assertNull(find(root,"Paste recent clipboard item"));
            assertNull(find(root,"Insert masked clipboard item"));
            editor(ime,1,0,"image/png");
            registerImage(ime);
            ClipData picture=new ClipData("fixture",new String[]{"image/png"},
                    new ClipData.Item(Uri.parse("content://fixture/image")));
            copy(ime,system,picture);
            TextView chip=preview(root,"Paste image");
            for(int i=0;i<160&&squareIcon(chip);i++){
                Thread.sleep(5);idle();
            }
            assertTrue(chip.getCompoundDrawablesRelative()[0] instanceof BitmapDrawable);
            var bounds=chip.getCompoundDrawablesRelative()[0].getBounds();
            assertEquals(2f,(float)bounds.width()/bounds.height(),.1f);
            float density=ime.getResources().getDisplayMetrics().density;
            assertEquals(Math.round(34*density),chip.getLayoutParams().height);
            assertTrue(chip.getCompoundDrawablesRelative()[0].getBounds().width()<=Math.round(22*density));
            assertTrue(chip.getParent().getParent().getParent() instanceof CandidateScroll);
            SettingsDependenciesTest.shot(screen.get(),"clipboard-image");
            assertEquals(0,commits[0]);
            assertTrue(chip.performClick());idle();assertEquals(1,commits[0]);
            editor(ime,1,0,"image/jpeg");
            copy(ime,system,picture);assertNull(find(root,"Paste image"));assertEquals(1,commits[0]);
        }finally{
            ime.onFinishInputView(false);
            screen.pause().stop().destroy();
            service.destroy();
        }
    }
    private static void registerImage(Context context)throws Exception{
        File file=new File(context.getCacheDir(),"clipboard-fixture.png");
        Bitmap bitmap=Bitmap.createBitmap(160,80,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff35a8bf);
        try(OutputStream out=new FileOutputStream(file)){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }
        bitmap.recycle();
        ShadowContentResolver shadows=Shadows.shadowOf(context.getContentResolver());
        shadows.registerInputStreamSupplier(Uri.parse("content://fixture/image"),()->{
            try{return new FileInputStream(file);}catch(FileNotFoundException e){throw new AssertionError(e);}
        });
        ShadowContentResolver.registerProviderInternal("fixture",new ContentProvider(){
            @Override public boolean onCreate(){return true;}
            @Override public String getType(Uri uri){return "image/png";}
            @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
                return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
            }
            @Override public android.content.res.AssetFileDescriptor openTypedAssetFile(
                    Uri uri,String mime,android.os.Bundle opts)throws FileNotFoundException{
                return new android.content.res.AssetFileDescriptor(
                        ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY),0,file.length());
            }
            @Override public android.database.Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
            @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
            @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
            @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
        });
    }
    private static boolean squareIcon(TextView chip){
        var bounds=chip.getCompoundDrawablesRelative()[0].getBounds();
        return bounds.width()==bounds.height();
    }
    private static void idle(){ShadowLooper.idleMainLooper(80,TimeUnit.MILLISECONDS);}
    private static void editor(KeyboardService ime,int type,int flags,String... mime){
        EditorInfo info=new EditorInfo();info.inputType=type;info.imeOptions=flags;
        info.packageName="local.clipboard.test";info.contentMimeTypes=mime;
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        ime.onStartInput(info,false);ime.onStartInputView(info,false);idle();
    }
    private static void copy(KeyboardService ime,ClipboardManager system,ClipData data){
        system.setPrimaryClip(data);
        ReflectionHelpers.callInstanceMethod(data.getDescription(),"setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class,System.currentTimeMillis()));
        // Robolectric does not deliver cross-process clipboard notifications to the IME.
        ClipboardManager.OnPrimaryClipChangedListener listener=ReflectionHelpers.getField(ime,"onClip");
        listener.onPrimaryClipChanged();idle();
    }
    private static TextView preview(View root,String label){
        View chip=find(root,label);assertNotNull(label,chip);return (TextView)chip;
    }
    private static View find(View view,String label){
        if(view.getVisibility()!=View.VISIBLE)return null;
        if(label.equals(view.getContentDescription()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View child=find(group.getChildAt(i),label);
                if(child!=null)return child;
            }
        }
        return null;
    }
}
