package com.automind.offlineai.engine

/** JNI bridge to llama.cpp. Inference stays on-device; no network API is called here. */
object NativeLlama {
    init {
        System.loadLibrary("llama-jni")
    }

    external fun nativeLoadModel(path: String, contextSize: Int, threads: Int): Boolean
    external fun nativeUnloadModel()
    external fun nativeCancelGeneration()
    external fun nativeIsModelLoaded(): Boolean
    external fun nativeGenerate(
        roles: Array<String>,
        contents: Array<String>,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
        enableThinking: Boolean,
        callback: NativeGenerationCallback
    )
}
