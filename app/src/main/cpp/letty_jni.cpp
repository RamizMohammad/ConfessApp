// Letty Brain — JNI bridge to llama.cpp (pinned commit, see CMakeLists.txt).
//
// Java side: in.mohammad.ramiz.confess.letty.android.LettyNative
//   init(nativeLibDir)                       load the CPU backend variants, init llama
//   load(path, threads, nCtx) → handle       model + context (0 on failure)
//   generate(handle, promptUtf8, temp, topP, maxTokens, sink) → full reply (UTF-8 bytes)
//   stop(handle), free(handle)
//
// Text crosses JNI as UTF-8 byte arrays (NewStringUTF can't carry emoji safely; a token can also end
// in the middle of a multi-byte character — Java decodes the accumulated bytes).
// The KV cache is reused: only the part of the prompt that changed since the last reply is processed,
// so the persona header and earlier turns cost nothing the second time.

#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <random>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"

#define TAG "LettyBrain"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Letty {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
    std::vector<llama_token> cache;      // tokens currently in the KV cache (sequence 0)
    std::atomic<bool> stop{false};
    int n_batch = 512;
};

Letty *from(jlong h) { return reinterpret_cast<Letty *>(h); }

std::vector<llama_token> tokenize(const llama_vocab *vocab, const std::string &text) {
    // add_special = false: the prompt already starts with "<bos>", which parse_special turns into BOS.
    int n = -llama_tokenize(vocab, text.data(), (int32_t) text.size(), nullptr, 0, false, true);
    std::vector<llama_token> out(std::max(n, 0));
    if (n > 0) llama_tokenize(vocab, text.data(), (int32_t) text.size(), out.data(), n, false, true);
    return out;
}

bool decode(Letty *L, llama_token *tokens, int n) {
    for (int i = 0; i < n; i += L->n_batch) {
        int k = std::min(L->n_batch, n - i);
        if (llama_decode(L->ctx, llama_batch_get_one(tokens + i, k)) != 0) return false;
    }
    return true;
}

jbyteArray bytes(JNIEnv *env, const std::string &s) {
    jbyteArray a = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(a, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    return a;
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_in_mohammad_ramiz_confess_letty_android_LettyNative_init(JNIEnv *env, jclass, jstring libDir) {
    const char *dir = env->GetStringUTFChars(libDir, nullptr);
    ggml_backend_load_all_from_path(dir);
    env->ReleaseStringUTFChars(libDir, dir);
    llama_backend_init();
}

JNIEXPORT jlong JNICALL
Java_in_mohammad_ramiz_confess_letty_android_LettyNative_load(JNIEnv *env, jclass, jstring jpath,
                                                               jint threads, jint nCtx) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP; // the file is paged in, not copied: low RAM
    llama_model *model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!model) {
        LOGE("model load failed");
        return 0;
    }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) nCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) {
        LOGE("context init failed");
        llama_model_free(model);
        return 0;
    }
    auto *L = new Letty();
    L->model = model;
    L->ctx = ctx;
    L->vocab = llama_model_get_vocab(model);
    L->n_batch = (int) cp.n_batch;
    LOGI("loaded: n_ctx=%u threads=%d", llama_n_ctx(ctx), threads);
    return reinterpret_cast<jlong>(L);
}

JNIEXPORT jbyteArray JNICALL
Java_in_mohammad_ramiz_confess_letty_android_LettyNative_generate(JNIEnv *env, jclass, jlong h,
                                                                   jbyteArray jprompt, jfloat temp, jfloat topP,
                                                                   jint maxTokens, jobject sink) {
    Letty *L = from(h);
    if (!L) return bytes(env, "");
    L->stop = false;

    jsize plen = env->GetArrayLength(jprompt);
    std::string prompt((size_t) plen, '\0');
    env->GetByteArrayRegion(jprompt, 0, plen, reinterpret_cast<jbyte *>(&prompt[0]));
    std::vector<llama_token> toks = tokenize(L->vocab, prompt);

    int n_ctx = (int) llama_n_ctx(L->ctx);
    if ((int) toks.size() >= n_ctx - 16) {
        LOGE("prompt too long: %zu tokens (n_ctx %d)", toks.size(), n_ctx);
        return bytes(env, "");
    }
    int budget = std::min((int) maxTokens, n_ctx - (int) toks.size() - 1);

    // reuse the KV cache for the shared beginning (persona header, earlier turns)
    size_t keep = 0;
    while (keep < L->cache.size() && keep < toks.size() && L->cache[keep] == toks[keep]) keep++;
    if (keep == toks.size()) keep--;                 // always decode at least one token for fresh logits
    llama_memory_t mem = llama_get_memory(L->ctx);
    llama_memory_seq_rm(mem, 0, (llama_pos) keep, -1);
    L->cache.resize(keep);
    if (!decode(L, toks.data() + keep, (int) (toks.size() - keep))) {
        LOGE("prompt decode failed");
        llama_memory_clear(mem, true);
        L->cache.clear();
        return bytes(env, "");
    }
    L->cache.insert(L->cache.end(), toks.begin() + (long) keep, toks.end());

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temp <= 0.0f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(topP, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist((uint32_t) std::random_device{}()));
    }

    jclass sinkCls = env->GetObjectClass(sink);
    jmethodID onPiece = env->GetMethodID(sinkCls, "onPiece", "([B)V");

    std::string out;
    char buf[256];
    for (int i = 0; i < budget && !L->stop; i++) {
        llama_token tok = llama_sampler_sample(smpl, L->ctx, -1);
        if (llama_vocab_is_eog(L->vocab, tok)) break;
        int n = llama_token_to_piece(L->vocab, tok, buf, sizeof(buf), 0, false);
        if (n > 0) {
            std::string piece(buf, (size_t) n);
            out += piece;
            jbyteArray jb = bytes(env, piece);
            env->CallVoidMethod(sink, onPiece, jb);
            env->DeleteLocalRef(jb);
            if (env->ExceptionCheck()) { env->ExceptionClear(); break; }
            if (out.find("<end_of_turn>") != std::string::npos) break;
        }
        llama_token t = tok;
        if (!decode(L, &t, 1)) break;
        L->cache.push_back(tok);
    }
    llama_sampler_free(smpl);
    return bytes(env, out);
}

JNIEXPORT void JNICALL
Java_in_mohammad_ramiz_confess_letty_android_LettyNative_stop(JNIEnv *, jclass, jlong h) {
    if (from(h)) from(h)->stop = true;
}

JNIEXPORT void JNICALL
Java_in_mohammad_ramiz_confess_letty_android_LettyNative_free(JNIEnv *, jclass, jlong h) {
    Letty *L = from(h);
    if (!L) return;
    if (L->ctx) llama_free(L->ctx);
    if (L->model) llama_model_free(L->model);
    delete L;
}

}  // extern "C"
