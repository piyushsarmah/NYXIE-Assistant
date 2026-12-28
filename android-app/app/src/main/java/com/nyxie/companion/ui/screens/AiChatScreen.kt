package com.nyxie.companion.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.AiChatMessage
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.components.AuthenticAppIcon
import com.nyxie.companion.ui.components.CinemaCard

@Composable
fun AiChatScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    messages: List<AiChatMessage>,
    ollamaModels: List<String>,
    selectedProviderOverride: String? = null,
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val aiBusy by client.aiBusy.collectAsState()
    val caps by client.aiCapabilities.collectAsState()

    var provider by remember { mutableStateOf("offline") }
    var executionMode by remember { mutableStateOf("auto") }
    var model by remember { mutableStateOf("nyxie-offline") }
    var prompt by remember { mutableStateOf("") }
    var showConfig by remember { mutableStateOf(false) }

    var ollamaUrl by remember { mutableStateOf("http://127.0.0.1:11434") }
    var openAiKey by remember { mutableStateOf("") }
    var geminiKey by remember { mutableStateOf("") }
    var claudeKey by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedProviderOverride) {
        if (!selectedProviderOverride.isNullOrBlank()) {
            provider = selectedProviderOverride
            model = when (selectedProviderOverride) {
                "claude" -> "claude-3-7-sonnet-latest"
                "openai", "codex" -> "gpt-4o-mini"
                "gemini" -> "gemini-2.5-flash"
                "ollama" -> ollamaModels.firstOrNull() ?: "llama3.2"
                else -> "nyxie-offline"
            }
        }
    }

    val providers = listOf(
        "offline" to "NYXIE Router",
        "claude" to "Claude",
        "codex" to "Codex / ChatGPT",
        "gemini" to "Gemini",
        "ollama" to "Ollama (Local)",
    )

    val isExternal = provider in setOf("claude", "codex", "openai", "gemini")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("AI AGENTS & ROUTER", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (isExternal) "External CLI / API (Internet required)" else "Local PC / Offline Engine",
                    color = theme.textMuted,
                    fontSize = 9.sp,
                )
            }
            Row {
                IconButton(onClick = {
                    client.refreshAiModels()
                    showConfig = !showConfig
                }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Tune, contentDescription = "AI Settings", tint = theme.primary, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = { client.clearAiMessages() }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Clear", tint = theme.textMuted, modifier = Modifier.size(17.dp))
                }
            }
        }

        // Provider extension pills with authentic brand icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            providers.forEach { (id, label) ->
                FilterChip(
                    selected = provider == id,
                    onClick = {
                        provider = id
                        model = when (id) {
                            "offline" -> "nyxie-offline"
                            "ollama" -> ollamaModels.firstOrNull() ?: "llama3.2"
                            "codex" -> "gpt-4o-mini"
                            "gemini" -> "gemini-2.5-flash"
                            "claude" -> "claude-3-7-sonnet-latest"
                            else -> "nyxie-offline"
                        }
                    },
                    leadingIcon = { AuthenticAppIcon(id, theme.primary, size = 14.dp) },
                    label = { Text(label, fontSize = 11.sp) },
                )
            }
        }

        if (showConfig) {
            val clisObj = caps?.optJSONObject("clis")
            val keysObj = caps?.optJSONObject("api_keys")
            CinemaCard(theme = theme, padding = 10.dp) {
                Text("AI PROVIDERS CONFIGURATION", color = theme.secondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                // Capability status summary
                val claudeCli = clisObj?.optJSONObject("claude")?.optBoolean("installed") == true
                val codexCli = clisObj?.optJSONObject("codex")?.optBoolean("installed") == true
                val geminiCli = clisObj?.optJSONObject("gemini")?.optBoolean("installed") == true
                Text(
                    "CLI Installed -> Claude: ${if (claudeCli) "Yes" else "No"} · Codex: ${if (codexCli) "Yes" else "No"} · Gemini: ${if (geminiCli) "Yes" else "No"}",
                    color = theme.textMuted,
                    fontSize = 10.sp,
                )
                Text(
                    "API Keys Saved -> OpenAI: ${if (keysObj?.optBoolean("openai") == true) "Yes" else "No"} · Gemini: ${if (keysObj?.optBoolean("gemini") == true) "Yes" else "No"} · Claude: ${if (keysObj?.optBoolean("claude") == true) "Yes" else "No"}",
                    color = theme.teal,
                    fontSize = 10.sp,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("auto" to "Auto", "cli" to "CLI Only", "api" to "API Only", "offline" to "Offline").forEach { (mId, mLabel) ->
                        FilterChip(selected = executionMode == mId, onClick = { executionMode = mId }, label = { Text(mLabel, fontSize = 10.sp) })
                    }
                }
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(value = ollamaUrl, onValueChange = { ollamaUrl = it }, label = { Text("Ollama Local URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = openAiKey,
                        onValueChange = { openAiKey = it },
                        label = { Text("OpenAI Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = { geminiKey = it },
                        label = { Text("Gemini Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = claudeKey,
                    onValueChange = { claudeKey = it },
                    label = { Text("Anthropic Claude Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.anthropic.com/"))) }) { Text("Claude Key", fontSize = 10.sp) }
                    TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.openai.com/api-keys"))) }) { Text("OpenAI Key", fontSize = 10.sp) }
                    TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }) { Text("Gemini Key", fontSize = 10.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            client.updateAiSettings(provider, model, ollamaUrl, openAiKey, geminiKey, claudeKey, executionMode)
                            openAiKey = ""; geminiKey = ""; claudeKey = ""
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Save Settings", fontSize = 11.sp) }
                    OutlinedButton(
                        onClick = {
                            testResult = "Testing $provider..."
                            client.testAiProvider(provider, model) { ok, reply ->
                                testResult = if (ok) "OK: ${reply.take(60)}" else "Error: ${reply.take(90)}"
                            }
                        },
                        border = BorderStroke(1.dp, theme.cardBorder),
                    ) { Text("Test", fontSize = 11.sp) }
                }
                testResult?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, color = theme.teal, fontSize = 10.sp)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    CinemaCard(theme = theme, tint = theme.secondary, padding = 16.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = theme.secondary.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, theme.secondary.copy(alpha = 0.5f)),
                                modifier = Modifier.size(52.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    AuthenticAppIcon(provider, theme.secondary, size = 26.dp)
                                }
                            }
                            Text("NYXIE AI Assistant", color = theme.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Ask about your laptop, run commands, search the web, or chat via Claude, Codex/ChatGPT, Gemini & Ollama.",
                                color = theme.textMuted,
                                fontSize = 11.sp,
                            )
                            Spacer(Modifier.height(4.dp))
                            val starters = listOf(
                                Triple("GPU & CPU Temp", "What is my GPU and CPU temperature?", Icons.Default.Memory),
                                Triple("Open VS Code", "Open VS Code", Icons.Default.Code),
                                Triple("Plan My Day", "Summarize my tasks for today", Icons.Default.EventNote),
                                Triple("Quick Search", "Search Google for latest AI news", Icons.Default.TravelExplore),
                            )
                            starters.chunked(2).forEach { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { (title, cmd, ic) ->
                                        Surface(
                                            onClick = { client.sendAiMessage(cmd, provider, model) },
                                            shape = RoundedCornerShape(14.dp),
                                            color = theme.surfaceElevated,
                                            border = BorderStroke(1.dp, theme.cardBorder),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(ic, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(16.dp))
                                                Text(title, color = theme.text, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isUser) theme.secondary.copy(alpha = 0.22f) else theme.surface,
                    border = BorderStroke(1.dp, theme.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isUser) "YOU" else msg.provider.uppercase(),
                                color = if (isUser) theme.secondary else theme.teal,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (isUser) {
                                    IconButton(onClick = { client.sendAiMessage(msg.content, provider, model) }, modifier = Modifier.size(22.dp)) {
                                        Icon(Icons.Default.Refresh, "Retry", tint = theme.textMuted, modifier = Modifier.size(14.dp))
                                    }
                                }
                                IconButton(onClick = { clipboard.setText(AnnotatedString(msg.content)) }, modifier = Modifier.size(22.dp)) {
                                    Icon(Icons.Default.ContentCopy, "Copy", tint = theme.textMuted, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        FormattedChatContent(msg.content, theme) { code ->
                            clipboard.setText(AnnotatedString(code))
                        }
                    }
                }
            }
            if (aiBusy) {
                item {
                    Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = theme.teal)
                            Text("Waiting for $provider response...", color = theme.textMuted, fontSize = 11.sp)
                        }
                        TextButton(onClick = { client.stopAiWaiting() }) {
                            Text("Stop", color = Color(0xFFEF4444), fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = theme.surface,
            border = BorderStroke(1.dp, theme.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = { Text("Ask ${providers.firstOrNull { it.first == provider }?.second ?: provider} anything...", color = theme.textMuted, fontSize = 12.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = theme.text,
                        unfocusedTextColor = theme.text,
                    ),
                )
                FilledIconButton(
                    onClick = {
                        val q = prompt.trim()
                        if (q.isNotEmpty()) {
                            client.sendAiMessage(q, provider, model)
                            prompt = ""
                        }
                    },
                    modifier = Modifier.size(40.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = theme.secondary, contentColor = Color.White),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun FormattedChatContent(
    content: String,
    theme: NyxieThemeSpec,
    onCopyCode: (String) -> Unit,
) {
    // Render ```code``` fenced blocks in monospace surfaces cleanly
    val parts = remember(content) { content.split("```") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEachIndexed { idx, chunk ->
            if (idx % 2 == 1) {
                val lines = chunk.lines()
                val lang = lines.firstOrNull()?.trim()?.takeIf { it.length <= 16 && !it.contains(" ") } ?: ""
                val codeBody = (if (lang.isNotEmpty()) lines.drop(1) else lines).joinToString("\n").trimEnd()
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = theme.surfaceElevated,
                    border = BorderStroke(1.dp, theme.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(lang.uppercase().ifBlank { "CODE" }, color = theme.secondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { onCopyCode(codeBody) }, modifier = Modifier.size(20.dp)) {
                                Icon(Icons.Default.ContentCopy, "Copy code", tint = theme.textMuted, modifier = Modifier.size(13.dp))
                            }
                        }
                        Text(
                            text = codeBody,
                            color = theme.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                }
            } else if (chunk.isNotBlank()) {
                Text(chunk.trim(), color = theme.text, fontSize = 13.sp)
            }
        }
    }
}
