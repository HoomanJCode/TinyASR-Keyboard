#include <jni.h>
#include <tinyasr.h>
#include <string>
#include <vector>
#include <algorithm>
#include <memory>
#include <cstring>
static void fail(JNIEnv* e,const char* s){auto c=e->FindClass("java/io/IOException");if(c)e->ThrowNew(c,s);}
struct Utf {JNIEnv* e; jstring s; const char* p; Utf(JNIEnv* env,jstring str):e(env),s(str),p(str?env->GetStringUTFChars(str,nullptr):nullptr){} ~Utf(){if(p)e->ReleaseStringUTFChars(s,p);}};
extern "C" JNIEXPORT jint JNICALL Java_io_github_hoomanjcode_tinyasrkeyboard_NativeSpeech_version(JNIEnv*,jclass){return tinyasr_version();}
extern "C" JNIEXPORT jbyteArray JNICALL Java_io_github_hoomanjcode_tinyasrkeyboard_NativeSpeech_decode(JNIEnv* e,jclass,jstring model,jstring vad,jstring lang,jshortArray pcm){
 if(!pcm||!model||!vad||!lang){fail(e,"Missing speech input");return nullptr;}
 jsize n=e->GetArrayLength(pcm);if(n<=0||n>16000*60){fail(e,"Invalid audio length");return nullptr;}
 Utf m(e,model),v(e,vad),l(e,lang);if(!m.p||!v.p||!l.p)return nullptr;
 char error[512]={};
 std::unique_ptr<tinyasr_models,decltype(&tinyasr_free)> engine(tinyasr_load_file(m.p,v.p,error,sizeof(error)),tinyasr_free);
 if(!engine){fail(e,error[0]?error:"Cannot load model");return nullptr;}
 tinyasr_set_threads(engine.get(),2);
 std::unique_ptr<tinyasr_file,decltype(&tinyasr_file_free)> file(tinyasr_file_new(engine.get(),l.p,4,error,sizeof(error)),tinyasr_file_free);
 if(!file){fail(e,error[0]?error:"Unsupported language");return nullptr;}
 std::vector<jshort> chunk(3200);std::vector<float> floats(3200);std::string json="[";bool first=true;
 auto drain=[&](){const char* result;while((result=tinyasr_file_next(file.get()))!=nullptr){if(!first)json+=",";json+=result;first=false;if(json.size()>8*1024*1024)return false;}return true;};
 for(jsize i=0;i<n;i+=3200){auto len=std::min<jsize>(3200,n-i);e->GetShortArrayRegion(pcm,i,len,chunk.data());if(e->ExceptionCheck())return nullptr;for(int j=0;j<len;j++)floats[j]=chunk[j]/32768.0f;tinyasr_file_push(file.get(),floats.data(),len);if(!drain()){fail(e,"Output too large");return nullptr;}}
 tinyasr_file_finish(file.get());if(!drain()){fail(e,"Output too large");return nullptr;}json+="]";
 jbyteArray result=e->NewByteArray(json.size());if(result)e->SetByteArrayRegion(result,0,json.size(),reinterpret_cast<const jbyte*>(json.data()));return result;
}

// Owned by one Java decoder worker; no microphone buffer survives a push.
struct Live {
 tinyasr_models* models = nullptr;
 tinyasr_session* session = nullptr;
 ~Live(){tinyasr_session_free(session);tinyasr_free(models);}
};
static jbyteArray events(JNIEnv* env,const char* json){
 if(!json){fail(env,"TinyASR returned no event buffer");return nullptr;}
 size_t len=std::strlen(json);
 if(len>1024*1024){fail(env,"Unexpected event size");return nullptr;}
 auto bytes=env->NewByteArray(static_cast<jsize>(len));
 if(bytes)env->SetByteArrayRegion(bytes,0,len,reinterpret_cast<const jbyte*>(json));
 return bytes;
}
extern "C" JNIEXPORT jlong JNICALL Java_io_github_hoomanjcode_tinyasrkeyboard_NativeSpeech_liveOpen(JNIEnv* env,jclass,jstring model,jstring vad,jstring lang){
 Utf m(env,model),v(env,vad),l(env,lang);if(!m.p||!v.p||!l.p)return 0;
 std::unique_ptr<Live> live(new Live());char err[512]={};
 live->models=tinyasr_load_file(m.p,v.p,err,sizeof(err));
 if(!live->models){fail(env,err[0]?err:"Could not load speech pack");return 0;}
 tinyasr_set_threads(live->models,2);
 live->session=tinyasr_session_new(live->models,l.p,nullptr,4,0,err,sizeof(err));
 if(!live->session){fail(env,err[0]?err:"Language is missing from this pack");return 0;}
 return reinterpret_cast<jlong>(live.release());
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_io_github_hoomanjcode_tinyasrkeyboard_NativeSpeech_livePush(JNIEnv* env,jclass,jlong handle,jshortArray pcm,jint count){
 Live* live=reinterpret_cast<Live*>(handle);
 if(!live||!pcm||count<1||count>4096||count>env->GetArrayLength(pcm)){fail(env,"Invalid streaming chunk");return nullptr;}
 jshort samples[4096];float f[4096];env->GetShortArrayRegion(pcm,0,count,samples);
 if(env->ExceptionCheck())return nullptr;
 for(int i=0;i<count;++i)f[i]=samples[i]*(1.0f/32768.f);
 return events(env,tinyasr_session_push(live->session,f,count));
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_io_github_hoomanjcode_tinyasrkeyboard_NativeSpeech_liveFinish(JNIEnv* env,jclass,jlong handle){
 auto live=reinterpret_cast<Live*>(handle);if(!live){fail(env,"Closed stream");return nullptr;}
 return events(env,tinyasr_session_finish(live->session));
}
extern "C" JNIEXPORT void JNICALL Java_io_github_hoomanjcode_tinyasrkeyboard_NativeSpeech_liveClose(JNIEnv*,jclass,jlong handle){delete reinterpret_cast<Live*>(handle);}
