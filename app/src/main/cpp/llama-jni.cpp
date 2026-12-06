#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <android/log.h>
#include "llama.h"

#define TAG "AutoMindNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static struct llama_model* g_model = nullptr;
static struct llama_context* g_ctx = nullptr;
static std::atomic<bool> g_stop_requested(false);

static void cleanup_engine() {
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_free_model(g_model);
        g_model = nullptr;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeLoadModel(
    JNIEnv* env, jobject thiz, jstring jpath, jint n_ctx, jint n_threads) {

    cleanup_engine();
    llama_backend_init();

    const char* path = env->GetStringUTFChars(jpath, nullptr);
    LOGI("Loading GGUF model: %s", path);

    struct llama_model_params mparams = llama_model_default_params();
    g_model = llama_load_model_from_file(path, mparams);
    env->ReleaseStringUTFChars(jpath, path);

    if (!g_model) {
        LOGE("Failed to load model from file");
        return JNI_FALSE;
    }

    struct llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = (n_ctx > 0) ? (uint32_t)n_ctx : 2048;
    cparams.n_threads = (n_threads > 0) ? (uint32_t)n_threads : 4;
    cparams.n_threads_batch = cparams.n_threads;

    g_ctx = llama_new_context_with_model(g_model, cparams);
    if (!g_ctx) {
        LOGE("Failed to create llama context");
        llama_free_model(g_model);
        g_model = nullptr;
        return JNI_FALSE;
    }

    LOGI("Model and Context loaded successfully!");
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeUnloadModel(JNIEnv* env, jobject thiz) {
    cleanup_engine();
}

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeCancelGeneration(JNIEnv* env, jobject thiz) {
    g_stop_requested.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeStopGeneration(JNIEnv* env, jobject thiz) {
    g_stop_requested.store(true);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeIsModelLoaded(JNIEnv* env, jobject thiz) {
    return (g_ctx != nullptr && g_model != nullptr) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeGenerate(
    JNIEnv* env, jobject thiz,
    jobjectArray roles, jobjectArray contents,
    jfloat temperature, jfloat top_p, jobject callback) {

    g_stop_requested.store(false);

    jclass cb_class = env->GetObjectClass(callback);
    jmethodID mid_on_token = env->GetMethodID(cb_class, "onToken", "(Ljava/lang/String;)V");
    jmethodID mid_on_complete = env->GetMethodID(cb_class, "onComplete", "()V");
    jmethodID mid_on_error = env->GetMethodID(cb_class, "onError", "(Ljava/lang/String;)V");

    if (!g_ctx || !g_model) {
        jstring err = env->NewStringUTF("Model is not loaded");
        env->CallVoidMethod(callback, mid_on_error, err);
        return;
    }

    // Build chat prompt with clean newlines
    jsize count = env->GetArrayLength(roles);
    std::string prompt = "";
    for (int i = 0; i < count; i++) {
        jstring r = (jstring)env->GetObjectArrayElement(roles, i);
        jstring c = (jstring)env->GetObjectArrayElement(contents, i);
        const char* r_str = env->GetStringUTFChars(r, nullptr);
        const char* c_str = env->GetStringUTFChars(c, nullptr);

        prompt += "<|" + std::string(r_str) + "|>\n" + std::string(c_str) + "\n";

        env->ReleaseStringUTFChars(r, r_str);
        env->ReleaseStringUTFChars(c, c_str);
        env->DeleteLocalRef(r);
        env->DeleteLocalRef(c);
    }
    prompt += "<|assistant|>\n";

    // Clean unescaped newlines for proper tokenizer handling
    std::string clean_prompt = "";
    for (size_t i = 0; i < prompt.length(); i++) {
        if (prompt[i] == '\\' && i + 1 < prompt.length() && prompt[i+1] == 'n\) {
            clean_prompt += '\n\;
            i++;
        } else {
            clean_prompt += prompt[i];
        }
    }

    llama_kv_cache_clear(g_ctx);
    const struct llama_vocab* vocab = llama_model_get_vocab(g_model);

    std::vector<llama_token> tokens(clean_prompt.length() + 128);
    int n_tokens = llama_tokenize(vocab, clean_prompt.c_str(), clean_prompt.length(), tokens.data(), tokens.size(), true, true);
    if (n_tokens < 0) {
        tokens.resize(-n_tokens);
        n_tokens = llama_tokenize(vocab, clean_prompt.c_str(), clean_prompt.length(), tokens.data(), tokens.size(), true, true);
    }
    tokens.resize(n_tokens);

    if (tokens.empty()) {
        jstring err = env->NewStringUTF("Tokenization produced 0 tokens");
        env->CallVoidMethod(callback, mid_on_error, err);
        return;
    }

    llama_batch batch = llama_batch_get_one(tokens.data(), tokens.size());
    if (llama_decode(g_ctx, batch) != 0) {
        jstring err = env->NewStringUTF("Failed to decode prompt tokens");
        env->CallVoidMethod(callback, mid_on_error, err);
        return;
    }

    struct llama_sampler* smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature > 0.05f ? temperature : 0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(top_p > 0.05f ? top_p : 0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    int tokens_generated = 0;
    const int limit = 512;

    while (tokens_generated < limit && !g_stop_requested.load()) {
        llama_token new_token = llama_sampler_sample(smpl, g_ctx, -1);
        llama_sampler_accept(smpl, new_token);

        if (llama_vocab_is_eog(vocab, new_token)) {
            break;
        }

        char piece_buf[128];
        int n_chars = llama_token_to_piece(vocab, new_token, piece_buf, sizeof(piece_buf), 0, true);
        if (n_chars > 0) {
            std::string piece(piece_buf, n_chars);
            jstring jpiece = env->NewStringUTF(piece.c_str());
            env->CallVoidMethod(callback, mid_on_token, jpiece);
            env->DeleteLocalRef(jpiece);
        }

        llama_batch next_batch = llama_batch_get_one(&new_token, 1);
        if (llama_decode(g_ctx, next_batch) != 0) {
            break;
        }
        tokens_generated++;
    }

    llama_sampler_free(smpl);
    env->CallVoidMethod(callback, mid_on_complete);
}
