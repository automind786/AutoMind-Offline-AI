package com.automind.offlineai

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.automind.offlineai.BuildConfig
import com.automind.offlineai.data.ChatMessage
import com.automind.offlineai.data.ChatModes
import com.automind.offlineai.data.DocumentTools
import com.automind.offlineai.data.ThinkFilter
import com.automind.offlineai.data.ChatSession
import com.automind.offlineai.data.DownloadProgress
import com.automind.offlineai.data.ModelCatalog
import com.automind.offlineai.data.ModelCatalogItem
import com.automind.offlineai.data.ModelDownloader
import com.automind.offlineai.data.ModelEntry
import com.automind.offlineai.data.ModelRepository
import com.automind.offlineai.engine.NativeGenerationCallback
import com.automind.offlineai.engine.NativeLlama
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

const val DEFAULT_SYSTEM_PROMPT = "You are AutoMind, a helpful offline assistant. Reply in the same language the user writes in (Hindi, Hinglish or English). Be clear, accurate and concise. Never invent facts, dates, figures or legal rules; if you are not sure, say so. Ask one short follow-up question only when essential information is missing."

private const val MAX_REPLY_TOKENS = 1024
private const val MAX_REPLY_TOKENS_THINKING = 2048

data class AutoMindUiState(
    val sessions: List<ChatSession> = emptyList(),
    val selectedSessionId: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val models: List<ModelEntry> = emptyList(),
    val activeModelId: String? = null,
    val isGenerating: Boolean = false,
    val isModelLoading: Boolean = false,
    val loadingModelId: String? = null,
    val downloadProgress: DownloadProgress? = null,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val temperature: Float = 0.6f,
    val threads: Int = 4,
    val contextSize: Int = 2048,
    val modeId: String = "assistant",
    val userProfile: String = "",
    val deepThinking: Boolean = false,
    val speechLang: String = "hi-IN",
    val isReasoning: Boolean = false,
    val attachedDocName: String? = null,
    val tokensPerSecond: Float = 0f,
    val promptProcessed: Int = 0,
    val promptTotal: Int = 0,
    val statusMessage: String = "Offline engine ready. Load a GGUF model to begin."
) {
    val activeModel: ModelEntry?
        get() = models.firstOrNull { it.id == activeModelId }
}

class AutoMindViewModel(application: Application) : AndroidViewModel(application) {
    private val modelRepository = ModelRepository(application)
    private val downloader = ModelDownloader(modelRepository)
    private val settings = application.getSharedPreferences("automind_settings", 0)
    private val sessionPreferences = application.getSharedPreferences("automind_sessions", 0)
    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<AutoMindUiState> = _uiState.asStateFlow()
    private var downloadJob: Job? = null

    private var docChunks: List<String> = emptyList()

    init {
        // Native state never survives process death; do not advertise a persisted ID as loaded.
        modelRepository.setActiveId(null)
        // Reload the model used last time so the app is ready to chat as soon as it opens.
        val lastId = settings.getString("last_model_id", null)
        if (lastId != null) {
            modelRepository.all().firstOrNull { it.id == lastId && java.io.File(it.path).isFile }?.let { loadModel(it) }
        }
    }

    private fun totalRamBytes(): Long = runCatching {
        val am = getApplication<Application>().getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }.getOrDefault(0L)

    private fun initialState(): AutoMindUiState {
        val sessions = readSessions().ifEmpty {
            listOf(ChatSession(UUID.randomUUID().toString(), "New chat", emptyList(), System.currentTimeMillis()))
        }
        val current = sessions.maxByOrNull { it.updatedAt } ?: sessions.first()
        return AutoMindUiState(
            sessions = sessions.sortedByDescending { it.updatedAt },
            selectedSessionId = current.id,
            messages = current.messages,
            models = modelRepository.all(),
            systemPrompt = settings.getString("system_prompt", DEFAULT_SYSTEM_PROMPT) ?: DEFAULT_SYSTEM_PROMPT,
            temperature = settings.getFloat("temperature", 0.6f).coerceIn(0.1f, 1.5f),
            threads = settings.getInt("threads", defaultThreads()).coerceIn(1, 8),
            contextSize = settings.getInt("context_size", if (totalRamBytes() >= 5_500_000_000L) 4096 else 2048).coerceIn(512, 8192),
            modeId = settings.getString("mode_id", "assistant") ?: "assistant",
            userProfile = settings.getString("user_profile", "") ?: "",
            deepThinking = settings.getBoolean("deep_thinking", false),
            speechLang = settings.getString("speech_lang", "hi-IN") ?: "hi-IN"
        )
    }

    private fun defaultThreads(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 6)

    private fun cpuSupportsDotProd(): Boolean =
        runCatching { java.io.File("/proc/cpuinfo").readText().contains("asimddp") }.getOrDefault(true)

    override fun onCleared() {
        runCatching { NativeLlama.nativeCancelGeneration() }
        super.onCleared()
    }

    fun newChat() {
        docChunks = emptyList()
        val newSession = ChatSession(UUID.randomUUID().toString(), "New chat", emptyList(), System.currentTimeMillis())
        val sessions = listOf(newSession) + _uiState.value.sessions
        _uiState.update { it.copy(sessions = sessions, selectedSessionId = newSession.id, messages = emptyList(), attachedDocName = null, statusMessage = "New offline chat") }
        persistSessions(sessions)
    }

    fun selectSession(id: String) {
        val selected = _uiState.value.sessions.firstOrNull { it.id == id } ?: return
        _uiState.update { it.copy(selectedSessionId = selected.id, messages = selected.messages, statusMessage = "Chat restored from this device") }
    }

    fun deleteSession(id: String) {
        val current = _uiState.value
        if (current.isGenerating && current.selectedSessionId == id) {
            _uiState.update { it.copy(statusMessage = "Stop the current response before deleting this chat.") }
            return
        }
        val remaining = current.sessions.filterNot { it.id == id }
        val replacement = remaining.firstOrNull() ?: ChatSession(
            UUID.randomUUID().toString(), "New chat", emptyList(), System.currentTimeMillis()
        )
        val nextSessions = if (remaining.isEmpty()) listOf(replacement) else remaining
        val selected = if (current.selectedSessionId == id) replacement else nextSessions.firstOrNull { it.id == current.selectedSessionId } ?: replacement
        _uiState.update {
            it.copy(
                sessions = nextSessions,
                selectedSessionId = selected.id,
                messages = selected.messages,
                statusMessage = "Chat deleted from this device."
            )
        }
        persistSessions(nextSessions)
    }

    fun sendMessage(rawText: String) {
        val prompt = rawText.trim()
        if (prompt.isEmpty()) return
        val snapshot = _uiState.value
        if (snapshot.isGenerating) return
        val model = snapshot.activeModel
        if (model == null || !java.io.File(model.path).isFile) {
            _uiState.update { it.copy(statusMessage = "Open Model Manager and load a GGUF model first.") }
            return
        }

        val userMessage = ChatMessage(UUID.randomUUID().toString(), "user", prompt)
        val assistantMessage = ChatMessage(UUID.randomUUID().toString(), "assistant", "")
        val conversation = snapshot.messages + userMessage
        val updatedMessages = conversation + assistantMessage
        _uiState.update {
            it.copy(messages = updatedMessages, isGenerating = true, tokensPerSecond = 0f, statusMessage = "Generating locally…")
        }
        persistCurrentMessages(updatedMessages)

        val history = conversation.filter { it.content.isNotBlank() && !it.content.startsWith("⚠️") }.takeLast(30)
        val systemText = buildSystemPrompt(snapshot, prompt)
        val temperature = minOf(snapshot.temperature, ChatModes.byId(snapshot.modeId).maxTemperature)
        val roles = ArrayList<String>(history.size + 1).apply {
            add("system")
            history.forEach { add(if (it.role == "assistant") "assistant" else "user") }
        }
        val contents = ArrayList<String>(history.size + 1).apply {
            add(systemText)
            history.forEach { add(it.content) }
        }
        _uiState.update { it.copy(promptProcessed = 0, promptTotal = 0) }

        viewModelScope.launch(Dispatchers.IO) {
            val pending = StringBuilder()
            var emittedChunks = 0
            var firstTokenAt = 0L
            var lastFlush = 0L
            var finished = false

            val raw = StringBuilder()

            fun publish(final: Boolean) {
                val result = ThinkFilter.filter(raw.toString(), final)
                val visible = if (final) result.visible.trim() else result.visible.trimStart()
                _uiState.update { state ->
                    val changed = state.messages.toMutableList()
                    val idx = changed.indexOfLast { it.id == assistantMessage.id }
                    if (idx >= 0 && changed[idx].content != visible) changed[idx] = changed[idx].copy(content = visible)
                    state.copy(messages = changed, isReasoning = result.reasoning && !final)
                }
            }

            fun flush(force: Boolean) {
                if (pending.isEmpty()) return
                val now = SystemClock.elapsedRealtime()
                if (!force && now - lastFlush < 40L) return
                lastFlush = now
                raw.append(pending)
                pending.setLength(0)
                val elapsed = (now - firstTokenAt).coerceAtLeast(1L)
                val speed = if (emittedChunks > 1) (emittedChunks - 1) * 1000f / elapsed.toFloat() else 0f
                publish(false)
                _uiState.update { it.copy(tokensPerSecond = speed) }
            }

            fun end(status: String, error: String? = null) {
                if (finished) return
                finished = true
                flush(true)
                publish(true)
                _uiState.update { state ->
                    val changed = state.messages.toMutableList()
                    val idx = changed.indexOfLast { it.id == assistantMessage.id }
                    if (idx >= 0) {
                        val old = changed[idx].content.trimEnd()
                        val newText = when {
                            error != null && old.isBlank() -> "⚠️ $error"
                            error != null -> "$old\n\n⚠️ $error"
                            old.isBlank() -> "No reply was generated. Try rephrasing, or pick a different model."
                            else -> old
                        }
                        changed[idx] = changed[idx].copy(content = newText)
                    }
                    state.copy(messages = changed, isGenerating = false, isReasoning = false, promptProcessed = 0, promptTotal = 0, statusMessage = error ?: status)
                }
                persistCurrentMessages(_uiState.value.messages)
            }

            try {
                NativeLlama.nativeGenerate(
                    roles.toTypedArray(),
                    contents.toTypedArray(),
                    temperature,
                    0.9f,
                    if (snapshot.deepThinking) MAX_REPLY_TOKENS_THINKING else MAX_REPLY_TOKENS,
                    snapshot.deepThinking,
                    object : NativeGenerationCallback {
                        override fun onPromptProgress(processed: Int, total: Int) {
                            _uiState.update { it.copy(promptProcessed = processed, promptTotal = total) }
                        }

                        override fun onTokenBytes(bytes: ByteArray) {
                            if (firstTokenAt == 0L) firstTokenAt = SystemClock.elapsedRealtime()
                            emittedChunks += 1
                            pending.append(String(bytes, Charsets.UTF_8))
                            flush(false)
                        }

                        override fun onComplete() = end("Generation complete")

                        override fun onError(message: String) =
                            end("Error", message.ifBlank { "Native inference failed." })
                    }
                )
                end("Generation complete")   // safety net if native returned without a callback
            } catch (error: Throwable) {
                end("Error", error.message ?: "The native engine could not start.")
            }
        }
    }

    fun stopGeneration() {
        runCatching { NativeLlama.nativeCancelGeneration() }
        _uiState.update { it.copy(statusMessage = "Stopping generation…") }
    }

    fun regenerateLastResponse() {
        val current = _uiState.value
        if (current.isGenerating) return
        val lastUserIndex = current.messages.indexOfLast { it.role == "user" && it.content.isNotBlank() }
        if (lastUserIndex < 0) return
        val prompt = current.messages[lastUserIndex].content
        val priorMessages = current.messages.take(lastUserIndex)
        _uiState.update { it.copy(messages = priorMessages) }
        persistCurrentMessages(priorMessages)
        sendMessage(prompt)
    }

    fun loadModel(model: ModelEntry) {
        if (_uiState.value.isModelLoading) return
        if (_uiState.value.isGenerating) {
            _uiState.update { it.copy(statusMessage = "Stop the current reply before switching models.") }
            return
        }
        if (BuildConfig.REQUIRES_DOTPROD && !cpuSupportsDotProd()) {
            _uiState.update { it.copy(statusMessage = "This phone's CPU is too old for the fast build. Install the 'compat' APK instead.") }
            return
        }
        _uiState.update { it.copy(isModelLoading = true, loadingModelId = model.id, statusMessage = "Releasing previous model memory…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                runCatching { NativeLlama.nativeCancelGeneration() }
                runCatching { NativeLlama.nativeUnloadModel() }
                _uiState.update { it.copy(statusMessage = "Loading ${model.name}… (first load can take up to a minute)") }
                val loaded = NativeLlama.nativeLoadModel(model.path, _uiState.value.contextSize, _uiState.value.threads)
                if (loaded) {
                    modelRepository.setActiveId(model.id)
                    settings.edit().putString("last_model_id", model.id).apply()
                    val memInfo = android.app.ActivityManager.MemoryInfo().also {
                        (getApplication<Application>().getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it)
                    }
                    val heavy = memInfo.totalMem > 0 && model.sizeBytes > memInfo.totalMem * 0.5
                    val note = if (heavy) " ⚠ Big model for this phone — replies may be slow; try a smaller one." else " Chat works offline."
                    _uiState.update {
                        it.copy(activeModelId = model.id, isModelLoading = false, loadingModelId = null, statusMessage = "${model.name} loaded.$note")
                    }
                } else {
                    modelRepository.setActiveId(null)
                    _uiState.update {
                        it.copy(activeModelId = null, isModelLoading = false, loadingModelId = null, statusMessage = "Model could not be loaded. Check device RAM and GGUF compatibility.")
                    }
                }
            } catch (error: Throwable) {
                modelRepository.setActiveId(null)
                _uiState.update {
                    it.copy(activeModelId = null, isModelLoading = false, loadingModelId = null, statusMessage = error.message ?: "Native model loading failed.")
                }
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { NativeLlama.nativeCancelGeneration() }
            runCatching { NativeLlama.nativeUnloadModel() }
            modelRepository.setActiveId(null)
            settings.edit().remove("last_model_id").apply()
            _uiState.update { it.copy(activeModelId = null, statusMessage = "Model unloaded; native memory released.") }
        }
    }

    fun deleteModel(model: ModelEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_uiState.value.activeModelId == model.id) {
                runCatching { NativeLlama.nativeCancelGeneration() }
                runCatching { NativeLlama.nativeUnloadModel() }
                modelRepository.setActiveId(null)
            }
            modelRepository.remove(model.id)
            if (settings.getString("last_model_id", null) == model.id) settings.edit().remove("last_model_id").apply()
            _uiState.update {
                it.copy(
                    models = modelRepository.all(),
                    activeModelId = if (it.activeModelId == model.id) null else it.activeModelId,
                    statusMessage = "${model.name} deleted from this device."
                )
            }
        }
    }

    fun downloadModel(item: ModelCatalogItem) {
        if (downloadJob?.isActive == true) return
        if (!item.chatCapable) { /* allowed, but the card already warns the user */ }
        val partialBytes = downloader.partialFor(item.fileName).let { if (it.isFile) it.length() else 0L }
        val freeBytes = getApplication<Application>().filesDir.usableSpace
        if (item.sizeBytes > 0L && freeBytes < (item.sizeBytes - partialBytes) * 1.03) {
            _uiState.update { it.copy(statusMessage = "Not enough free storage for ${item.name}. Free up space and try again.") }
            return
        }
        _uiState.update { it.copy(downloadProgress = DownloadProgress(item.name, 0L, item.sizeBytes), statusMessage = if (partialBytes > 0L) "Resuming ${item.name}…" else "Downloading ${item.name}…") }
        downloadJob = viewModelScope.launch {
            try {
                val downloaded = downloader.download(item) { bytes, total, speed ->
                    _uiState.update { it.copy(downloadProgress = DownloadProgress(item.name, bytes, total, speed)) }
                }
                _uiState.update {
                    it.copy(models = modelRepository.all(), downloadProgress = null, statusMessage = "${downloaded.name} downloaded.")
                }
                // First model on this phone: load it straight away so the user can chat immediately.
                if (_uiState.value.activeModelId == null && !_uiState.value.isModelLoading) loadModel(downloaded)
            } catch (error: Throwable) {
                _uiState.update {
                    it.copy(downloadProgress = null, statusMessage = error.message ?: "Model download failed.")
                }
            }
        }
    }

    fun downloadCustomModel(name: String, url: String) {
        val cleanUrl = url.trim()
        val parsed = runCatching { Uri.parse(cleanUrl) }.getOrNull()
        val fileName = parsed?.lastPathSegment.orEmpty()
        if (!cleanUrl.startsWith("https://", true) || !fileName.endsWith(".gguf", true)) {
            _uiState.update { it.copy(statusMessage = "Enter a direct HTTPS link to a .gguf file.") }
            return
        }
        val displayName = name.trim().ifBlank { fileName.removeSuffix(".gguf") }
        downloadModel(
            ModelCatalogItem(
                id = "custom-${UUID.randomUUID()}",
                name = displayName,
                fileName = fileName,
                downloadUrl = cleanUrl,
                sizeBytes = 0L,
                ramRequirement = "Depends on model",
                description = "Custom Hugging Face or direct GGUF source"
            )
        )
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update { it.copy(downloadProgress = null, statusMessage = "Download cancelled.") }
    }

    fun importModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val imported = modelRepository.importFromUri(uri)
                _uiState.update { it.copy(models = modelRepository.all(), statusMessage = "${imported.name} imported successfully.") }
            } catch (error: IOException) {
                _uiState.update { it.copy(statusMessage = error.message ?: "Could not import this model.") }
            } catch (error: Throwable) {
                _uiState.update { it.copy(statusMessage = error.message ?: "Could not import this model.") }
            }
        }
    }

    fun saveSettings(
        systemPrompt: String, temperature: Float, threads: Int, contextSize: Int,
        userProfile: String, deepThinking: Boolean, speechLang: String
    ) {
        val safePrompt = systemPrompt.trim().ifBlank { DEFAULT_SYSTEM_PROMPT }
        val safeTemperature = temperature.coerceIn(0.1f, 1.5f)
        val safeThreads = threads.coerceIn(1, 8)
        val safeContextSize = contextSize.coerceIn(512, 8192)
        val safeProfile = userProfile.trim().take(500)
        settings.edit()
            .putString("system_prompt", safePrompt)
            .putFloat("temperature", safeTemperature)
            .putInt("threads", safeThreads)
            .putInt("context_size", safeContextSize)
            .putString("user_profile", safeProfile)
            .putBoolean("deep_thinking", deepThinking)
            .putString("speech_lang", speechLang)
            .apply()
        _uiState.update {
            it.copy(
                systemPrompt = safePrompt, temperature = safeTemperature, threads = safeThreads, contextSize = safeContextSize,
                userProfile = safeProfile, deepThinking = deepThinking, speechLang = speechLang,
                statusMessage = "Settings saved. Reload the model to apply context and thread changes."
            )
        }
    }

    fun setMode(id: String) {
        val mode = ChatModes.byId(id)
        settings.edit().putString("mode_id", mode.id).apply()
        _uiState.update { it.copy(modeId = mode.id, statusMessage = "${mode.emoji} ${mode.name} mode") }
    }

    fun attachDocument(uri: Uri) {
        _uiState.update { it.copy(statusMessage = "Reading document…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val doc = DocumentTools.load(getApplication<Application>(), uri)
                docChunks = doc.chunks
                _uiState.update {
                    it.copy(attachedDocName = doc.name, statusMessage = "📄 ${doc.name} attached (${doc.characters / 1000 + 1}k characters). Ask questions about it.")
                }
            } catch (error: Throwable) {
                _uiState.update { it.copy(statusMessage = error.message ?: "Could not read this document.") }
            }
        }
    }

    fun clearDocument() {
        docChunks = emptyList()
        _uiState.update { it.copy(attachedDocName = null, statusMessage = "Document removed.") }
    }

    fun exportChatText(): String = buildString {
        append("AutoMind chat\n\n")
        _uiState.value.messages.filter { it.content.isNotBlank() }.forEach {
            append(if (it.role == "user") "You: " else "AutoMind: ").append(it.content).append("\n\n")
        }
    }

    private fun buildSystemPrompt(state: AutoMindUiState, query: String): String {
        val mode = ChatModes.byId(state.modeId)
        val base = if (mode.id == "custom") state.systemPrompt else mode.prompt
        return buildString {
            append(base)
            if (state.userProfile.isNotBlank()) append("\n\nAbout the user (use only when relevant): ").append(state.userProfile)
            val docName = state.attachedDocName
            if (docName != null && docChunks.isNotEmpty()) append("\n\n").append(DocumentTools.buildContext(docName, docChunks, query))
        }
    }

    private fun persistCurrentMessages(messages: List<ChatMessage>) {
        val current = _uiState.value
        val title = messages.firstOrNull { it.role == "user" }?.content?.replace('\n', ' ')?.take(36) ?: "New chat"
        val replacement = ChatSession(current.selectedSessionId, title, messages, System.currentTimeMillis())
        val sessions = (current.sessions.filterNot { it.id == current.selectedSessionId } + replacement)
            .sortedByDescending { it.updatedAt }
        _uiState.update { it.copy(sessions = sessions) }
        persistSessions(sessions)
    }

    private fun readSessions(): List<ChatSession> {
        val raw = sessionPreferences.getString("sessions_json", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val sessionObject = array.optJSONObject(i) ?: continue
                    val messageArray = sessionObject.optJSONArray("messages") ?: JSONArray()
                    val messages = buildList {
                        for (j in 0 until messageArray.length()) {
                            val item = messageArray.optJSONObject(j) ?: continue
                            add(ChatMessage(
                                id = item.optString("id", UUID.randomUUID().toString()),
                                role = item.optString("role", "assistant"),
                                content = item.optString("content"),
                                createdAt = item.optLong("createdAt")
                            ))
                        }
                    }
                    add(ChatSession(
                        id = sessionObject.optString("id", UUID.randomUUID().toString()),
                        title = sessionObject.optString("title", "Offline chat"),
                        messages = messages,
                        updatedAt = sessionObject.optLong("updatedAt", System.currentTimeMillis())
                    ))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistSessions(sessions: List<ChatSession>) {
        val array = JSONArray()
        sessions.forEach { session ->
            val messageArray = JSONArray()
            session.messages.forEach { message ->
                messageArray.put(JSONObject().apply {
                    put("id", message.id)
                    put("role", message.role)
                    put("content", message.content)
                    put("createdAt", message.createdAt)
                })
            }
            array.put(JSONObject().apply {
                put("id", session.id)
                put("title", session.title)
                put("updatedAt", session.updatedAt)
                put("messages", messageArray)
            })
        }
        sessionPreferences.edit().putString("sessions_json", array.toString()).apply()
    }
}
