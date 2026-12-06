package com.automind.offlineai.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Downloads a GGUF file. If the connection drops (common on mobile data) the partial
 * file is kept and the next attempt resumes from where it stopped.
 */
class ModelDownloader(private val repository: ModelRepository) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun partialFor(fileName: String): File {
        val destination = repository.nextDestination(fileName)
        return File(destination.parentFile, destination.name + ".part")
    }

    suspend fun download(
        item: ModelCatalogItem,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit
    ): ModelEntry = suspendCancellableCoroutine { continuation ->
        val destination = repository.nextDestination(item.fileName)
        val partial = File(destination.parentFile, destination.name + ".part")
        val existing = if (partial.isFile) partial.length() else 0L
        val builder = Request.Builder()
            .url(item.downloadUrl)
            .header("User-Agent", "AutoMind-Offline-AI/1.0")
        if (existing > 0L) builder.header("Range", "bytes=$existing-")
        val call = client.newCall(builder.build())
        continuation.invokeOnCancellation { call.cancel() }   // partial file is kept for resume
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, exception: IOException) {
                if (continuation.isActive) continuation.resumeWithException(
                    IOException("Connection lost. Tap Download again to resume from where it stopped.", exception)
                )
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (it.code == 416) {
                            partial.delete()
                            throw IOException("Resume point was invalid. Tap Download again to restart.")
                        }
                        if (!it.isSuccessful) throw IOException("Download failed: HTTP ${it.code}")
                        val body = it.body ?: throw IOException("The server returned an empty file.")
                        val resumed = it.code == 206 && existing > 0L
                        val contentLength = body.contentLength()
                        val total = when {
                            contentLength > 0L && resumed -> existing + contentLength
                            contentLength > 0L -> contentLength
                            else -> item.sizeBytes
                        }
                        var downloaded = if (resumed) existing else 0L
                        var lastSampleBytes = downloaded
                        var lastSampleNanos = System.nanoTime()
                        var speed = 0L
                        body.byteStream().use { input ->
                            FileOutputStream(partial, resumed).buffered().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                                while (true) {
                                    if (!continuation.isActive) { call.cancel(); return }
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                    downloaded += count
                                    val now = System.nanoTime()
                                    val elapsed = now - lastSampleNanos
                                    if (elapsed >= 500_000_000L) {
                                        speed = ((downloaded - lastSampleBytes) * 1_000_000_000L) / elapsed
                                        lastSampleBytes = downloaded
                                        lastSampleNanos = now
                                        onProgress(downloaded, total, speed)
                                    }
                                }
                            }
                        }
                        if (total > 0L && contentLength > 0L && downloaded < total) {
                            throw IOException("Download interrupted. Tap Download again to resume.")
                        }
                        try {
                            repository.validateGguf(partial)
                        } catch (e: IOException) {
                            partial.delete()
                            throw e
                        }
                        if (!partial.renameTo(destination)) {
                            throw IOException("Could not move the downloaded file into model storage.")
                        }
                        val entry = repository.createDownloadedEntry(item, destination)
                        repository.upsert(entry)
                        if (continuation.isActive) continuation.resume(entry) else destination.delete()
                    }
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        })
    }
}
