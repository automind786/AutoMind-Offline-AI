package com.automind.offlineai.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ModelDownloader(private val repository: ModelRepository) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    suspend fun download(
        item: ModelCatalogItem,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit
    ): ModelEntry = suspendCancellableCoroutine { continuation ->
        val destination = repository.nextDestination(item.fileName)
        val partial = File(destination.parentFile, destination.name + ".part")
        val request = Request.Builder()
            .url(item.downloadUrl)
            .header("User-Agent", "AutoMind-Offline-AI/1.0")
            .build()
        val call = client.newCall(request)
        continuation.invokeOnCancellation {
            call.cancel()
            partial.delete()
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, exception: IOException) {
                partial.delete()
                if (continuation.isActive) continuation.resumeWithException(exception)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) throw IOException("Download failed: HTTP ${it.code}")
                        val body = it.body ?: throw IOException("The server returned an empty file.")
                        val contentLength = body.contentLength()
                        val total = if (contentLength > 0L) contentLength else item.sizeBytes
                        var downloaded = 0L
                        var lastSampleBytes = 0L
                        var lastSampleNanos = System.nanoTime()
                        body.byteStream().use { input ->
                            partial.outputStream().buffered().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                                while (true) {
                                    if (!continuation.isActive) {
                                        call.cancel()
                                        partial.delete()
                                        return
                                    }
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                    downloaded += count
                                    val now = System.nanoTime()
                                    val elapsed = now - lastSampleNanos
                                    var speed = 0L
                                    if (elapsed >= 500_000_000L) {
                                        speed = ((downloaded - lastSampleBytes) * 1_000_000_000L) / elapsed
                                        lastSampleBytes = downloaded
                                        lastSampleNanos = now
                                    }
                                    onProgress(downloaded, total, speed)
                                }
                            }
                        }
                        if (downloaded < 4L) throw IOException("The downloaded file is too small to be a GGUF model.")
                        repository.validateGguf(partial)
                        if (contentLength > 0L && downloaded != contentLength) {
                            throw IOException("Download was incomplete ($downloaded of $contentLength bytes).")
                        }
                        if (!partial.renameTo(destination)) {
                            throw IOException("Could not move the downloaded file into model storage.")
                        }
                        val entry = repository.createDownloadedEntry(item, destination)
                        repository.upsert(entry)
                        if (continuation.isActive) continuation.resume(entry)
                        else destination.delete()
                    }
                } catch (error: Exception) {
                    partial.delete()
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        })
    }
}
