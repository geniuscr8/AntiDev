package ai.antigem.ui.settings

import android.app.Application
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.ai.Engine
import ai.antigem.data.ai.UsageStore
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.chat.ChatViewModelHolder
import kotlinx.coroutines.launch

/**
 * Settings → Engine: which agent new chats start with, the free failover chain behind the app's own drafts, today's
 * usage and a one-tap test. The chat's own model is still picked from its model pill; this page does not replace it.
 */
@Composable
internal fun EngineSettingsScreen(
    cardBg: Color,
    cardBorder: BorderStroke
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember(context) { Engine.init(context); true }
    val vm = remember(context) {
        ChatViewModelHolder.get(context.applicationContext as Application)
    }
    val scope = rememberCoroutineScope()

    val enabled by vm.enabledAgents.collectAsState()
    val newChatAgent by vm.newChatAgent.collectAsState()
    val usage = remember(context) { UsageStore(context) }
    var today by remember { mutableStateOf(usage.today()) }
    var capText by remember { mutableStateOf(usage.dailyRequestCap.takeIf { it > 0 }?.toString() ?: "") }
    var fallbackOn by remember { mutableStateOf(Engine.freeFallbackEnabled) }
    var testing by remember { mutableStateOf(false) }
    var testText by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(true) }
    var tick by remember { mutableStateOf(0) } // re-reads usage and cooldowns

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = L.engine.screen.intro,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )

        // ---------------------------------------------------------------- new chats
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = L.engine.screen.newChatAgent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = L.engine.screen.newChatAgentHint,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                val agents = (if (enabled.isEmpty()) AgentKind.entries.toSet() else enabled).sortedBy { it.ordinal }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    agents.forEach { agent ->
                        FilterChip(
                            selected = agent == newChatAgent,
                            onClick = { vm.claudePrefs.setNewChatAgent(agent) },
                            label = { Text(agentLabel(agent), fontSize = 12.5.sp) }
                        )
                    }
                }
            }
        }

        // ---------------------------------------------------------------- failover chain
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = L.engine.screen.failover,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = L.engine.screen.failoverHint,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = fallbackOn,
                        onCheckedChange = {
                            fallbackOn = it
                            Engine.freeFallbackEnabled = it
                        }
                    )
                }

                Engine.chain().forEach { candidate ->
                    tick // cooldown state is time-based: a new tick re-reads it
                    val cooling = Engine.isCoolingDown(candidate.providerId)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (cooling) Color(0xFFE0A800) else QuotaGreen)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = candidate.displayName,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = candidate.model,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                        if (cooling) {
                            Text(
                                text = L.engine.screen.coolingDown,
                                fontSize = 11.5.sp,
                                color = Color(0xFFE0A800)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        Engine.resetCooldowns()
                        tick++
                    }) {
                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.engine.screen.reset)
                    }
                    TextButton(
                        enabled = !testing,
                        onClick = {
                            if (testing) return@TextButton
                            testing = true
                            testText = null
                            scope.launch {
                                runCatching {
                                    Engine.generate(
                                        system = "You are a connectivity test. Follow the instruction exactly.",
                                        user = "Reply with the single word OK.",
                                        maxTokens = 16
                                    )
                                }.onSuccess { reply ->
                                    testOk = true
                                    testText = L.engine.screen.testOk(
                                        reply.providerId,
                                        reply.model,
                                        reply.millis,
                                        reply.text.take(60)
                                    )
                                    today = usage.today()
                                }.onFailure { error ->
                                    testOk = false
                                    testText = L.engine.screen.testFailed(error.message ?: error.javaClass.simpleName)
                                }
                                testing = false
                            }
                        }
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (testing) L.engine.screen.testing else L.engine.screen.test)
                    }
                }
                testText?.let { text ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (testOk) QuotaGreen.copy(alpha = 0.10f) else MaterialTheme.colorScheme.error.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = text,
                            modifier = Modifier.padding(10.dp),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = if (testOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // ---------------------------------------------------------------- today's usage
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = L.engine.screen.today,
                        modifier = Modifier.weight(1f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(onClick = {
                        today = usage.today()
                        tick++
                    }) {
                        Text(L.engine.screen.refresh)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Stat(L.engine.screen.requests, today.requests.toString())
                    Stat(L.engine.screen.estimatedTokens, today.estimatedTokens.toString())
                }
                if (today.byProvider.isNotEmpty()) {
                    Text(
                        text = today.byProvider.entries.sortedByDescending { it.value }
                            .joinToString("  ·  ") { "${it.key} ${it.value}" },
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
                OutlinedTextField(
                    value = capText,
                    onValueChange = { text ->
                        val digits = text.filter { it.isDigit() }.take(6)
                        capText = digits
                        usage.dailyRequestCap = digits.toIntOrNull() ?: 0
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(L.settings.dialog.dailyRequestCapLabel) },
                    supportingText = { Text(L.settings.dialog.dailyRequestCapHint, fontSize = 11.5.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(
            text = value,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = ClaudeTerracotta
        )
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}

private fun agentLabel(agent: AgentKind): String = when (agent) {
    AgentKind.AGY -> L.common.antigravity
    AgentKind.CLAUDE -> L.common.claudeCode
    AgentKind.OPENCODE -> "OpenCode"
    AgentKind.CODEX -> L.common.codex
    AgentKind.DSH -> L.common.deepseekHarness
    AgentKind.LOCAL -> L.common.onDevice
}
