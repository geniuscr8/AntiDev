package ai.antigem.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.telegram.TelegramManager
import kotlinx.coroutines.launch
import ai.antigem.i18n.L

/** The row on Settings → Agents that opens [TelegramSettingsScreen]. */
@Composable
fun TelegramEntryRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val state by TelegramManager.state.collectAsState()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Send, null, tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(L.telegram.settings.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        state.pairedChatId != null -> L.telegram.settings.paired
                        state.configured -> L.telegram.settings.savedNotPaired
                        else -> L.telegram.settings.notSetUp
                    },
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Settings → Agents → Telegram: bot token, pairing and status for [TelegramManager]. The token field
 * is never pre-filled (only its last four characters are shown as a hint once saved).
 */
@Composable
fun TelegramSettingsScreen(onClose: () -> Unit) {
    val state by TelegramManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    var token by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var pairingCode by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, L.common.close) }
                    Text(L.telegram.settings.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(L.telegram.settings.subtitle, fontSize = 12.5.sp, color = muted, lineHeight = 17.sp)

                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(L.telegram.settings.status, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when {
                                    state.pairedChatId != null -> L.telegram.settings.pairedToChat(state.pairedChatId ?: "")
                                    state.configured -> L.telegram.settings.savedNotPaired
                                    else -> L.telegram.settings.notSetUp
                                },
                                fontSize = 12.5.sp,
                                color = muted
                            )
                            state.botUsername?.let { username ->
                                Text(
                                    L.telegram.settings.botUsername(username),
                                    fontSize = 12.5.sp,
                                    color = muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (state.configured) {
                                Text(
                                    if (state.polling) L.telegram.settings.pollingOn else L.telegram.settings.pollingOff,
                                    fontSize = 12.5.sp,
                                    color = muted
                                )
                            }
                        }
                    }

                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(L.telegram.settings.botToken, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                token, { token = it },
                                label = { Text(L.telegram.settings.botTokenLabel) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TelegramManager.tokenHint()?.let { hint ->
                                Spacer(Modifier.height(6.dp))
                                Text(L.telegram.settings.savedTokenHint(hint), fontSize = 12.sp, color = muted)
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = {
                                        if (token.isBlank()) {
                                            result = L.telegram.settings.tokenRequired
                                        } else {
                                            testing = true
                                            result = null
                                            scope.launch {
                                                TelegramManager.testToken(token)
                                                    .onSuccess { username ->
                                                        TelegramManager.setBotUsername(username)
                                                        result = L.telegram.settings.testOk(username)
                                                    }
                                                    .onFailure { result = it.message ?: L.telegram.settings.tokenRequired }
                                                testing = false
                                            }
                                        }
                                    },
                                    enabled = !testing,
                                    shape = RoundedCornerShape(12.dp)
                                ) { Text(L.telegram.settings.testConnection) }
                                Button(
                                    onClick = {
                                        TelegramManager.saveToken(token)
                                        token = ""
                                        result = L.telegram.settings.saved
                                    },
                                    enabled = token.isNotBlank() && !testing,
                                    shape = RoundedCornerShape(12.dp)
                                ) { Text(L.telegram.settings.saveToken) }
                                if (testing) CircularProgressIndicator(Modifier.size(18.dp))
                            }
                            result?.let {
                                Spacer(Modifier.height(8.dp))
                                Text(it, fontSize = 12.5.sp, color = muted)
                            }
                        }
                    }

                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(L.telegram.settings.pairing, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(L.telegram.settings.pairingInstructions, fontSize = 12.5.sp, color = muted, lineHeight = 17.sp)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { pairingCode = TelegramManager.generatePairingCode() },
                                    enabled = state.configured,
                                    shape = RoundedCornerShape(12.dp)
                                ) { Text(L.telegram.settings.generateCode) }
                                if (state.pairedChatId != null) {
                                    OutlinedButton(
                                        onClick = { TelegramManager.unpair() },
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text(L.telegram.settings.unpair) }
                                }
                            }
                            if (state.pairedChatId != null) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            TelegramManager.sendMessage("AntiDev Telegram test message ✓")
                                                .onSuccess { result = L.telegram.settings.testSent }
                                                .onFailure { result = "${L.telegram.settings.testFailed} (${it.message ?: "error"})" }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) { Text(L.telegram.settings.sendTest) }
                                result?.let {
                                    Spacer(Modifier.height(6.dp))
                                    Text(it, fontSize = 12.5.sp, color = muted)
                                }
                            }
                            pairingCode?.let { code ->
                                Spacer(Modifier.height(10.dp))
                                Text(L.telegram.settings.pairingCode(code), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(L.telegram.settings.pairingCodeHint, fontSize = 12.sp, color = muted)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(L.telegram.settings.commandsHelp, fontSize = 12.5.sp, color = muted, lineHeight = 17.sp)
                        }
                    }

                    if (state.configured) {
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(L.telegram.settings.removeTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        TelegramManager.clearToken()
                                        token = ""
                                        pairingCode = null
                                        result = null
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) { Text(L.telegram.settings.removeToken, color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
    }
}
