package com.automind.offlineai.ui

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.automind.offlineai.AutoMindUiState
import com.automind.offlineai.data.ModelCatalog
import com.automind.offlineai.data.ModelCatalogItem
import com.automind.offlineai.data.ModelEntry
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private data class DeviceStats(val freeRamBytes: Long, val freeStorageBytes: Long, val totalRamBytes: Long = 0L)

private enum class Fit { GOOD, TIGHT, TOO_BIG }

/** Rough RAM fit: model file + ~600 MB working memory versus the phone's total RAM. */
private fun fitFor(item: ModelCatalogItem, totalRam: Long): Fit {
    if (totalRam <= 0L) return Fit.TIGHT
    val need = item.sizeBytes + 600_000_000L
    return when {
        need <= totalRam * 0.60 -> Fit.GOOD
        need <= totalRam * 0.80 -> Fit.TIGHT
        else -> Fit.TOO_BIG
    }
}

@Composable
private fun rememberDeviceStats(): DeviceStats {
    val context = LocalContext.current
    var stats by remember { mutableStateOf(DeviceStats(0L, 0L)) }
    LaunchedEffect(Unit) {
        while (true) {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            val storage = runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
            stats = DeviceStats(memoryInfo.availMem, storage, memoryInfo.totalMem)
            delay(2_500)
        }
    }
    return stats
}

@Composable
fun ModelManagerScreen(
    state: AutoMindUiState,
    onBack: () -> Unit,
    onDownload: (ModelCatalogItem) -> Unit,
    onDownloadCustom: (String, String) -> Unit,
    onImport: (android.net.Uri) -> Unit,
    onLoad: (ModelEntry) -> Unit,
    onDelete: (ModelEntry) -> Unit,
    onUnload: () -> Unit,
    onCancelDownload: () -> Unit
) {
    val stats = rememberDeviceStats()
    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ModelEntry?>(null) }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri)
    }
    val installedIds = state.models.map { it.id }.toSet()

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Model Manager", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text("Download · Import · Load · Delete", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.large) {
                Text("ARM64", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.size(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            TelemetryCard("Free RAM", formatBytes(stats.freeRamBytes), Icons.Default.Memory, Modifier.weight(1f))
            TelemetryCard("Free storage", formatBytes(stats.freeStorageBytes), Icons.Default.Storage, Modifier.weight(1f))
        }
        Spacer(Modifier.size(18.dp))

        Text("Installed on this phone", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Models stay in private app storage. Loading a new model releases the previous model first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
        if (state.models.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Text("No models installed yet. Download one below or import a GGUF from your phone.", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            state.models.forEach { model ->
                InstalledModelCard(
                    model = model,
                    active = state.activeModelId == model.id,
                    loading = state.loadingModelId == model.id,
                    anyLoading = state.isModelLoading,
                    onLoad = { onLoad(model) },
                    onDelete = { deleting = model }
                )
                Spacer(Modifier.size(9.dp))
            }
        }
        if (state.activeModelId != null) {
            OutlinedButton(onClick = onUnload, modifier = Modifier.fillMaxWidth()) { Text("Unload active model and release RAM") }
        }

        Spacer(Modifier.size(20.dp))
        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        Spacer(Modifier.size(18.dp))
        val bestPick = ModelCatalog.all
            .filter { it.chatCapable && fitFor(it, stats.totalRamBytes) == Fit.GOOD }
            .maxByOrNull { it.quality }
        val busy = state.downloadProgress != null || state.isModelLoading

        Text("Recommended GGUF models", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Q4_K_M quantization · downloaded only when you choose them · interrupted downloads resume", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(10.dp))
        ModelCatalog.curated.filterNot { it.id in installedIds }.forEach { item ->
            CatalogModelCard(item, fitFor(item, stats.totalRamBytes), item.id == bestPick?.id, busy) { onDownload(item) }
            Spacer(Modifier.size(9.dp))
        }

        Spacer(Modifier.size(14.dp))
        Text("🇮🇳 Made in India", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Indian-built models with a public GGUF file. Honest note: India's chat-ready models are mostly too big for phones, so Qwen / Llama above usually answer better.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(10.dp))
        ModelCatalog.indian.filterNot { it.id in installedIds }.forEach { item ->
            CatalogModelCard(item, fitFor(item, stats.totalRamBytes), item.id == bestPick?.id, busy) { onDownload(item) }
            Spacer(Modifier.size(9.dp))
        }

        state.downloadProgress?.let { progress ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Downloading ${progress.modelName}", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        TextButton(onClick = onCancelDownload) { Text("Cancel") }
                    }
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        if (progress.totalBytes > 0L) "${formatBytes(progress.downloadedBytes)} / ${formatBytes(progress.totalBytes)}  ·  ${(progress.fraction * 100).toInt()}%  ·  ${formatBytes(progress.bytesPerSecond)}/s"
                        else "${formatBytes(progress.downloadedBytes)} downloaded  ·  ${formatBytes(progress.bytesPerSecond)}/s",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.size(20.dp))
        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        Spacer(Modifier.size(18.dp))
        Text("Import from phone", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Pick a .gguf file from Downloads or another folder. The app copies it into private storage.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = { importPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.FolderOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Choose a GGUF file")
        }

        Spacer(Modifier.size(20.dp))
        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        Spacer(Modifier.size(18.dp))
        Text("Custom Hugging Face URL", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Paste a direct HTTPS link ending in .gguf. Works with public direct-download links; private gated files need an accessible URL.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = customName,
            onValueChange = { customName = it },
            label = { Text("Model name (optional)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = customUrl,
            onValueChange = { customUrl = it },
            label = { Text("Direct .gguf URL") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4
        )
        Spacer(Modifier.size(8.dp))
        Button(
            onClick = { onDownloadCustom(customName, customUrl) },
            enabled = state.downloadProgress == null && customUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Download, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Download custom model")
        }
        Spacer(Modifier.size(24.dp))
    }

    deleting?.let { model ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${model.name}?") },
            text = { Text("The GGUF file will be removed from this phone. If it is loaded, the native model will be unloaded first.") },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDelete(model) }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TelemetryCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun InstalledModelCard(
    model: ModelEntry,
    active: Boolean,
    loading: Boolean,
    anyLoading: Boolean,
    onLoad: () -> Unit,
    onDelete: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(model.name, fontWeight = FontWeight.SemiBold)
                    Text("${formatBytes(model.sizeBytes)} · ${model.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (active) Icon(Icons.Default.CheckCircle, contentDescription = "Loaded", tint = MaterialTheme.colorScheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onLoad, enabled = !anyLoading && !active, modifier = Modifier.weight(1f)) {
                    if (loading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text(if (active) "Loaded" else "Load / Switch")
                }
                IconButton(onClick = onDelete, enabled = !anyLoading) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete model", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun CatalogModelCard(item: ModelCatalogItem, fit: Fit, best: Boolean, busy: Boolean, onDownload: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (item.maker.isNotBlank()) Text(item.maker, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (best) Chip("★ Best for your phone", MaterialTheme.colorScheme.primary)
                if (item.origin == "India") Chip("🇮🇳 India", MaterialTheme.colorScheme.secondary)
                if (!item.chatCapable) Chip("Not a chatbot", MaterialTheme.colorScheme.error)
                when (fit) {
                    Fit.GOOD -> Chip("Fits your phone", MaterialTheme.colorScheme.primary)
                    Fit.TIGHT -> Chip("Tight on RAM", MaterialTheme.colorScheme.secondary)
                    Fit.TOO_BIG -> Chip("Too big for this phone", MaterialTheme.colorScheme.error)
                }
            }
            Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            item.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${formatBytes(item.sizeBytes)} · ${item.ramRequirement}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                OutlinedButton(onClick = onDownload, enabled = !busy) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Download")
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[index])
}

@Composable
private fun Chip(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(color = color.copy(alpha = 0.16f), shape = MaterialTheme.shapes.large) {
        Text(text, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = color)
    }
}
