#include <jni.h>
#include <android/log.h>
#include <llama.h>
#include <algorithm>
#include <atomic>
#include <climits>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#define LOG_TAG "AutoMindLlama"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex engine_mutex;
std::atomic<bool> stop_requested{false};
std::once_flag backend_once;
llama_model * model = nullptr;
llama_context * context = nullptr;

bool abort_requested(void *) { return stop_requested.load(std::memory_order_relaxed); }
void unload_locked() {
    if (context) { llama_free(context); context = nullptr; }
    if (model) { llama_model_free(model); model = nullptr; }
}
std::string from_java(JNIEnv * env, jstring value) {
    if (!value) return {};
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
void call_string(JNIEnv * env, jobject callback, const char * name, const std::string & value) {
    if (!callback) return;
    jclass cls = env->GetObjectClass(callback);
    if (!cls) return;
    jmethodID method = env->GetMethodID(cls, name, "(Ljava/lang/String;)V");
    if (method) {
        jstring text = env->NewStringUTF(value.c_str());
        if (text) { env->CallVoidMethod(callback, method, text); env->DeleteLocalRef(text); }
    }
    env->DeleteLocalRef(cls);
}
void complete(JNIEnv * env, jobject callback) {
    if (!callback) return;
    jclass cls = env->GetObjectClass(callback);
    if (!cls) return;
    jmethodID method = env->GetMethodID(cls, "onComplete", "()V");
    if (method) env->CallVoidMethod(callback, method);
    env->DeleteLocalRef(cls);
}
void error(JNIEnv * env, jobject callback, const std::string & text) { call_string(env, callback, "onError", text); }
void token(JNIEnv * env, jobject callback, const std::string & text) { call_string(env, callback, "onToken", text); }

bool format_prompt(const llama_model * loaded_model, const std::vector<llama_chat_message> & messages, std::string & prompt) {
    // b4510 exposes the model's stored GGUF template as a borrowed C string.
    const char * embedded = llama_model_chat_template(loaded_model);
    const char * chosen = (embedded && embedded[0] != '\0') ? embedded : "chatml";
    int32_t needed = llama_chat_apply_template(chosen, messages.data(), messages.size(), true, nullptr, 0);
    if (needed < 0 && chosen != std::string("chatml")) needed = llama_chat_apply_template("chatml", messages.data(), messages.size(), true, nullptr, 0);
    if (needed < 0) return false;
    std::vector<char> buffer(static_cast<size_t>(needed) + 1U, '\0');
    int32_t written = llama_chat_apply_template(chosen, messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
    if (written < 0 && chosen != std::string("chatml")) {
        written = llama_chat_apply_template("chatml", messages.data(), messages.size(), true, buffer.data(), static_cast<int32_t>(buffer.size()));
    }
    if (written < 0) return false;
    prompt.assign(buffer.data(), static_cast<size_t>(written));
    return true;
}
bool decode_tokens(const std::vector<llama_token> & tokens) {
    const int32_t batch_size = static_cast<int32_t>(std::max<uint32_t>(1, llama_n_batch(context)));
    for (size_t offset = 0; offset < tokens.size();) {
        if (stop_requested.load(std::memory_order_relaxed)) return false;
        const size_t count = std::min(static_cast<size_t>(batch_size), tokens.size() - offset);
        std::vector<llama_token> chunk(tokens.begin() + static_cast<ptrdiff_t>(offset), tokens.begin() + static_cast<ptrdiff_t>(offset + count));
        llama_batch batch = llama_batch_get_one(chunk.data(), static_cast<int32_t>(chunk.size()));
        const int result = llama_decode(context, batch);
        if (result != 0) { LOGE("Prompt decode failed: %d", result); return false; }
        offset += count;
    }
    return true;
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeLoadModel(JNIEnv * env, jobject, jstring path_value, jint context_size, jint threads) {
    const std::string path = from_java(env, path_value);
    if (path.empty()) return JNI_FALSE;
    stop_requested.store(true, std::memory_order_relaxed);
    std::lock_guard<std::mutex> guard(engine_mutex);
    unload_locked();
    stop_requested.store(false, std::memory_order_relaxed);
    std::call_once(backend_once, [] { llama_backend_init(); });
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    model = llama_model_load_from_file(path.c_str(), mp);
    if (!model) { LOGE("Model load failed: %s", path.c_str()); return JNI_FALSE; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(std::clamp(context_size, 512, 8192));
    cp.n_batch = std::min<uint32_t>(cp.n_ctx, 512);
    cp.abort_callback = abort_requested;
    context = llama_init_from_model(model, cp);
    if (!context) { unload_locked(); return JNI_FALSE; }
    llama_set_n_threads(context, static_cast<uint32_t>(std::clamp(threads, 1, 8)), static_cast<uint32_t>(std::clamp(threads, 1, 8)));
    return JNI_TRUE;
}
extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeUnloadModel(JNIEnv *, jobject) {
    stop_requested.store(true, std::memory_order_relaxed);
    std::lock_guard<std::mutex> guard(engine_mutex);
    unload_locked();
}
extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeCancelGeneration(JNIEnv *, jobject) { stop_requested.store(true, std::memory_order_relaxed); }
extern "C" JNIEXPORT jboolean JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeIsModelLoaded(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> guard(engine_mutex);
    return model && context ? JNI_TRUE : JNI_FALSE;
}
extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeGenerate(JNIEnv * env, jobject, jobjectArray roles, jobjectArray contents, jfloat temperature, jfloat top_p, jobject callback) {
    std::unique_lock<std::mutex> guard(engine_mutex);
    stop_requested.store(false, std::memory_order_relaxed);
    if (!model || !context) { error(env, callback, "Load a GGUF model before chatting."); return; }
    if (!roles || !contents) { error(env, callback, "No conversation was provided."); return; }
    const jsize count = env->GetArrayLength(roles);
    if (count <= 0 || count != env->GetArrayLength(contents)) { error(env, callback, "Invalid conversation data."); return; }
    std::vector<std::string> role_storage, content_storage;
    role_storage.reserve(static_cast<size_t>(count)); content_storage.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto r = static_cast<jstring>(env->GetObjectArrayElement(roles, i));
        auto c = static_cast<jstring>(env->GetObjectArrayElement(contents, i));
        role_storage.push_back(from_java(env, r)); content_storage.push_back(from_java(env, c));
        if (r) env->DeleteLocalRef(r); if (c) env->DeleteLocalRef(c);
    }
    std::vector<llama_chat_message> messages;
    for (size_t i = 0; i < role_storage.size(); ++i) messages.push_back({role_storage[i].c_str(), content_storage[i].c_str()});
    std::string prompt;
    if (!format_prompt(model, messages, prompt)) { error(env, callback, "The model chat template is unsupported by this llama.cpp release."); return; }
    const llama_vocab * vocab = llama_model_get_vocab(model);
    if (!vocab || prompt.size() > static_cast<size_t>(INT32_MAX)) { error(env, callback, "Invalid model vocabulary or prompt."); return; }
    int32_t n_tokens = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
    if (n_tokens == INT32_MIN) { error(env, callback, "Prompt token count overflowed."); return; }
    if (n_tokens < 0) n_tokens = -n_tokens;
    if (n_tokens <= 0) { error(env, callback, "Prompt is empty after tokenization."); return; }
    std::vector<llama_token> prompt_tokens(static_cast<size_t>(n_tokens));
    const int32_t actual = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), prompt_tokens.data(), n_tokens, true, true);
    if (actual < 0) { error(env, callback, "Prompt tokenization failed."); return; }
    prompt_tokens.resize(static_cast<size_t>(actual));
    if (prompt_tokens.size() >= llama_n_ctx(context) - 8U) { error(env, callback, "Conversation exceeds the model context. Start a new chat."); return; }
    // Every request is formatted with the complete visible conversation history.
    // Clear the previous KV cache first so the new full prompt starts at position 0;
    // otherwise successive turns append duplicate history and exhaust the context.
    llama_kv_cache_clear(context);
    if (!decode_tokens(prompt_tokens)) {
        if (stop_requested.load(std::memory_order_relaxed)) complete(env, callback);
        else error(env, callback, "Prompt evaluation failed. Try a smaller model or context.");
        return;
    }
    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!sampler) { error(env, callback, "Sampler initialization failed."); return; }
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(std::clamp(static_cast<float>(top_p), 0.05f, 1.0f), 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(std::clamp(static_cast<float>(temperature), 0.05f, 2.0f)));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    std::vector<llama_token> one(1);
    llama_pos position = static_cast<llama_pos>(prompt_tokens.size());
    bool failed = false;
    for (int generated = 0; generated < 1024 && position < static_cast<llama_pos>(llama_n_ctx(context) - 1U); ++generated) {
        if (stop_requested.load(std::memory_order_relaxed)) break;
        const llama_token next = llama_sampler_sample(sampler, context, -1);
        if (llama_vocab_is_eog(vocab, next)) break;
        char piece[4096];
        const int32_t piece_size = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, true);
        if (piece_size < 0) { error(env, callback, "Token decoding failed."); failed = true; break; }
        if (piece_size > 0) token(env, callback, std::string(piece, static_cast<size_t>(piece_size)));
        one[0] = next;
        llama_batch batch = llama_batch_get_one(one.data(), 1);
        const int result = llama_decode(context, batch);
        if (result != 0) { if (stop_requested.load(std::memory_order_relaxed)) break; error(env, callback, "Generation decode failed: " + std::to_string(result)); failed = true; break; }
        ++position;
    }
    llama_sampler_free(sampler);
    if (!failed) complete(env, callback);
}
