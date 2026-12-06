package com.automind.offlineai.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.automind.offlineai.AutoMindUiState
import com.automind.offlineai.data.ChatMessage
import com.automind.offlineai.data.ChatModes
import com.automind.offlineai.data.ModelCatalog
import com.automind.offlineai.data.ModelCatalogItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val Ink = Color(0xFFECECEC)
private val Muted = Color(0xFFB4B4B4)
private val Faint = Color(0xFF777777)
private val Panel = Color(0xFF2F2F2F)
private val Accent = Color(0xFF10A37F)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: AutoMindUiState,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onRegenerate: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit = {},
    onSetMode: (String) -> Unit = {},
    onAttachDocument: (Uri) -> Unit = {},
    onClearDocument: () -> Unit = {},
    onDownloadModel: (ModelCatalogItem) -> Unit = {},
    exportChat: () -> String = { "" }
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var plusMenu by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val tts = rememberTts()
    val mode = ChatModes.byId(state.modeId)
    val totalRam = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }
    val recommended = remember(totalRam) { ModelCatalog.recommended(totalRam) }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onAttachDocument(uri)
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) input = (input + " " + heard).trim()
    }
    fun startVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, state.speechLang)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye…")
        }
        try { speechLauncher.launch(intent) } catch (e: Exception) {
            Toast.makeText(context, "Voice input is not available on this phone.", Toast.LENGTH_SHORT).show()
        }
    }

    // Follow the reply while it streams, but stop following if the user scrolled up to read.
    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length, state.isGenerating) {
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
        val nearEnd = info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        if (nearEnd) listState.scrollBy(100_000f)
    }

    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet(drawerContainerColor = Color(0xFF171717), modifier = Modifier.width(310.dp)) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Text("AutoMind", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Offline AI · chats stay on this phone", style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.height(18.dp))
                OutlinedButton(onClick = { onOpenModels(); scope.launch { drawer.close() } }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("▦  Models · ${state.activeModel?.name ?: "Select model"}", maxLines = 1) }
                Spacer(Modifier.height(20.dp))
                Text("Your chats", color = Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    state.sessions.forEach { session ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NavigationDrawerItem(
                                label = { Text(session.title.ifBlank { "New chat" }, maxLines = 1) },
                                selected = session.id == state.selectedSessionId,
                                onClick = { onSelectSession(session.id); scope.launch { drawer.close() } },
                                modifier = Modifier.weight(1f).padding(vertical = 2.dp),
                                colors = NavigationDrawerItemDefaults.colors(
                                    unselectedContainerColor = Color.Transparent,
                                    selectedContainerColor = Panel,
                                    unselectedTextColor = Ink,
                                    selectedTextColor = Color.White
                                )
                            )
                            IconButton(
                                onClick = { onDeleteSession(session.id) },
                                enabled = !(state.isGenerating && session.id == state.selectedSessionId)
                            ) { Icon(Icons.Default.Delete, contentDescription = "Delete chat", tint = Muted) }
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFF3A3A3A))
                TextButton(onClick = { onOpenSettings(); scope.launch { drawer.close() } }, modifier = Modifier.fillMaxWidth()) { Text("⚙  Settings", color = Ink) }
                Text("Local inference  ·  No cloud chat", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
    }) {
        Scaffold(containerColor = Color(0xFF212121), contentWindowInsets = WindowInsets.navigationBars, topBar = {
            TopAppBar(
                title = {
                    Surface(color = Panel, shape = RoundedCornerShape(20.dp), onClick = onOpenModels) {
                        Row(Modifier.padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (state.isModelLoading) "Loading…" else state.activeModel?.name ?: "Select Model",
                                maxLines = 1, modifier = Modifier.widthIn(max = 150.dp),
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium
                            )
                            Text("  ▾", color = Muted)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Open sidebar", tint = Ink) } },
                actions = {
                    Box {
                        TextButton(onClick = { modeMenu = true }) { Text(mode.emoji, style = MaterialTheme.typography.titleLarge) }
                        DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                            ChatModes.all.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text("${m.emoji}  ${m.name}", fontWeight = if (m.id == mode.id) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = { onSetMode(m.id); modeMenu = false }
                                )
                            }
                        }
                    }
                    if (state.messages.isNotEmpty()) {
                        IconButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, exportChat()) }
                            context.startActivity(Intent.createChooser(send, "Share chat"))
                        }) { Icon(Icons.Default.Share, "Share chat", tint = Ink) }
                    }
                    IconButton(onClick = onNewChat, enabled = !state.isGenerating) { Icon(Icons.Default.Add, "New chat", tint = Ink) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF212121))
            )
        }, bottomBar = {
            Column(Modifier.fillMaxWidth().background(Color(0xFF212121)).imePadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.attachedDocName?.let { name ->
                    Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("📄 $name", color = Ink, maxLines = 1, style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(max = 260.dp))
                            IconButton(onClick = onClearDocument, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Remove document", tint = Muted, modifier = Modifier.size(16.dp)) }
                        }
                    }
                }
                val noModel = state.activeModel == null && !state.isModelLoading
                Row(
                    Modifier.fillMaxWidth().then(if (noModel) Modifier.clickable { onOpenModels() } else Modifier),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (noModel) Color(0xFFE5A100) else Accent))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        when {
                            state.isGenerating && state.tokensPerSecond > 0f -> "${String.format(Locale.getDefault(), "%.1f", state.tokensPerSecond)} tokens/s"
                            state.isGenerating -> "Working on it…"
                            noModel -> "No model loaded · tap here to choose one"
                            else -> state.statusMessage
                        },
                        color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1
                    )
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Panel).padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.Bottom) {
                    Box {
                        IconButton(onClick = { plusMenu = true }, modifier = Modifier.size(42.dp)) { Icon(Icons.Default.Add, "More", tint = Muted) }
                        DropdownMenu(expanded = plusMenu, onDismissRequest = { plusMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("📎  Attach document (txt, docx, md, csv)") },
                                onClick = { plusMenu = false; docPicker.launch(arrayOf("*/*")) }
                            )
                            DropdownMenuItem(text = { Text("▦  Manage models") }, onClick = { plusMenu = false; onOpenModels() })
                        }
                    }
                    BasicTextField(
                        value = input, onValueChange = { input = it }, maxLines = 6,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 42.dp).padding(horizontal = 8.dp, vertical = 11.dp),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent),
                        decorationBox = { inner -> Box { if (input.isEmpty()) Text("Message AutoMind...", color = Muted); inner() } }
                    )
                    val canSend = input.isNotBlank() && state.activeModel != null && !state.isModelLoading
                    when {
                        state.isGenerating -> IconButton(onClick = onStop, modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.White)) { Icon(Icons.Default.Stop, "Stop generation", tint = Color.Black) }
                        input.isBlank() -> IconButton(onClick = { startVoice() }, modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF444444))) { Icon(Icons.Default.Mic, "Speak", tint = Color.White) }
                        else -> IconButton(
                            onClick = { val text = input.trim(); if (text.isNotEmpty()) { input = ""; onSend(text) } },
                            enabled = canSend,
                            modifier = Modifier.size(42.dp).clip(CircleShape).background(if (canSend) Color.White else Faint)
                        ) { Icon(Icons.Default.Send, "Send", tint = Color.Black) }
                    }
                }
                Text("AutoMind can make mistakes. Verify important information.", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = Faint, style = MaterialTheme.typography.labelSmall)
            }
        }) { padding ->
            if (state.messages.isEmpty()) {
                WelcomeContent(Modifier.fillMaxSize().padding(padding), state, recommended, onOpenModels, onDownloadModel, onSetMode, onSend)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 14.dp)
                ) {
                    items(state.messages.filterNot { it.role == "assistant" && it.content.isBlank() && state.isGenerating }, key = { it.id }) { message ->
                        val lastAssistant = message.role == "assistant" && message.id == state.messages.lastOrNull { it.role == "assistant" }?.id
                        MessageBubble(message, showRegenerate = lastAssistant && !state.isGenerating, onRegenerate = onRegenerate, onSpeak = { speak(tts, it) })
                    }
                    if (state.isGenerating && state.messages.lastOrNull()?.content.isNullOrBlank()) {
                        item(key = "thinking") { ThinkingIndicator(state.promptProcessed, state.promptTotal, state.isReasoning) }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberTts(): TextToSpeech? {
    val context = LocalContext.current
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context.applicationContext) { }
        tts = engine
        onDispose { engine.stop(); engine.shutdown() }
    }
    return tts
}

private fun speak(tts: TextToSpeech?, text: String) {
    val clean = text.replace(Regex("[*#`_>]"), "").take(3500)
    val hindi = clean.any { it in '\u0900'..'\u097F' }
    tts?.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
    tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "automind")
}

@Composable
private fun WelcomeContent(
    modifier: Modifier,
    state: AutoMindUiState,
    recommended: ModelCatalogItem?,
    onOpenModels: () -> Unit,
    onDownloadModel: (ModelCatalogItem) -> Unit,
    onSetMode: (String) -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = Panel, shape = CircleShape) { Text("✳", modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp), color = Ink, style = MaterialTheme.typography.headlineLarge) }
        Spacer(Modifier.height(16.dp))
        Text("Namaste! Kya madad karu?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Ink)
        Text("Private AI that works with no internet", style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))

        val progress = state.downloadProgress
        when {
            state.isModelLoading -> Text("Loading your model…", color = Accent)
            state.activeModel == null && progress != null -> Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Downloading ${progress.modelName}", color = Ink, fontWeight = FontWeight.Medium)
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Color(0xFF3A3A3A))
                    Text("${(progress.fraction * 100).toInt()}%  ·  it will load automatically", color = Muted, style = MaterialTheme.typography.labelMedium)
                }
            }
            state.activeModel == null && state.models.isEmpty() && recommended != null -> Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Step 1: get a model", color = Ink, fontWeight = FontWeight.SemiBold)
                    Text("Best for your phone: ${recommended.name} (${"%.1f".format(recommended.sizeBytes / 1_000_000_000.0)} GB). Download once on Wi-Fi, then it works offline forever.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { onDownloadModel(recommended) }, modifier = Modifier.fillMaxWidth()) { Text("Download recommended model") }
                    TextButton(onClick = onOpenModels, modifier = Modifier.fillMaxWidth()) { Text("See all models (incl. 🇮🇳 India)", color = Accent) }
                }
            }
            state.activeModel == null -> Button(onClick = onOpenModels) { Text("Load a model") }
        }

        Spacer(Modifier.height(18.dp))
        Text("Choose a mode", color = Muted, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChatModes.all.forEach { m ->
                FilterChip(
                    selected = m.id == state.modeId, onClick = { onSetMode(m.id) },
                    label = { Text("${m.emoji} ${m.name}") }
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        val prompts = listOf(
            "Hindi Leave Application" to "Hindi mein 2 din ki chhutti ke liye professional leave application likhiye.",
            "Official Memo" to "Draft a concise official memo with subject, purpose and action required.",
            "Samjhao" to "Photosynthesis ko simple Hinglish me samjhao, ek example ke saath.",
            "Translate to Hindi" to "Translate to Hindi: Please submit the report by Friday evening.",
            "Excel / Accounts" to "Excel me GST 18% nikalne ka formula step by step batao.",
            "Daily plan" to "Mere liye aaj ka productive study plan banao, 4 ghante ke liye."
        )
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            prompts.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    pair.forEach { (label, prompt) ->
                        Surface(onClick = { onQuickPrompt(prompt) }, color = Panel, shape = RoundedCornerShape(22.dp), modifier = Modifier.weight(1f)) {
                            Text(label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp), color = Ink, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, showRegenerate: Boolean, onRegenerate: () -> Unit, onSpeak: (String) -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val user = message.role == "user"
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        if (user) {
            Surface(color = Panel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth(0.88f)) {
                Text(message.content, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = Ink, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            SelectionContainer { AssistantMarkdown(message.content) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { clipboard.setText(AnnotatedString(message.content)) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.ContentCopy, "Copy response", tint = Muted, modifier = Modifier.size(17.dp)) }
                Text("Copy", color = Muted, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { onSpeak(message.content) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.VolumeUp, "Read aloud", tint = Muted, modifier = Modifier.size(17.dp)) }
                Text("Listen", color = Muted, style = MaterialTheme.typography.labelSmall)
                if (showRegenerate) {
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onRegenerate, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Refresh, "Regenerate response", tint = Muted, modifier = Modifier.size(17.dp)) }
                    Text("Retry", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AssistantMarkdown(content: String) {
    val segments = content.split("```")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        segments.forEachIndexed { index, segment ->
            if (segment.isBlank()) return@forEachIndexed
            if (index % 2 == 1) {
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                val code = segment.substringAfter('\n', segment).trimEnd()
                Surface(color = Color(0xFF0D0D0D), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) { Text("Copy code", color = Muted) } }
                        Text(code, color = Ink, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.horizontalScroll(rememberScrollState()))
                    }
                }
            } else {
                segment.lines().forEach { line ->
                    val trimmed = line.trimStart()
                    when {
                        trimmed.startsWith("### ") -> Text(inlineMarkdown(trimmed.removePrefix("### ")), color = Ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        trimmed.startsWith("## ") -> Text(inlineMarkdown(trimmed.removePrefix("## ")), color = Ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        trimmed.startsWith("# ") -> Text(inlineMarkdown(trimmed.removePrefix("# ")), color = Ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                        trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Text(inlineMarkdown("•  ${trimmed.drop(2)}"), color = Ink, style = MaterialTheme.typography.bodyLarge)
                        trimmed.isNotBlank() -> Text(inlineMarkdown(trimmed), color = Ink, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingIndicator(processed: Int, total: Int, reasoning: Boolean) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    val pulse by rememberInfiniteTransition(label = "thinking").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "pulse"
    )
    val reading = total > 0 && processed < total
    val label = when {
        reading -> "Reading your message… ${(processed * 100 / total).coerceIn(0, 100)}%"
        reasoning -> "Thinking deeply…"
        else -> "Thinking…"
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).alpha(pulse).clip(CircleShape).background(Accent))
            Spacer(Modifier.width(10.dp))
            Text(label, color = Muted, style = MaterialTheme.typography.bodyLarge)
            if (seconds >= 3) Text("  ·  ${seconds}s", color = Faint, style = MaterialTheme.typography.labelMedium)
        }
        if (reading) LinearProgressIndicator(progress = { processed.toFloat() / total }, modifier = Modifier.fillMaxWidth(0.6f), color = Accent, trackColor = Color(0xFF3A3A3A))
        if (seconds >= 25 && total == 0 && !reasoning) Text("Still starting up. If this keeps happening, load a smaller model in Model Manager.", color = Faint, style = MaterialTheme.typography.labelMedium)
    }
}

/** Minimal inline markdown: **bold** and `code`. */
private fun inlineMarkdown(text: String) = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        if (text.startsWith("**", i)) {
            val end = text.indexOf("**", i + 2)
            if (end >= 0) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                i = end + 2
                continue
            }
        } else if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end >= 0) {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF3A3A3A))) { append(text.substring(i + 1, end)) }
                i = end + 1
                continue
            }
        }
        append(text[i])
        i++
    }
}
