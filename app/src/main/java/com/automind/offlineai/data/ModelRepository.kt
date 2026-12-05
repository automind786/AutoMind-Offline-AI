package com.automind.offlineai.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

 data class ModelEntry(
    val id: String,
    val name: String,
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val sourceUrl: String,
    val addedAt: Long
)

class ModelRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("automind_models", Context.MODE_PRIVATE)
    private val modelsDirectory = File(appContext.filesDir, "models").apply { mkdirs() }

    @Synchronized
    fun all(): List<ModelEntry> {
        val raw = preferences.getString(KEY_MODELS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val model = ModelEntry(
                        id = item.optString("id"),
                        name = item.optString("name"),
                        fileName = item.optString("fileName"),
                        path = item.optString("path"),
                        sizeBytes = item.optLong("sizeBytes"),
                        sourceUrl = item.optString("sourceUrl"),
                        addedAt = item.optLong("addedAt")
                    )
                    if (model.id.isNotBlank() && File(model.path).isFile) add(model)
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun upsert(model: ModelEntry) {
        val current = all().filterNot { it.id == model.id }.toMutableList()
        current.add(model)
        persist(current)
    }

    @Synchronized
    fun remove(id: String): ModelEntry? {
        val current = all()
        val removed = current.firstOrNull { it.id == id } ?: return null
        persist(current.filterNot { it.id == id })
        File(removed.path).delete()
        return removed
    }

    fun activeId(): String? = preferences.getString(KEY_ACTIVE_MODEL, null)

    fun setActiveId(id: String?) {
        preferences.edit().putString(KEY_ACTIVE_MODEL, id).apply()
    }

    fun directory(): File = modelsDirectory

    fun nextDestination(fileName: String): File {
        val safeName = sanitizeFileName(fileName)
        val original = File(modelsDirectory, safeName)
        if (!original.exists()) return original
        val base = safeName.removeSuffix(".gguf")
        return File(modelsDirectory, "$base-${System.currentTimeMillis()}.gguf")
    }

    fun createDownloadedEntry(item: ModelCatalogItem, file: File): ModelEntry {
        return ModelEntry(
            id = item.id,
            name = item.name,
            fileName = file.name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            sourceUrl = item.downloadUrl,
            addedAt = System.currentTimeMillis()
        )
    }

    fun importFromUri(uri: Uri): ModelEntry {
        val displayName = queryDisplayName(uri) ?: "imported-model.gguf"
        if (!displayName.endsWith(".gguf", ignoreCase = true)) {
            throw IOException("Choose a GGUF model file (.gguf).")
        }
        val destination = nextDestination(displayName)
        val partial = File(destination.parentFile, destination.name + ".importing")
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IOException("Android could not open the selected file.")
            input.use { source ->
                partial.outputStream().buffered().use { target -> source.copyTo(target) }
            }
            validateGguf(partial)
            if (!partial.renameTo(destination)) throw IOException("Could not move the imported model into private storage.")
        } catch (error: Exception) {
            partial.delete()
            destination.delete()
            throw error
        }
        val entry = ModelEntry(
            id = UUID.randomUUID().toString(),
            name = displayName.removeSuffix(".gguf").removeSuffix(".GGUF"),
            fileName = destination.name,
            path = destination.absolutePath,
            sizeBytes = destination.length(),
            sourceUrl = "local-import",
            addedAt = System.currentTimeMillis()
        )
        upsert(entry)
        return entry
    }

    fun validateGguf(file: File) {
        if (!file.isFile || file.length() < 4L) throw IOException("The selected file is too small to be a GGUF model.")
        val magic = ByteArray(4)
        file.inputStream().use { input ->
            if (input.read(magic) != 4 || !magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))) {
                throw IOException("This file does not have the GGUF file signature.")
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return cursor.getString(index)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizeFileName(value: String): String {
        val cleaned = value.substringAfterLast('/').substringAfterLast(92.toChar())
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_')
            .ifBlank { "model-${System.currentTimeMillis()}" }
        return if (cleaned.endsWith(".gguf", ignoreCase = true)) cleaned else "$cleaned.gguf"
    }

    private fun persist(models: List<ModelEntry>) {
        val array = JSONArray()
        models.forEach { model ->
            array.put(JSONObject().apply {
                put("id", model.id)
                put("name", model.name)
                put("fileName", model.fileName)
                put("path", model.path)
                put("sizeBytes", model.sizeBytes)
                put("sourceUrl", model.sourceUrl)
                put("addedAt", model.addedAt)
            })
        }
        preferences.edit().putString(KEY_MODELS, array.toString()).apply()
    }

    companion object {
        private const val KEY_MODELS = "model_entries_json"
        private const val KEY_ACTIVE_MODEL = "active_model_id"
    }
}
