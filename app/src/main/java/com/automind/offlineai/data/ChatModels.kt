package com.automind.offlineai.data

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class ChatSession(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
    val updatedAt: Long
)

data class DownloadProgress(
    val modelName: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long = 0L
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}
