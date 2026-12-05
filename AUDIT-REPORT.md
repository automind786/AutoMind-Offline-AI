# AutoMind Offline AI v2 — Audit Notes

## Fixes applied in this audited package

1. **Native multi-turn context:** clear llama.cpp's KV cache before decoding each request because the Kotlin layer sends the full visible conversation history each time. This prevents prior turn tokens from being appended twice to the old cache.
2. **Pinned native API contract:** CI checks the llama.cpp `b4510` declarations for `llama_batch_get_one`, `llama_model_get_vocab`, `llama_tokenize`, `llama_sampler_chain_init`, `llama_chat_apply_template`, and `llama_model_chat_template`. In this tag, `llama_model_chat_template` takes one model pointer argument and `llama_batch_get_one` takes a token pointer plus token count.
3. **GGUF validation:** downloaded and SAF-imported files must start with the `GGUF` magic bytes. Imports use a temporary file and clean up partial copies after failure.
4. **Chat lifecycle:** added chat deletion and last-response regeneration. New-chat/session switching is disabled during active generation to avoid an in-flight JNI callback writing into another selected session.
5. **Settings:** added a context-size setting (512–8192 tokens); thread/context changes are applied on the next model load.
6. **Downloader progress:** uses catalog size as a display fallback if the HTTP response omits Content-Length, without treating that estimate as an authoritative completeness check.
7. **CI preflight:** added `scripts/verify_project.py` and runs it before the Android build.

## Checks performed in this environment

- ZIP archive test and content listing.
- XML parsing for all Android XML resources.
- YAML parsing of the GitHub Actions workflow.
- Static project invariant checks via `scripts/verify_project.py`.
- Pinned llama.cpp `b4510` C API declaration review against the upstream tagged `include/llama.h`.

## Not certified yet

This environment has no Android SDK, Android NDK, Gradle installation, or connected Android device. Therefore a full `gradle assembleDebug`, CMake/NDK compilation, install test, real-model load, generation, cancellation, hot-swap, and low-memory stress test have **not** been run here. The first GitHub Actions run and physical-device test remain mandatory before calling this release-ready. The `largeHeap` manifest flag is only a request to Android; it cannot guarantee RAM availability.
