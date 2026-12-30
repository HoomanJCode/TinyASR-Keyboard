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
