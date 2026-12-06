package com.automind.offlineai.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.automind.offlineai.AutoMindUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    state: AutoMindUiState,
    onDismiss: () -> Unit,
    onSave: (String, Float, Int, Int, String, Boolean, String) -> Unit
) {
    var prompt by remember(state.systemPrompt) { mutableStateOf(state.systemPrompt) }
    var temperature by remember(state.temperature) { mutableFloatStateOf(state.temperature) }
    var threads by remember(state.threads) { mutableIntStateOf(state.threads) }
    var contextSize by remember(state.contextSize) { mutableIntStateOf(state.contextSize) }
    var profile by remember(state.userProfile) { mutableStateOf(state.userProfile) }
    var deepThinking by remember(state.deepThinking) { mutableStateOf(state.deepThinking) }
    var speechLang by remember(state.speechLang) { mutableStateOf(state.speechLang) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant, dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
            Text("Personalize your on-device assistant", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

            Text("About you (optional)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = profile, onValueChange = { profile = it.take(500) }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                placeholder = { Text("e.g. Mera naam Rahul hai. Main clerk hu, Hindi me jawab dena.") }
            )
            Text("Stays on this phone. The assistant uses it to personalise answers.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Deep thinking", style = MaterialTheme.typography.titleMedium)
                    Text("Qwen3 / Qwen3.5 reason step by step before answering. Smarter on hard questions, but slower.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = deepThinking, onCheckedChange = { deepThinking = it })
            }

            Text("Voice input language", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = speechLang == "hi-IN", onClick = { speechLang = "hi-IN" }, label = { Text("हिन्दी / Hinglish") })
                FilterChip(selected = speechLang == "en-IN", onClick = { speechLang = "en-IN" }, label = { Text("English (India)") })
            }

            Text("Custom mode prompt", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, shape = RoundedCornerShape(18.dp), placeholder = { Text("Used when the ⚙️ Custom mode is selected") })

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Creativity (temperature)"); Text("%.2f".format(temperature), color = MaterialTheme.colorScheme.primary) }
            Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 0.1f..1.5f)
            Text("Lower = more precise and factual. 0.4 to 0.7 is best for most questions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("CPU threads"); Text(threads.toString(), color = MaterialTheme.colorScheme.primary) }
            Slider(value = threads.toFloat(), onValueChange = { threads = it.toInt().coerceIn(1, 8) }, valueRange = 1f..8f, steps = 6)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Context size (tokens)"); Text(contextSize.toString(), color = MaterialTheme.colorScheme.primary) }
            Slider(value = contextSize.toFloat(), onValueChange = { contextSize = (it.toInt() / 256 * 256).coerceIn(512, 8192) }, valueRange = 512f..8192f, steps = 29)
            Text("Context size and CPU threads are applied when you load the model again. Larger contexts use more RAM but remember more (and read longer documents).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = { onSave(prompt, temperature, threads, contextSize, profile, deepThinking, speechLang); onDismiss() }) { Text("Save") }
            }
        }
    }
}
