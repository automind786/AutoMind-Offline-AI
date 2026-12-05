package com.automind.offlineai.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.automind.offlineai.AutoMindViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
val onDeleteSession: (String) -> Unit = {}
val onRegenerate: () -> Unit = {}

@Composable
fun ChatScreen(
    viewModel: AutoMindViewModel,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }

    LaunchedEffect(state.activeSession?.messages?.size, state.streamingMessage) {
        val count = (state.activeSession?.messages?.size ?: 0) + (if (state.streamingMessage.isNotEmpty()) 1 else 0)
        if (count > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Color(0xFF171717),
                modifier = Modifier.width(300.dp)
            ) {
                Spacer(Modifier.height(18.dp))
                OutlinedButton(
                    onClick = {
                        viewModel.createNewSession()
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("+ New chat", color = Color(0xFFECECEC))
                }

                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        onOpenModels()
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "Models · ${state.activeModel?.name ?: "Select model"}",
                        color = Color(0xFFECECEC),
                        maxLines = 1
                    )
                }

                Spacer(Modifier.height(18.dp))
                Text(
                    "Your chats",
                    color = Color(0xFFB4B4B4),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(8.dp))

                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(state.sessions) { session ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .background(
                                    if (session.id == state.selectedSessionId) Color(0xFF2F2F2F) else Color.Transparent,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    viewModel.selectSession(session.id)
                                    scope.launch { drawerState.close() }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = session.title.ifBlank { "New chat" },
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                                fontSize = 14.sp
                            )
                            IconButton(
                                onClick = { viewModel.deleteSession(session.id) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = Color(0xFF8E8E93),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Divider(color = Color(0xFF2F2F2F))
                TextButton(
                    onClick = {
                        onOpenSettings()
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Text("⚙ Settings & Hardware", color = Color(0xFFB4B4B4))
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF2F2F2F),
                            modifier = Modifier.clickable { onOpenModels() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            if (state.activeModel != null) Color(0xFF10A37F) else Color(0xFFE57373),
                                            CircleShape
                                        )
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = state.activeModel?.name ?: "Select Model ▾",
                                    color = Color(0xFFECECEC),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu", tint = Color(0xFFECECEC))
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.createNewSession() }) {
                            Icon(Icons.Default.Add, contentDescription = "New", tint = Color(0xFFECECEC))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF212121))
                )
            },
            containerColor = Color(0xFF212121)
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                val currentMessages = state.activeSession?.messages ?: emptyList()

                if (currentMessages.isEmpty() && state.streamingMessage.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("AutoMind Offline AI", color = Color(0xFFECECEC), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text("100% On-Device · Zero Internet Needed", color = Color(0xFFB4B4B4), fontSize = 14.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(currentMessages) { msg ->
                            if (msg.isUser) {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = Color(0xFF2F2F2F),
                                        modifier = Modifier.widthIn(max = 300.dp)
                                    ) {
                                        Text(
                                            text = msg.content,
                                            color = Color(0xFFECECEC),
                                            modifier = Modifier.padding(14.dp),
                                            fontSize = 15.sp
                                        )
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = msg.content,
                                        color = Color(0xFFECECEC),
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        Text(
                                            text = "Copy",
                                            color = Color(0xFF8E8E93),
                                            fontSize = 12.sp,
                                            modifier = Modifier
                                                .clickable {
                                                    clipboardManager.setText(AnnotatedString(msg.content))
                                                    Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (state.streamingMessage.isNotEmpty()) {
                            item {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = state.streamingMessage,
                                        color = Color(0xFFECECEC),
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text("Generating...", color = Color(0xFF10A37F), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                // Input Bar (ChatGPT Capsule)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .background(Color(0xFF2F2F2F), RoundedCornerShape(28.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Message AutoMind...", color = Color(0xFF8E8E93), fontSize = 15.sp) },
                        modifier = Modifier.weight(1f),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = Color(0xFFECECEC),
                            unfocusedTextColor = Color(0xFFECECEC),
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        maxLines = 4
                    )

                    if (state.isGenerating) {
                        IconButton(
                            onClick = { viewModel.stopGeneration() },
                            modifier = Modifier
                                .size(36.dp)
                                .background(Color.White, CircleShape)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Color.Black, modifier = Modifier.size(20.dp))
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    val prompt = inputText.trim()
                                    inputText = ""
                                    viewModel.sendMessage(prompt)
                                }
                            },
                            enabled = inputText.isNotBlank(),
                            modifier = Modifier
                                .size(36.dp)
                                .background(if (inputText.isNotBlank()) Color.White else Color(0xFF424242), CircleShape)
                        ) {
                            Icon(
                                Icons.Default.Send,
                                contentDescription = "Send",
                                tint = if (inputText.isNotBlank()) Color.Black else Color(0xFF8E8E93),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
