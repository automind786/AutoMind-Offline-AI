package com.automind.offlineai.engine

interface NativeGenerationCallback {
    fun onToken(token: String)
    fun onComplete()
    fun onError(message: String)
}
