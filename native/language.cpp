// CPU only. Only stop() can race the owning worker. No text logging, file output or network.
#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cctype>
#include <memory>
#include <mutex>
#include <numeric>
#include <string>
#include <vector>

using namespace std;
using Clock = chrono::steady_clock;
#define JNI(name) Java_io_github_hoomanjcode_tinyasrkeyboard_NativeLanguage_##name

namespace {
struct Session {
    llama_model *model = nullptr;
    atomic<bool> cancelled{false};
    Clock::time_point deadline;
    ~Session() { if (model) llama_model_free(model); }
    static bool abort(void *p) {
        auto &s = *static_cast<Session *>(p);
        return s.cancelled.load() || Clock::now() >= s.deadline;
    }
    static bool progress(float, void *p) { return !abort(p); }
};

string piece(const llama_vocab *v, llama_token t) {
    char buf[512];
    int n = llama_token_to_piece(v, t, buf, sizeof(buf), 0, false);
    return n > 0 ? string(buf, n) : "";
}

string generate(Session &s, const char *path, const string &prompt, bool words) {
    s.deadline = Clock::now() + chrono::seconds(words ? 4 : 30);
    if (!s.model) {
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.progress_callback = Session::progress;
        mp.progress_callback_user_data = &s;
        s.model = llama_model_load_from_file(path, mp);
    }
    if (!s.model || Session::abort(&s)) return {};
    auto v = llama_model_get_vocab(s.model);
    vector<llama_token> ids(384);
    int n = llama_tokenize(v, prompt.data(), prompt.size(), ids.data(), ids.size(), true, !words);
    if (n <= 0) return {};
    auto cp = llama_context_default_params();
    cp.n_ctx = 512;
    cp.n_batch = cp.n_ubatch = 64;
    cp.n_threads = cp.n_threads_batch = 3;
    cp.abort_callback = Session::abort;
    cp.abort_callback_data = &s;
    // The KV cache and prompt are private to this call, including with warm weights.
    unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(s.model, cp), llama_free);
    if (!ctx) return {};
    auto decode = [&](llama_token *tokens, int count) {
        return !Session::abort(&s) && llama_decode(ctx.get(), llama_batch_get_one(tokens, count)) == 0;
    };
    for (int i=0; i<n; i+=64) if (!decode(ids.data()+i, min(64, n-i))) return {};
    int count = llama_vocab_n_tokens(v);
    auto greedy = [&]() -> llama_token {
        auto logits = llama_get_logits_ith(ctx.get(), -1);
        return max_element(logits, logits+count) - logits;
    };
    if (!words) {
        string result;
        for (int i=0; i<96; ++i) {
            auto t = greedy();
            if (llama_vocab_is_eog(v,t)) return result;
            if (llama_vocab_is_control(v,t)) return {};
            result += piece(v,t);
            if (!decode(&t,1)) return {};
        }
        return {}; // no partial proposals on length limit, cancellation or error
    }
    // Rank first-token branches, then continue each greedily to an observed word
    // boundary. A BPE fragment alone is never a suggestion.
    auto logits = llama_get_logits_ith(ctx.get(), -1);
    vector<llama_token> top(count);
    iota(top.begin(), top.end(), 0);
    partial_sort(top.begin(), top.begin()+12, top.end(),
                 [logits](auto a,auto b){ return logits[a] > logits[b]; });
    string result;
    int found=0;
    for (int i=0; i<12 && found<3; ++i) {
        auto t=top[i];
        string word=piece(v,t);
        if (word.size()<2 || word[0]!=' ' || llama_vocab_is_control(v,t)) continue;
        word.erase(0,1);
        if (!llama_memory_seq_rm(llama_get_memory(ctx.get()),0,n,-1)) break;
        for (int j=0; j<6; ++j) {
            if (!decode(&t,1)) return {};
            t=greedy();
            string next=piece(v,t);
            if (llama_vocab_is_eog(v,t) || (!next.empty() &&
                    (isspace((unsigned char)next[0]) ||
                     (ispunct((unsigned char)next[0]) && next[0]!='\'' && next[0]!='-') ||
                     next.find("،")==0 || next.find("؟")==0))) {
                if (word.find_first_of(" \t\r\n")==string::npos) {
                    result += word+"\n";
                    ++found;
                }
                break;
            }
            if (next.empty() || llama_vocab_is_control(v,t)) break;
            word+=next;
        }
    }
    return result;
}
}

extern "C" JNIEXPORT jlong JNICALL JNI(create)(JNIEnv *,jclass) {
    try {
        static once_flag init;
        call_once(init, []{
            llama_log_set([](ggml_log_level,const char *,void *){},nullptr);
            llama_backend_init();
        });
        return reinterpret_cast<jlong>(new Session());
    } catch (...) { return 0; }
}
extern "C" JNIEXPORT void JNICALL JNI(stop)(JNIEnv *,jclass,jlong handle) {
    reinterpret_cast<Session *>(handle)->cancelled.store(true);
}
extern "C" JNIEXPORT void JNICALL JNI(reset)(JNIEnv *,jclass,jlong handle) {
    reinterpret_cast<Session *>(handle)->cancelled.store(false);
}
extern "C" JNIEXPORT void JNICALL JNI(destroy)(JNIEnv *,jclass,jlong handle) {
    delete reinterpret_cast<Session *>(handle);
}
extern "C" JNIEXPORT jbyteArray JNICALL JNI(run)(JNIEnv *env,jclass,jlong handle,jstring file,
                                                 jbyteArray input,jboolean words) {
    auto path=env->GetStringUTFChars(file,nullptr);
    if (!path) return nullptr;
    string result;
    try {
        string prompt(env->GetArrayLength(input),' ');
        env->GetByteArrayRegion(input,0,prompt.size(),reinterpret_cast<jbyte *>(prompt.data()));
        result=generate(*reinterpret_cast<Session *>(handle),path,prompt,words);
    } catch (...) { result.clear(); }
    env->ReleaseStringUTFChars(file,path);
    if (result.empty()) return nullptr;
    auto bytes=env->NewByteArray(result.size());
    if (bytes) env->SetByteArrayRegion(bytes,0,result.size(),reinterpret_cast<const jbyte *>(result.data()));
    return bytes;
}
