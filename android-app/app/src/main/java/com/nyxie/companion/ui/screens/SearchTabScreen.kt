package com.nyxie.companion.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.AiChatMessage
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.components.AuthenticAppIcon
import com.nyxie.companion.ui.components.CinemaCard
import org.json.JSONObject

private data class SearchEngineSpec(
    val id: String,
    val label: String,
    val accent: Color,
    val phoneUrlTemplate: String,
    val aiProviderId: String? = null,
)

@Composable
fun SearchTabScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    connected: Boolean,
    aiMessages: List<AiChatMessage>,
    ollamaModels: List<String>,
) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedEngine by remember { mutableStateOf("google") }
    var aiProviderOverride by remember { mutableStateOf<String?>(null) }

    val engines = remember {
        listOf(
            SearchEngineSpec("google", "Google", Color(0xFF4285F4), "https://www.google.com/search?q=%s"),
            SearchEngineSpec("claude", "Claude", Color(0xFFD97757), "https://claude.ai/new?q=%s", aiProviderId = "claude"),
            SearchEngineSpec("chatgpt", "Codex / GPT", Color(0xFF10A37F), "https://chatgpt.com/?q=%s", aiProviderId = "codex"),
            SearchEngineSpec("gemini", "Gemini", Color(0xFF818CF8), "https://gemini.google.com/app", aiProviderId = "gemini"),
            SearchEngineSpec("youtube", "YouTube", Color(0xFFEF4444), "https://www.youtube.com/results?search_query=%s"),
            SearchEngineSpec("github", "GitHub", Color(0xFFE2E8F0), "https://github.com/search?q=%s"),
        )
    }

    val activeSpec = engines.first { it.id == selectedEngine }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp

        val searchCard: @Composable (Modifier) -> Unit = { mod ->
            CinemaCard(theme = theme, modifier = mod, padding = if (wide) 12.dp else 14.dp) {
                Text("UNIVERSAL SEARCH & AI COMMAND", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    engines.forEach { eng ->
                        FilterChip(
                            selected = selectedEngine == eng.id,
                            onClick = {
                                selectedEngine = eng.id
                                if (eng.aiProviderId != null) {
                                    aiProviderOverride = eng.aiProviderId
                                }
                            },
                            leadingIcon = { AuthenticAppIcon(eng.id, eng.accent, size = 15.dp) },
                            label = { Text(eng.label, fontSize = 11.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Ask or search ${activeSpec.label}...", fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (activeSpec.aiProviderId != null) {
                        Button(
                            onClick = {
                                val q = query.trim()
                                if (q.isNotEmpty()) {
                                    val prov = activeSpec.aiProviderId
                                    val defModel = when (prov) {
                                        "claude" -> "claude-3-7-sonnet-latest"
                                        "codex" -> "gpt-4o-mini"
                                        "gemini" -> "gemini-2.5-flash"
                                        else -> "nyxie-offline"
                                    }
                                    aiProviderOverride = prov
                                    client.sendAiMessage(q, prov, defModel)
                                    query = ""
                                }
                            },
                            enabled = query.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.background),
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ask ${activeSpec.label}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = {
                                val q = query.trim()
                                if (q.isNotEmpty()) {
                                    client.sendDeckAction("browser.search", JSONObject().put("query", q).put("engine", selectedEngine))
                                    query = ""
                                }
                            },
                            enabled = connected && query.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.background),
                        ) {
                            Icon(Icons.Default.DesktopWindows, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Search PC", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val q = query.trim()
                            if (q.isNotEmpty()) {
                                val tpl = activeSpec.phoneUrlTemplate
                                val url = tpl.replace("%s", Uri.encode(q))
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                query = ""
                            }
                        },
                        enabled = query.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, theme.cardBorder),
                    ) {
                        Icon(Icons.Default.PhoneAndroid, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Browser", fontSize = 12.sp)
                    }
                }
            }
        }

        val chatBox: @Composable (Modifier) -> Unit = { mod ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = theme.surface.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, theme.cardBorder),
                modifier = mod,
            ) {
                AiChatScreen(
                    client = client,
                    theme = theme,
                    messages = aiMessages,
                    ollamaModels = ollamaModels,
                    selectedProviderOverride = aiProviderOverride,
                )
            }
        }

        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(modifier = Modifier.weight(0.92f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    searchCard(Modifier.fillMaxWidth())
                }
                chatBox(Modifier.weight(1.08f).fillMaxHeight())
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                searchCard(Modifier.fillMaxWidth())
                chatBox(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}
