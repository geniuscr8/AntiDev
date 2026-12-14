package ai.antigem.ui.prompts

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.prompts.PromptLibrary
import ai.antigem.data.prompts.SavedPrompt
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta

/**
 * Settings → Prompts: the saved prompts, the editor and the pin/delete actions. A prompt is inserted into the text
 * box from the chat's Prompts button; it is never sent by itself.
 */
@Composable
internal fun PromptLibraryScreen(
    cardBg: Color,
    cardBorder: BorderStroke
) {
    val prompts = PromptLibrary.ordered()
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedPrompt?>(null) }
    var deleteTarget by remember { mutableStateOf<SavedPrompt?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = L.prompts.settings.intro,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )

        Card(
            modifier = Modifier.fillMaxWidth().clickable {
                editing = null
                editorOpen = true
            },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = ClaudeTerracotta.copy(alpha = 0.10f)),
            border = BorderStroke(1.dp, ClaudeTerracotta.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(ClaudeTerracotta.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Add, null, tint = ClaudeTerracotta, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = L.prompts.settings.new,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (prompts.isEmpty()) {
            Text(
                text = L.prompts.settings.empty,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }

        prompts.forEach { prompt ->
            var menuOpen by remember(prompt.id) { mutableStateOf(false) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = cardBorder
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable {
                                editing = prompt
                                editorOpen = true
                            }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (prompt.pinned) {
                                Text("📌", fontSize = 12.sp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = prompt.title,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (prompt.tags.isNotEmpty()) {
                            Text(
                                text = prompt.tags.joinToString(" · "),
                                fontSize = 11.5.sp,
                                color = ClaudeTerracotta
                            )
                        }
                        Text(
                            text = prompt.body,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = prompt.title,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (prompt.pinned) L.prompts.settings.unpin else L.prompts.settings.pin)
                                },
                                onClick = {
                                    menuOpen = false
                                    PromptLibrary.setPinned(prompt.id, !prompt.pinned)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(L.prompts.settings.duplicate) },
                                onClick = {
                                    menuOpen = false
                                    PromptLibrary.add(
                                        prompt.copy(
                                            id = java.util.UUID.randomUUID().toString(),
                                            title = L.prompts.settings.copyTitle(prompt.title),
                                            pinned = false,
                                            uses = 0
                                        )
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(L.prompts.settings.delete, color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    deleteTarget = prompt
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        PromptEditorDialog(
            initial = editing,
            onSave = { prompt ->
                if (editing == null) PromptLibrary.add(prompt) else PromptLibrary.update(prompt)
                editorOpen = false
                editing = null
            },
            onDismiss = {
                editorOpen = false
                editing = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(L.prompts.settings.deleteTitle(target.title)) },
            text = { Text(L.prompts.settings.deleteBody) },
            confirmButton = {
                TextButton(onClick = {
                    PromptLibrary.delete(target.id)
                    deleteTarget = null
                }) {
                    Text(L.common.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(L.common.cancel) }
            }
        )
    }
}

@Composable
private fun PromptEditorDialog(
    initial: SavedPrompt?,
    onSave: (SavedPrompt) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title ?: "") }
    var body by remember(initial?.id) { mutableStateOf(initial?.body ?: "") }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags?.joinToString(", ") ?: "") }
    val canSave = title.isNotBlank() && body.isNotBlank()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.9f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (initial == null) L.prompts.settings.createTitle else L.prompts.settings.editTitle,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(L.prompts.settings.title) }
                )
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(L.prompts.settings.tags) },
                    placeholder = { Text(L.prompts.settings.tagsHint) }
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 7,
                    maxLines = 14,
                    label = { Text(L.prompts.settings.body) },
                    placeholder = { Text(L.prompts.settings.bodyHint) }
                )
                Text(
                    text = L.prompts.settings.variables,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text(L.common.cancel) }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        enabled = canSave,
                        onClick = {
                            onSave(
                                (initial ?: SavedPrompt(title = title.trim(), body = body.trim())).copy(
                                    title = title.trim(),
                                    body = body.trim(),
                                    tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                )
                            )
                        }
                    ) { Text(L.common.save) }
                }
            }
        }
    }
}
