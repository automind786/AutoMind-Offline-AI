package com.automind.offlineai.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(initialPrompt: String, initialTemperature: Float, initialThreads: Int, initialContextSize: Int, onDismiss: () -> Unit, onSave: (String, Float, Int, Int) -> Unit) {
    var prompt by remember(initialPrompt) { mutableStateOf(initialPrompt) }
    var temperature by remember(initialTemperature) { mutableFloatStateOf(initialTemperature) }
    var threads by remember(initialThreads) { mutableIntStateOf(initialThreads) }
    var contextSize by remember(initialContextSize) { mutableIntStateOf(initialContextSize) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant, dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
            Text("Personalize your on-device assistant", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Text("System prompt", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 7, shape = RoundedCornerShape(18.dp), placeholder = { Text("How should AutoMind respond?") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Temperature"); Text("%.2f".format(temperature), color = MaterialTheme.colorScheme.primary) }
            Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 0.1f..1.5f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("CPU threads"); Text(threads.toString(), color = MaterialTheme.colorScheme.primary) }
            Slider(value = threads.toFloat(), onValueChange = { threads = it.toInt().coerceIn(1, 8) }, valueRange = 1f..8f, steps = 6)
            Text("Context size", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Tokens"); Text(contextSize.toString(), color = MaterialTheme.colorScheme.primary) }
            Slider(value = contextSize.toFloat(), onValueChange = { contextSize = (it.toInt() / 256 * 256).coerceIn(512, 8192) }, valueRange = 512f..8192f, steps = 29)
            Text("Context size and CPU threads are applied when you load the model again. Larger contexts use more RAM.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Cancel") }; Button(onClick = { onSave(prompt, temperature, threads, contextSize); onDismiss() }) { Text("Save") } }
        }
    }
}
