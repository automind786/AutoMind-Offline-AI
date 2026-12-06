package com.automind.offlineai.engine

/** Called from the native thread. Keep implementations fast and non-throwing. */
interface NativeGenerationCallback {
    /** How much of the prompt the model has read so far (before the first word appears). */
    fun onPromptProgress(processed: Int, total: Int)

    /** UTF-8 bytes of one or more complete characters. */
    fun onTokenBytes(bytes: ByteArray)

    fun onComplete()
    fun onError(message: String)
}
