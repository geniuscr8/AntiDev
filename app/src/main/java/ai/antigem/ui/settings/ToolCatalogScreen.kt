package ai.antigem.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.tools.ToolCatalog
import ai.antigem.domain.model.McpServerState
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.theme.QuotaGreen

/**
 * Settings → Tools: every MCP server with the tools it actually exposes (live from the agent hub), and what each
 * agent can do on its own. Read-only: it explains what is available and where the real permission switch lives.
 */
@Composable
internal fun ToolCatalogScreen(
    mcpServers: List<McpServerState>,
    cardBg: Color,
    cardBorder: BorderStroke
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = L.tools.screen.intro,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text(L.tools.screen.search) },
            leadingIcon = { Icon(Icons.Outlined.Search, null) }
        )

        // ------------------------------------------------------------------ MCP servers
        SectionTitle(L.tools.screen.mcp)
        val servers = mcpServers
            .filter { server ->
                q.isEmpty() || server.name.contains(q, true) ||
                    server.tools.any { it.name.contains(q, true) || it.description.contains(q, true) }
            }
            .sortedWith(compareByDescending<McpServerState> { it.isEnabled }.thenBy { it.name })
        if (servers.isEmpty()) {
            Text(
                text = if (q.isEmpty()) L.tools.screen.mcpEmpty else L.tools.screen.noMatch(q),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        servers.forEach { server ->
            var open by remember(server.name, q) { mutableStateOf(q.isNotEmpty()) }
            val tools = if (q.isEmpty()) server.tools
            else server.tools.filter { it.name.contains(q, true) || it.description.contains(q, true) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = cardBorder
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { open = !open }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (server.isEnabled) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = server.name,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = (if (server.isEnabled) L.common.on else L.common.off) + " · " +
                                    L.tools.screen.toolsCount(server.tools.size),
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                        Icon(
                            imageVector = if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                    if (open) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            if (tools.isEmpty()) {
                                Text(
                                    text = L.tools.screen.noTools,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                            tools.forEach { tool ->
                                Text(
                                    text = tool.name,
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                    color = ClaudeTerracotta
                                )
                                if (tool.description.isNotBlank()) {
                                    Text(
                                        text = tool.description,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------------------ built into the agents
        SectionTitle(L.tools.screen.builtIn)
        Text(
            text = L.tools.screen.builtInHint,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        ToolCatalog.builtIn().forEach { group ->
            val shown = if (q.isEmpty()) group.tools else group.tools.filter { it.contains(q, true) }
            if (shown.isEmpty() && q.isNotEmpty()) return@forEach
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = cardBorder
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = ToolCatalog.agentName(group.agent),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    shown.forEach { tool ->
                        Text(
                            text = "· $tool",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
        if (q.isNotEmpty() && servers.isEmpty() && ToolCatalog.builtIn().none { group ->
                group.tools.any { it.contains(q, true) }
            }) {
            Text(
                text = L.tools.screen.noMatch(q),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = ClaudeTerracotta.copy(alpha = 0.12f)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = ClaudeTerracotta
        )
    }
}
