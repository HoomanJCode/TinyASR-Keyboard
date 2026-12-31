// CPU only. Only stop() can race the owning worker. No text logging, file output or network.
#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cctype>
#ifdef TINYASR_LANGUAGE_PROFILE
#include <cstdio>
#endif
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

enum Mode { Rewrite=0, NextWord=1, Prefix=2, Continue=3, Translate=4 };

// Count only, with no model path or prompt data. Disabled in all Android builds.
struct DecodeProfile {
#ifdef TINYASR_LANGUAGE_PROFILE
    int mode, input=0, decoded=0;
    long prefill_ms=0;
    Clock::time_point started=Clock::now();
    explicit DecodeProfile(int mode) : mode(mode) {}
    void prefilled(int n,Clock::time_point start) {
        input=n;
        prefill_ms=chrono::duration_cast<chrono::milliseconds>(Clock::now()-start).count();
    }
    void generated() { ++decoded; }
    ~DecodeProfile() {
        auto elapsed=chrono::duration_cast<chrono::milliseconds>(Clock::now()-started).count();
        fprintf(stderr,"model_profile mode=%d input=%d decode=%d prefill_ms=%ld total_ms=%lld\n",
                mode,input,decoded,prefill_ms,(long long)elapsed);
    }
#else
    explicit DecodeProfile(int) {}
    void prefilled(int,Clock::time_point) {}
    void generated() {}
#endif
};

string generate(Session &s, const char *path, const string &prompt, int mode) {
    const bool prefix = mode == Prefix;
    const bool words = mode == NextWord || prefix;
    DecodeProfile profile(mode);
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
    // Shrink only raw suggestion context, preserving whole UTF-8 words. For explicit edits
    // reject excess input rather than truncating the text or dropping chat delimiters.
    const int max_input = words ? 48 : 256;
    vector<llama_token> ids(max_input);
    size_t left=0;
    int n;
    while (true) {
        n = llama_tokenize(v, prompt.data()+left, prompt.size()-left, ids.data(), ids.size(), true, !words);
        if (n > 0) break;
        if (!words || n == 0) return {};
        size_t boundary = prompt.find_first_of(" \n\t",left);
        if (boundary == string::npos) return {};
        left = prompt.find_first_not_of(" \n\t",boundary);
        if (left == string::npos) return {};
    }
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
    const auto prefill_start = Clock::now();
    for (int i=0; i<n; i+=64) if (!decode(ids.data()+i, min(64, n-i))) return {};
    profile.prefilled(n,prefill_start);
    int count = llama_vocab_n_tokens(v);
    auto greedy = [&]() -> llama_token {
        auto logits = llama_get_logits_ith(ctx.get(), -1);
        return max_element(logits, logits+count) - logits;
    };
    if (!words) {
        string result;
        const int max_output = mode == Continue ? 36 : mode == Translate ? 96 : 80;
        for (int i=0; i<=max_output; ++i) {
            auto t = greedy();
            if (llama_vocab_is_eog(v,t)) return result;
            if (i==max_output || llama_vocab_is_control(v,t)) return {};
            result += piece(v,t);
            if (!decode(&t,1)) return {};
            profile.generated();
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
    int found=0, decoded=0;
    constexpr int output_budget=36;
    for (int i=0; i<12 && found<3 && decoded<output_budget; ++i) {
        auto t=top[i];
        string word=piece(v,t);
        if (word.empty() || llama_vocab_is_control(v,t) || llama_vocab_is_eog(v,t)) continue;
        if (prefix) {
            if (isspace((unsigned char)word[0])) continue;
        } else {
            if (word.size()<2 || word[0]!=' ') continue;
            word.erase(0,1);
        }
        if (!llama_memory_seq_rm(llama_get_memory(ctx.get()),0,n,-1)) break;
        for (int j=0; j<6 && decoded<output_budget; ++j) {
            if (!decode(&t,1)) return result;
            ++decoded;
            profile.generated();
            t=greedy();
            string next=piece(v,t);
            if (llama_vocab_is_eog(v,t) || (!next.empty() &&
                    (isspace((unsigned char)next[0]) ||
                     (ispunct((unsigned char)next[0]) && next[0]!='\'' && next[0]!='-') ||
                     next.find("،")==0 || next.find("؟")==0))) {
                if (word.find_first_of(" \t\r\n")==string::npos&&
                        (result.empty()||("\n"+result).find("\n"+word+"\n")==string::npos)) {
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
extern "C" JNIEXPORT jbyteArray JNICALL JNI(runMode)(JNIEnv *env,jclass,jlong handle,jstring file,
                                                     jbyteArray input,jint mode) {
    auto path=env->GetStringUTFChars(file,nullptr);
    if (!path) return nullptr;
    string result;
    try {
        string prompt(env->GetArrayLength(input),' ');
        env->GetByteArrayRegion(input,0,prompt.size(),reinterpret_cast<jbyte *>(prompt.data()));
        result=generate(*reinterpret_cast<Session *>(handle),path,prompt,mode);
    } catch (...) { result.clear(); }
    env->ReleaseStringUTFChars(file,path);
    if (result.empty()) return nullptr;
    auto bytes=env->NewByteArray(result.size());
    if (bytes) env->SetByteArrayRegion(bytes,0,result.size(),reinterpret_cast<const jbyte *>(result.data()));
    return bytes;
}
