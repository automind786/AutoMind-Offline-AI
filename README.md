# AutoMind Offline AI v2

Android Studio project: `com.automind.offlineai`. The app is designed for local GGUF inference on ARM64 Android devices. Model files are downloaded/imported by the user; after a model is present, chat inference runs on-device.

## Build in GitHub Actions

The workflow installs JDK 17, Android SDK 34, NDK r26b and CMake 3.22.1, clones llama.cpp tag `b8746`, then runs `gradle assembleDebug --no-daemon --stacktrace` using Gradle 8.7 (no Gradle wrapper JAR required). Download the `AutoMind-Offline-AI-v2-debug-apk` artifact from the Actions run.

## Local build prerequisites

- JDK 17
- Android SDK Platform 34 and Build Tools 34.0.0
- Android NDK 26.1.10909125 and CMake 3.22.1
- Gradle 8.7
- Clone `https://github.com/ggml-org/llama.cpp.git` at tag `b8746` into `app/src/main/cpp/llama.cpp` before building.

Run `gradle assembleDebug --no-daemon --stacktrace`. The ZIP intentionally does not vendor llama.cpp; GitHub Actions fetches the pinned upstream source.

## v4 - smarter, modern, more useful

- **Engine upgrade:** llama.cpp `b8746` (was Jan 2025). Runs Qwen3, Qwen3.5 and Gemma 3 models. CI fails fast with a clear message if the pinned API does not match.
- **Better answers:** each GGUF's own chat template, Hinglish-aware prompts with examples, repetition penalty, Qwen3 thinking switch (Settings > Deep thinking), hidden `<think>` blocks.
- **Modes:** Assistant, Hindi Tutor, Office Writer, Translator, Study Helper, Coder, Custom.
- **Documents:** attach .txt/.md/.csv/.html/.docx and ask questions (offline retrieval of the best passages).
- **Voice:** mic button (Hindi/English) and "Listen" on every reply.
- **Easier start:** last model auto-loads, first-run "Download recommended model" button, RAM-aware recommendation, share chat.
- New catalog: Qwen3 4B Instruct 2507, Qwen3.5 4B, Gemma 3 4B/1B, Qwen3 1.7B.

## v3 fixes (stuck on "Thinking...")

- **Root cause:** Gradle debug builds compiled llama.cpp with `-O0`. Native engine is now always built `Release` (-O3) with NEON dot-product (`armv8.2-a+dotprod`).
- CI now builds two optimised release APKs: `fast` (most phones) and `compat` (very old ARM64 phones without dotprod).
- Uses the chat template stored inside each GGUF (Llama 3, Qwen, Gemma ...) instead of a hard-coded format.
- Prompt is read in chunks with live progress, Stop works instantly, long chats are trimmed to fit the context, KV cache is reused between turns, model is warmed up at load time.
- Model Manager: "Made in India" section (Airavata 7B, Sarvam-1 2B), RAM-fit badges, "Best for your phone" pick, resumable downloads, storage check, repetition penalty.
- Hindi/emoji safe streaming (UTF-8 complete characters only), crash-proof JNI callbacks, thread-safe load/unload.

## Notes

- Only `arm64-v8a` is packaged.
- GGUF model files can require several GB of RAM/storage. `largeHeap` is a request, not a guarantee that the OS will provide memory.
- llama.cpp chat-template support is limited to templates implemented by its C API; arbitrary Jinja templates are not guaranteed.
- The debug build is unsigned for Play Store release. Create a protected release-signing configuration before publishing.


## Audit fixes included in this audited package

- Clear the llama.cpp KV cache before each request because each request is formatted from the full visible conversation history. This prevents earlier turns from being appended twice in the same context.
- Add per-session delete controls and prevent switching/creating chats during active generation so callbacks cannot write a response into a different selected session.
- Add regenerate-last-response and editable context-size settings (512–8192 tokens). Context/thread changes take effect after reloading the model.
- Validate the `GGUF` magic signature for downloaded and imported files; imports use a temporary file and clean up on copy/validation failure.
- CI checks the exact pinned llama.cpp header declarations, including `llama_model_chat_template(const struct llama_model * model)` (one argument in tag `b8746`) and `llama_batch_get_one(llama_token * tokens, int32_t n_tokens)` (two arguments).

## Verification limits

Static checks do not prove a successful Android build or runtime inference. The project must still pass its GitHub Actions ARM64 NDK build and be exercised on a physical Android device with a real GGUF model. `android:largeHeap` is only a request to Android and cannot guarantee sufficient RAM; model compatibility and memory requirements depend on the device and model.
