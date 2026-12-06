package com.automind.offlineai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.automind.offlineai.ui.ChatScreen
import com.automind.offlineai.ui.ModelManagerScreen
import com.automind.offlineai.ui.SettingsSheet
import com.automind.offlineai.ui.theme.AutoMindTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AutoMindViewModel by viewModels {
        AutoMindViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoMindTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                var showModels by remember { mutableStateOf(false) }
                var showSettings by remember { mutableStateOf(false) }

                            BackHandler(enabled = showModels || showSettings) {
                if (showModels) {
                    showModels = false
                } else if (showSettings) {
                    showSettings = false
                }
            }

            if (showModels) {
                    ModelManagerScreen(
                        state = state,
                        onBack = { showModels = false },
                        onDownload = viewModel::downloadModel,
                        onDownloadCustom = viewModel::downloadCustomModel,
                        onImport = viewModel::importModel,
                        onLoad = viewModel::loadModel,
                        onDelete = viewModel::deleteModel,
                        onUnload = viewModel::unloadModel,
                        onCancelDownload = viewModel::cancelDownload
                    )
                } else {
                    ChatScreen(
                        state = state,
                        onOpenModels = { showModels = true },
                        onOpenSettings = { showSettings = true },
                        onNewChat = viewModel::newChat,
                        onSelectSession = viewModel::selectSession,
                        onDeleteSession = viewModel::deleteSession,
                        onRegenerate = viewModel::regenerateLastResponse,
                        onSend = viewModel::sendMessage,
                        onStop = viewModel::stopGeneration,
                        onSetMode = viewModel::setMode,
                        onAttachDocument = viewModel::attachDocument,
                        onClearDocument = viewModel::clearDocument,
                        onDownloadModel = viewModel::downloadModel,
                        exportChat = viewModel::exportChatText
                    )
                }

                if (showSettings) {
                    SettingsSheet(
                        state = state,
                        onDismiss = { showSettings = false },
                        onSave = viewModel::saveSettings
                    )
                }
            }
        }
    }
}

class AutoMindViewModelFactory(
    private val application: android.app.Application
) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AutoMindViewModel::class.java)) {
            return AutoMindViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
