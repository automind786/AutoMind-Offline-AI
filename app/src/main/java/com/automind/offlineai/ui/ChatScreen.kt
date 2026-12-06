package com.automind.offlineai.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.automind.offlineai.AutoMindUiState
import com.automind.offlineai.data.ChatMessage
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: com.automind.offlineai.AutoMindUiState,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onRegenerate: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit = {}
) {
    var input by remember { mutableStateOf("") }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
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
                Text("Offline AI · chats stay on this phone", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB4B4B4))
                Spacer(Modifier.height(18.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onOpenModels(); scope.launch { drawer.close() } }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("▦  Models · ${state.activeModel?.name ?: "Select model"}") }
                Spacer(Modifier.height(20.dp))
                Text("Your chats", color = Color(0xFFB4B4B4), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                state.sessions.forEach { session ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NavigationDrawerItem(
                            label = { Text(session.title.ifBlank { "New chat" }, maxLines = 1) },
                            selected = session.id == state.selectedSessionId,
                            onClick = { onSelectSession(session.id); scope.launch { drawer.close() } },
                            modifier = Modifier.weight(1f).padding(vertical = 2.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                unselectedContainerColor = Color.Transparent,
                                selectedContainerColor = Color(0xFF2F2F2F),
                                unselectedTextColor = Color(0xFFECECEC),
                                selectedTextColor = Color.White
                            )
                        )
                        IconButton(
                            onClick = { onDeleteSession(session.id) },
                            enabled = !(state.isGenerating && session.id == state.selectedSessionId)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete chat", tint = Color(0xFFB4B4B4))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                HorizontalDivider(color = Color(0xFF3A3A3A))
                TextButton(onClick = { onOpenSettings(); scope.launch { drawer.close() } }, modifier = Modifier.fillMaxWidth()) { Text("⚙  Settings", color = Color(0xFFECECEC)) }
                Text("Local inference  ·  No cloud chat", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB4B4B4))
            }
        }
    }) {
        Scaffold(containerColor = Color(0xFF212121), contentWindowInsets = WindowInsets.navigationBars, topBar = {
            TopAppBar(title = {
                Surface(color = Color(0xFF2F2F2F), shape = RoundedCornerShape(20.dp), onClick = onOpenModels) {
                    Row(Modifier.padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(state.activeModel?.name ?: "Select Model", maxLines = 1, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium); Text("  ▾", color = Color(0xFFB4B4B4)) }
                }
            }, navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Open sidebar", tint = Color(0xFFECECEC)) } }, actions = { IconButton(onClick = onNewChat, enabled = !state.isGenerating) { Icon(Icons.Default.Add, "New chat", tint = Color(0xFFECECEC)) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF212121)))
        }, bottomBar = {
            Column(Modifier.fillMaxWidth().background(Color(0xFF212121)).imePadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF10A37F))); Spacer(Modifier.width(7.dp)); Text(if (state.isGenerating && state.tokensPerSecond > 0f) "${String.format(Locale.getDefault(), "%.1f", state.tokensPerSecond)} tokens/s" else if (state.isGenerating) "Working on it…" else state.statusMessage, color = Color(0xFFB4B4B4), style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xFF2F2F2F)).padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.Bottom) {
                    IconButton(onClick = onOpenModels, modifier = Modifier.size(42.dp)) { Icon(Icons.Default.Add, "Import or manage models", tint = Color(0xFFB4B4B4)) }
                    BasicTextField(value = input, onValueChange = { input = it }, maxLines = 6, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 42.dp).padding(horizontal = 8.dp, vertical = 11.dp), textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(0xFFECECEC)), cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(0xFF10A37F)), decorationBox = { inner -> Box { if (input.isEmpty()) Text("Message AutoMind...", color = Color(0xFFB4B4B4)); inner() } })
                    if (state.isGenerating) { IconButton(onClick = onStop, modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.White)) { Icon(Icons.Default.Stop, "Stop generation", tint = Color.Black) } } else { IconButton(onClick = { val text = input.trim(); if (text.isNotEmpty()) { input = ""; onSend(text) } }, enabled = input.isNotBlank() && state.activeModel != null && !state.isModelLoading, modifier = Modifier.size(42.dp).clip(CircleShape).background(if (input.isNotBlank() && state.activeModel != null && !state.isModelLoading) Color.White else Color(0xFF777777))) { Icon(Icons.Default.Send, "Send", tint = Color.Black) } }
                }
                Text("AutoMind can make mistakes. Verify important information.", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = Color(0xFF777777), style = MaterialTheme.typography.labelSmall)
            }
        }) { padding ->
            if (state.messages.isEmpty()) WelcomeContent(Modifier.fillMaxSize().padding(padding), onOpenModels, onSend) else LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 14.dp)) {
                items(state.messages.filterNot { it.role == "assistant" && it.content.isBlank() && state.isGenerating }, key = { it.id }) { message ->
                    val lastAssistant = message.role == "assistant" && message.id == state.messages.lastOrNull { it.role == "assistant" }?.id
                    MessageBubble(message, showRegenerate = lastAssistant && !state.isGenerating, onRegenerate = onRegenerate)
                }
                if (state.isGenerating && state.messages.lastOrNull()?.content.isNullOrBlank()) item(key = "thinking") { ThinkingIndicator(state.promptProcessed, state.promptTotal) }
            }
        }
    }
}

@Composable
private fun WelcomeContent(modifier: Modifier, onOpenModels: () -> Unit, onQuickPrompt: (String) -> Unit) {
    Column(modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(color = Color(0xFF2F2F2F), shape = CircleShape) { Text("✳", modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp), color = Color(0xFFECECEC), style = MaterialTheme.typography.headlineLarge) }
        Spacer(Modifier.height(18.dp)); Text("What can I help with?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color(0xFFECECEC))
        Spacer(Modifier.height(10.dp)); TextButton(onClick = onOpenModels) { Text("Choose an offline model", color = Color(0xFF10A37F)) }
        Spacer(Modifier.height(20.dp))
        val prompts = listOf("Hindi Leave Application" to "Hindi mein 2 din ki chhutti ke liye professional leave application likhiye.", "Official Memo" to "Draft a concise official memo with subject, purpose and action required.", "Summarize Notes" to "Summarize these notes into key points, decisions and action items. Ask me to paste the notes.", "Office Math / Excel" to "Help me solve an office accounting or Excel calculation step by step.")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { prompts.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { pair.forEach { (label, prompt) -> Surface(onClick = { onQuickPrompt(prompt) }, color = Color(0xFF2F2F2F), shape = RoundedCornerShape(22.dp), modifier = Modifier.weight(1f)) { Text(label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp), color = Color(0xFFECECEC), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) } } } } }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, showRegenerate: Boolean, onRegenerate: () -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val user = message.role == "user"
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        if (user) Surface(color = Color(0xFF2F2F2F), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth(0.88f)) { Text(message.content, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = Color(0xFFECECEC), style = MaterialTheme.typography.bodyLarge) }
        else {
            SelectionContainer { AssistantMarkdown(message.content) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { clipboard.setText(AnnotatedString(message.content)) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.ContentCopy, "Copy response", tint = Color(0xFFB4B4B4), modifier = Modifier.size(17.dp)) }
                Text("Copy", color = Color(0xFFB4B4B4), style = MaterialTheme.typography.labelSmall)
                if (showRegenerate) {
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onRegenerate, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Refresh, "Regenerate response", tint = Color(0xFFB4B4B4), modifier = Modifier.size(17.dp)) }
                    Text("Regenerate", color = Color(0xFFB4B4B4), style = MaterialTheme.typography.labelSmall)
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
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) { Text("Copy code", color = Color(0xFFB4B4B4)) } }
                        Text(code, color = Color(0xFFECECEC), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.horizontalScroll(rememberScrollState()))
                    }
                }
            } else {
                segment.lines().forEach { line ->
                    val trimmed = line.trimStart()
                    when {
                        trimmed.startsWith("### ") -> Text(trimmed.removePrefix("### "), color = Color(0xFFECECEC), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        trimmed.startsWith("## ") -> Text(trimmed.removePrefix("## "), color = Color(0xFFECECEC), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        trimmed.startsWith("# ") -> Text(trimmed.removePrefix("# "), color = Color(0xFFECECEC), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                        trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Text(inlineMarkdown("•  ${trimmed.drop(2)}"), color = Color(0xFFECECEC), style = MaterialTheme.typography.bodyLarge)
                        trimmed.matches(Regex("\\d+\\. .*")) -> Text(inlineMarkdown(trimmed), color = Color(0xFFECECEC), style = MaterialTheme.typography.bodyLarge)
                        trimmed.isNotBlank() -> Text(inlineMarkdown(trimmed), color = Color(0xFFECECEC), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}


@Composable
private fun ThinkingIndicator(processed: Int, total: Int) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    val pulse by rememberInfiniteTransition(label = "thinking").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "pulse"
    )
    val reading = total > 0 && processed < total
    val label = if (reading) "Reading your message… ${(processed * 100 / total).coerceIn(0, 100)}%" else "Thinking…"
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).alpha(pulse).clip(CircleShape).background(Color(0xFF10A37F)))
            Spacer(Modifier.width(10.dp))
            Text(label, color = Color(0xFFB4B4B4), style = MaterialTheme.typography.bodyLarge)
            if (seconds >= 3) Text("  ·  ${seconds}s", color = Color(0xFF777777), style = MaterialTheme.typography.labelMedium)
        }
        if (reading) LinearProgressIndicator(progress = { processed.toFloat() / total }, modifier = Modifier.fillMaxWidth(0.6f), color = Color(0xFF10A37F), trackColor = Color(0xFF3A3A3A))
        if (seconds >= 25 && total == 0) Text("Still starting up. If this keeps happening, load a smaller model in Model Manager.", color = Color(0xFF777777), style = MaterialTheme.typography.labelMedium)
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
