#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include <algorithm>
#include <utility>
#include <exception>
#include <android/log.h>
#include "llama.h"

#define TAG "AutoMindNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// ---------------------------------------------------------------------------
// Global engine state. g_mutex serialises load / unload / generate so a model
// can never be freed while a response is still being produced.
// ---------------------------------------------------------------------------
static struct llama_model*   g_model = nullptr;
static struct llama_context* g_ctx   = nullptr;
static std::atomic<bool>     g_stop_requested(false);
static std::mutex            g_mutex;
static bool                  g_backend_ready = false;
// Tokens currently stored in the KV cache (prompt + generated). Lets the next
// turn skip re-reading the part of the conversation that did not change.
static std::vector<llama_token> g_cached;

static const int PREFILL_CHUNK = 128;   // small chunks => progress + instant Stop

static void llama_log_to_android(enum ggml_log_level level, const char* text, void*) {
    if (level >= GGML_LOG_LEVEL_ERROR) __android_log_print(ANDROID_LOG_ERROR, "llama", "%s", text);
}

static void kv_clear() { if (g_ctx) llama_memory_clear(llama_get_memory(g_ctx), true); }
static bool kv_seq_rm(int from_pos) { return llama_memory_seq_rm(llama_get_memory(g_ctx), 0, (llama_pos)from_pos, -1); }

static void cleanup_engine() {
    g_cached.clear();
    if (g_ctx)   { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

// ---------------------------------------------------------------------------
// UTF-8 helpers. A token can end in the middle of a multi-byte character
// (very common for Hindi / emoji). Passing half a character to JNI crashes or
// garbles the text, so we only ever hand complete characters to Java.
// ---------------------------------------------------------------------------
static size_t utf8_complete_prefix(const std::string& s) {
    const size_t n = s.size();
    size_t i = n;
    for (int back = 0; i > 0 && back < 4; back++) {
        const unsigned char c = (unsigned char)s[i - 1];
        if ((c & 0xC0) == 0x80) { i--; continue; }          // continuation byte
        size_t need = 1;
        if      ((c & 0x80) == 0x00) need = 1;
        else if ((c & 0xE0) == 0xC0) need = 2;
        else if ((c & 0xF0) == 0xE0) need = 3;
        else if ((c & 0xF8) == 0xF0) need = 4;
        const size_t have = n - (i - 1);
        return (have < need) ? (i - 1) : n;
    }
    return n;
}

// ---------------------------------------------------------------------------
// Chat template. The previous version hard-coded "<|user|>" tags which only
// suit a few models; Llama 3 / Qwen / Gemma then produce garbage or never
// stop. We now use the template stored inside the GGUF file itself.
// ---------------------------------------------------------------------------
template <typename C>
static auto apply_tmpl(int, const struct llama_model*, const char* t, const C* c, size_t n, bool a, char* b, int32_t l)
    -> decltype(llama_chat_apply_template(t, c, n, a, b, l)) {
    return llama_chat_apply_template(t, c, n, a, b, l);
}
template <typename C>
static auto apply_tmpl(long, const struct llama_model* m, const char* t, const C* c, size_t n, bool a, char* b, int32_t l)
    -> decltype(llama_chat_apply_template(m, t, c, n, a, b, l)) {
    return llama_chat_apply_template(m, t, c, n, a, b, l);
}

typedef std::vector<std::pair<std::string, std::string>> Chat;

static std::string model_template() {
    std::vector<char> buf(16384);
    int32_t n = llama_model_meta_val_str(g_model, "tokenizer.chat_template", buf.data(), buf.size());
    if (n > 0 && (size_t)n < buf.size()) return std::string(buf.data(), (size_t)n);
    if (n > 0) {
        buf.resize((size_t)n + 1);
        n = llama_model_meta_val_str(g_model, "tokenizer.chat_template", buf.data(), buf.size());
        if (n > 0) return std::string(buf.data(), (size_t)n);
    }
    return "";
}

static bool build_prompt(const Chat& msgs, const std::string& model_tmpl, bool enable_thinking, std::string& out) {
    std::vector<llama_chat_message> chat;
    chat.reserve(msgs.size());
    size_t total = 0;
    for (const auto& m : msgs) {
        llama_chat_message cm;
        cm.role = m.first.c_str();
        cm.content = m.second.c_str();
        chat.push_back(cm);
        total += m.second.size() + m.first.size() + 64;
    }
    // Unknown-but-present templates are almost always ChatML-like; templates that are missing
    // entirely belong to older models (Zephyr-style "<|user|>" tags).
    const char* candidates[2] = { model_tmpl.empty() ? nullptr : model_tmpl.c_str(), model_tmpl.empty() ? "zephyr" : "chatml" };
    for (const char* tmpl : candidates) {
        if (!tmpl) continue;
        std::vector<char> buf(total * 2 + 2048);
        int32_t n = apply_tmpl(0, g_model, tmpl, chat.data(), chat.size(), true, buf.data(), (int32_t)buf.size());
        if (n > (int32_t)buf.size()) {
            buf.resize((size_t)n + 1);
            n = apply_tmpl(0, g_model, tmpl, chat.data(), chat.size(), true, buf.data(), (int32_t)buf.size());
        }
        if (n >= 0) {
            out.assign(buf.data(), (size_t)n);
            // Qwen3 / Qwen3.5 "hybrid thinking" models: an empty think block switches reasoning off
            // (the official way). Without this they spend minutes "thinking" before answering.
            if (!enable_thinking && model_tmpl.find("enable_thinking") != std::string::npos) {
                out += "<think>\n\n</think>\n\n";
            }
            return true;
        }
    }
    return false;
}

static bool tokenize_text(const std::string& text, std::vector<llama_token>& out) {
    const struct llama_vocab* vocab = llama_model_get_vocab(g_model);
    int n = llama_tokenize(vocab, text.c_str(), (int32_t)text.size(), nullptr, 0, true, true);
    if (n < 0) n = -n;
    if (n <= 0) return false;
    out.assign((size_t)n, 0);
    int r = llama_tokenize(vocab, text.c_str(), (int32_t)text.size(), out.data(), (int32_t)out.size(), true, true);
    if (r < 0) return false;
    out.resize((size_t)r);
    // Some templates already contain BOS; never feed it twice.
    if (out.size() >= 2 && out[0] == out[1]) out.erase(out.begin());
    return !out.empty();
}

// Repetition penalty keeps small models from looping. The signature changed between
// llama.cpp releases; use it only if the pinned version has the 4-argument form.
template <typename V>
static auto make_penalties(int, V n) -> decltype(llama_sampler_init_penalties(n, 1.1f, 0.0f, 0.0f)) {
    return llama_sampler_init_penalties(n, 1.1f, 0.0f, 0.0f);
}
template <typename V>
static struct llama_sampler* make_penalties(long, V) { return nullptr; }

static bool decode_chunk(llama_batch& batch, const llama_token* toks, int n, int pos0) {
    batch.n_tokens = n;
    for (int i = 0; i < n; i++) {
        batch.token[i]    = toks[i];
        batch.pos[i]      = pos0 + i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i]   = (i == n - 1) ? 1 : 0;
    }
    return llama_decode(g_ctx, batch) == 0;
}

struct BatchGuard {
    llama_batch b;
    explicit BatchGuard(int n) : b(llama_batch_init(n, 0, 1)) {}
    ~BatchGuard() { llama_batch_free(b); }
};

// ---------------------------------------------------------------------------
// JNI: load / unload / state
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jboolean JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeLoadModel(
    JNIEnv* env, jobject, jstring jpath, jint n_ctx, jint n_threads) {

    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        cleanup_engine();
        if (!g_backend_ready) {
            llama_log_set(llama_log_to_android, nullptr);
            llama_backend_init();
            g_backend_ready = true;
        }

        const char* path = env->GetStringUTFChars(jpath, nullptr);
        if (!path) return JNI_FALSE;
        LOGI("Loading GGUF model: %s", path);

        struct llama_model_params mparams = llama_model_default_params();
        mparams.n_gpu_layers = 0;
        mparams.use_mmap = true;
        g_model = llama_model_load_from_file(path, mparams);
        env->ReleaseStringUTFChars(jpath, path);

        if (!g_model) { LOGE("Failed to load model from file"); return JNI_FALSE; }

        const int threads = (n_threads > 0) ? n_threads : 4;
        struct llama_context_params cparams = llama_context_default_params();
        cparams.n_ctx           = (n_ctx > 0) ? (uint32_t)n_ctx : 2048;
        cparams.n_batch         = 512;
        cparams.n_ubatch        = 512;
        cparams.n_threads       = threads;
        cparams.n_threads_batch = threads;

        g_ctx = llama_init_from_model(g_model, cparams);
        if (!g_ctx) {
            LOGE("Failed to create llama context (not enough RAM for this context size?)");
            llama_model_free(g_model);
            g_model = nullptr;
            return JNI_FALSE;
        }

        // Warm-up: touches every weight page once now (while the UI shows
        // "Loading model") so the first real reply does not freeze on
        // "Thinking...".
        {
            std::vector<llama_token> w;
            if (tokenize_text("Hello", w)) {
                BatchGuard bg(512);
                decode_chunk(bg.b, w.data(), (int)std::min<size_t>(w.size(), 64), 0);
            }
            kv_clear();
            g_cached.clear();
        }

        LOGI("Model and context ready (ctx=%d, threads=%d)", (int)cparams.n_ctx, threads);
        return JNI_TRUE;
    } catch (const std::exception& e) {
        LOGE("Load failed: %s", e.what());
        cleanup_engine();
        return JNI_FALSE;
    } catch (...) {
        cleanup_engine();
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeUnloadModel(JNIEnv*, jobject) {
    g_stop_requested.store(true);                 // let a running reply end quickly
    std::lock_guard<std::mutex> lock(g_mutex);
    cleanup_engine();
}

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeCancelGeneration(JNIEnv*, jobject) {
    g_stop_requested.store(true);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeIsModelLoaded(JNIEnv*, jobject) {
    return (g_ctx != nullptr && g_model != nullptr) ? JNI_TRUE : JNI_FALSE;
}

// ---------------------------------------------------------------------------
// JNI: generate
// ---------------------------------------------------------------------------
struct Callbacks {
    JNIEnv* env;
    jobject cb;
    jmethodID on_bytes, on_progress, on_complete, on_error;

    bool alive() { if (env->ExceptionCheck()) { env->ExceptionClear(); return false; } return true; }

    bool bytes(const std::string& s) {
        if (s.empty()) return true;
        jbyteArray arr = env->NewByteArray((jsize)s.size());
        if (!arr) return false;
        env->SetByteArrayRegion(arr, 0, (jsize)s.size(), reinterpret_cast<const jbyte*>(s.data()));
        env->CallVoidMethod(cb, on_bytes, arr);
        env->DeleteLocalRef(arr);
        return alive();
    }
    void progress(int done, int total) { env->CallVoidMethod(cb, on_progress, (jint)done, (jint)total); alive(); }
    void complete() { env->CallVoidMethod(cb, on_complete); alive(); }
    void error(const char* msg) {
        jstring j = env->NewStringUTF(msg);
        env->CallVoidMethod(cb, on_error, j);
        if (j) env->DeleteLocalRef(j);
        alive();
    }
};

extern "C" JNIEXPORT void JNICALL
Java_com_automind_offlineai_engine_NativeLlama_nativeGenerate(
    JNIEnv* env, jobject,
    jobjectArray roles, jobjectArray contents,
    jfloat temperature, jfloat top_p, jint max_tokens, jboolean enable_thinking, jobject callback) {

    jclass cb_class = env->GetObjectClass(callback);
    Callbacks cb;
    cb.env = env;
    cb.cb = callback;
    cb.on_bytes    = env->GetMethodID(cb_class, "onTokenBytes", "([B)V");
    cb.on_progress = env->GetMethodID(cb_class, "onPromptProgress", "(II)V");
    cb.on_complete = env->GetMethodID(cb_class, "onComplete", "()V");
    cb.on_error    = env->GetMethodID(cb_class, "onError", "(Ljava/lang/String;)V");
    if (!cb.on_bytes || !cb.on_progress || !cb.on_complete || !cb.on_error) { env->ExceptionClear(); return; }

    g_stop_requested.store(false);
    std::lock_guard<std::mutex> lock(g_mutex);

    if (!g_ctx || !g_model) { cb.error("Model is not loaded. Load a model first."); return; }

    try {
        // ---- collect messages -------------------------------------------
        Chat msgs;
        const jsize count = env->GetArrayLength(roles);
        for (jsize i = 0; i < count; i++) {
            jstring r = (jstring)env->GetObjectArrayElement(roles, i);
            jstring c = (jstring)env->GetObjectArrayElement(contents, i);
            const char* rs = env->GetStringUTFChars(r, nullptr);
            const char* cs = env->GetStringUTFChars(c, nullptr);
            std::string role(rs ? rs : ""), content(cs ? cs : "");
            if (rs) env->ReleaseStringUTFChars(r, rs);
            if (cs) env->ReleaseStringUTFChars(c, cs);
            env->DeleteLocalRef(r);
            env->DeleteLocalRef(c);
            if (content.empty() && role == "assistant") continue;
            msgs.emplace_back(role, content);
        }
        if (msgs.empty()) { cb.error("Nothing to answer."); return; }

        // ---- build prompt and make it fit the context window --------------
        const int n_ctx = (int)llama_n_ctx(g_ctx);
        const int want  = std::max((int)max_tokens, 64);
        const int reserve = std::min(want, n_ctx / 2);
        const std::string tmpl = model_template();

        std::vector<llama_token> tokens;
        while (true) {
            std::string prompt;
            if (!build_prompt(msgs, tmpl, enable_thinking == JNI_TRUE, prompt)) { cb.error("This model's chat template is not supported."); return; }
            if (!tokenize_text(prompt, tokens)) { cb.error("Could not read the message (tokenizer failed)."); return; }
            if ((int)tokens.size() + reserve <= n_ctx) break;

            const size_t first = (msgs[0].first == "system") ? 1 : 0;   // keep system prompt
            if (msgs.size() - first <= 1) {
                cb.error("Message is too long for the context size. Increase 'Context size' in Settings and reload the model.");
                return;
            }
            msgs.erase(msgs.begin() + first);                         // forget the oldest turn
            if (msgs.size() - first > 1 && msgs[first].first == "assistant") msgs.erase(msgs.begin() + first);
        }
        const int n_predict = std::max(1, std::min(want, n_ctx - (int)tokens.size() - 1));

        // ---- reuse the part of the KV cache that is still valid -----------
        size_t n_keep = 0;
        const size_t limit = std::min(g_cached.size(), tokens.size() - 1);
        while (n_keep < limit && g_cached[n_keep] == tokens[n_keep]) n_keep++;
        if (n_keep == 0) {
            kv_clear();
        } else if (n_keep < g_cached.size()) {
            if (!kv_seq_rm((int)n_keep)) {
                kv_clear();
                n_keep = 0;
            }
        }
        g_cached.resize(n_keep);

        // ---- read the prompt in small chunks (progress + cancellable) -----
        BatchGuard bg(512);
        const int total = (int)tokens.size();
        int done = (int)n_keep;
        cb.progress(done, total);
        while (done < total) {
            if (g_stop_requested.load()) { cb.complete(); return; }
            const int n = std::min(PREFILL_CHUNK, total - done);
            if (!decode_chunk(bg.b, tokens.data() + done, n, done)) {
                kv_clear(); g_cached.clear();
                cb.error("The model failed while reading the message (out of memory?). Try a smaller model or context size.");
                return;
            }
            g_cached.insert(g_cached.end(), tokens.begin() + done, tokens.begin() + done + n);
            done += n;
            cb.progress(done, total);
        }

        // ---- sampler -------------------------------------------------------
        struct llama_sampler* smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (struct llama_sampler* pen = make_penalties(0, (int32_t)64)) llama_sampler_chain_add(smpl, pen);
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(top_p > 0.05f ? top_p : 0.9f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_min_p(0.05f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature > 0.05f ? temperature : 0.7f));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

        const struct llama_vocab* vocab = llama_model_get_vocab(g_model);
        std::string pending;
        int pos = total;
        bool failed = false;

        for (int i = 0; i < n_predict && !g_stop_requested.load(); i++) {
            llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
            if (llama_vocab_is_eog(vocab, tok)) break;
            llama_sampler_accept(smpl, tok);

            char buf[256];
            int n = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, false);
            if (n < 0) {
                std::vector<char> big((size_t)(-n) + 1);
                n = llama_token_to_piece(vocab, tok, big.data(), (int32_t)big.size(), 0, false);
                if (n > 0) pending.append(big.data(), (size_t)n);
            } else if (n > 0) {
                pending.append(buf, (size_t)n);
            }

            const size_t ok = utf8_complete_prefix(pending);
            if (ok > 0) {
                if (!cb.bytes(pending.substr(0, ok))) { break; }   // Java side threw => stop
                pending.erase(0, ok);
            }

            if (!decode_chunk(bg.b, &tok, 1, pos)) { failed = true; break; }
            g_cached.push_back(tok);
            pos++;
        }

        llama_sampler_free(smpl);
        if (failed) {
            kv_clear(); g_cached.clear();
            cb.error("The model stopped unexpectedly while writing the reply.");
            return;
        }
        cb.complete();
    } catch (const std::exception& e) {
        LOGE("Generate failed: %s", e.what());
        if (g_ctx) kv_clear();
        g_cached.clear();
        cb.error("Out of memory or internal error. Try a smaller model.");
    } catch (...) {
        if (g_ctx) kv_clear();
        g_cached.clear();
        cb.error("Internal error while generating.");
    }
}
