package ai.antigem.ui.persona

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
import androidx.compose.material.icons.rounded.Check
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
import ai.antigem.data.persona.Persona
import ai.antigem.data.persona.PersonaStore
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta

/**
 * Settings → Persona: the library of voices, the default one and the editor. A persona is a name, an emoji, a short
 * description (for the picker) and the text the model is told to stay in.
 */
@Composable
internal fun PersonaSettingsScreen(
    cardBg: Color,
    cardBorder: BorderStroke
) {
    val personas = PersonaStore.personas.toList()
    val defaultId = PersonaStore.defaultPersona
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Persona?>(null) }
    var deleteTarget by remember { mutableStateOf<Persona?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = L.persona.settings.intro,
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
                    text = L.persona.settings.new,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (personas.isEmpty()) {
            Text(
                text = L.persona.settings.empty,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }

        personas.forEach { persona ->
            var menuOpen by remember(persona.id) { mutableStateOf(false) }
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
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(persona.emoji, fontSize = 21.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable {
                                editing = persona
                                editorOpen = true
                            }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = persona.name,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (persona.id == defaultId) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = ClaudeTerracotta.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = L.persona.settings.defaultBadge,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ClaudeTerracotta
                                    )
                                }
                            }
                        }
                        if (persona.description.isNotBlank()) {
                            Text(
                                text = persona.description,
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = persona.name,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(L.persona.settings.setDefault) },
                                leadingIcon = { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    PersonaStore.setDefault(persona.id)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(L.persona.settings.duplicate) },
                                onClick = {
                                    menuOpen = false
                                    PersonaStore.add(
                                        persona.copy(
                                            id = java.util.UUID.randomUUID().toString(),
                                            name = L.persona.settings.copyName(persona.name)
                                        )
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(L.persona.settings.delete, color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    deleteTarget = persona
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        PersonaEditorDialog(
            initial = editing,
            onSave = { persona ->
                if (editing == null) PersonaStore.add(persona) else PersonaStore.update(persona)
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
            title = { Text(L.persona.settings.deleteTitle(target.name)) },
            text = { Text(L.persona.settings.deleteBody) },
            confirmButton = {
                TextButton(onClick = {
                    PersonaStore.delete(target.id)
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
private fun PersonaEditorDialog(
    initial: Persona?,
    onSave: (Persona) -> Unit,
    onDismiss: () -> Unit
) {
    var emoji by remember(initial?.id) { mutableStateOf(initial?.emoji ?: "🙂") }
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var description by remember(initial?.id) { mutableStateOf(initial?.description ?: "") }
    var prompt by remember(initial?.id) { mutableStateOf(initial?.prompt ?: "") }
    val canSave = name.isNotBlank() && prompt.isNotBlank()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.9f),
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
                    text = if (initial == null) L.persona.settings.createTitle else L.persona.settings.editTitle,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { emoji = it.take(8) },
                        modifier = Modifier.width(84.dp),
                        singleLine = true,
                        label = { Text(L.persona.settings.emoji, fontSize = 12.sp) }
                    )
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(60) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(L.persona.settings.name) }
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(L.persona.settings.description) }
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    maxLines = 12,
                    label = { Text(L.persona.settings.prompt) },
                    placeholder = { Text(L.persona.settings.promptHint) }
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
                                (initial ?: Persona(name = name.trim())).copy(
                                    emoji = emoji.trim().ifBlank { "🙂" },
                                    name = name.trim(),
                                    description = description.trim(),
                                    prompt = prompt.trim()
                                )
                            )
                        }
                    ) { Text(L.common.save) }
                }
            }
        }
    }
}
