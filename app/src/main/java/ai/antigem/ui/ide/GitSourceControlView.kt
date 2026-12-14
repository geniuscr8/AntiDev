package ai.antigem.ui.ide

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.daemon.*
import ai.antigem.data.ai.Engine
import ai.antigem.data.context.GitChatContext
import ai.antigem.data.github.GitHubManager
import ai.antigem.theme.ClaudeTerracotta
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import ai.antigem.i18n.L
import ai.antigem.ui.components.mergedIntoRow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import ai.antigem.ui.components.a11yMinTouchTarget
import ai.antigem.ui.components.gitStatusSpokenName
import ai.antigem.ui.components.rememberTalkBackOn
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitSourceControlView(
    activeProject: ProjectItem?,
    onOpenFileDiff: (filePath: String, isStaged: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // bigger row buttons while TalkBack is on
    val talkBackOn = rememberTalkBackOn()

    var status by remember { mutableStateOf<GitStatusResponse?>(null) }
    var branches by remember { mutableStateOf<List<GitBranchInfo>>(emptyList()) }
    var commitLogs by remember { mutableStateOf<List<GitCommitLog>>(emptyList()) }
    var commitDetailsCache by remember { mutableStateOf<Map<String, GitCommitDetails>>(emptyMap()) }
    var expandedCommitHash by remember { mutableStateOf<String?>(null) }
    var loadingCommitHash by remember { mutableStateOf<String?>(null) }

    var isLoading by remember { mutableStateOf(false) }
    var isOperating by remember { mutableStateOf(false) }

    var commitMessage by remember { mutableStateOf("") }
    var stagedExpanded by remember { mutableStateOf(true) }
    var changesExpanded by remember { mutableStateOf(true) }
    var untrackedExpanded by remember { mutableStateOf(true) }
    var historyExpanded by remember { mutableStateOf(true) }

    var showBranchMenu by remember { mutableStateOf(false) }
    var showNewBranchDialog by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }
    var showStashMenu by remember { mutableStateOf(false) }
    var showStashDialog by remember { mutableStateOf(false) }
    var stashMessage by remember { mutableStateOf("") }

    var pendingDiscardFile by remember { mutableStateOf<String?>(null) }
    var showDiscardAllDialog by remember { mutableStateOf(false) }
    var showDiscardAllUntrackedDialog by remember { mutableStateOf(false) }
    var showUnstageAllDialog by remember { mutableStateOf(false) }
    var showPullDialog by remember { mutableStateOf(false) }
    var showPushDialog by remember { mutableStateOf(false) }
    var showCommitDialog by remember { mutableStateOf(false) }

    // AI helpers (commit message and pull request drafts) and the git-in-chat switch
    var generatingMessage by remember { mutableStateOf(false) }
    var showDraftConsent by remember { mutableStateOf(false) }
    var consentForPr by remember { mutableStateOf(false) }
    var showPullRequestDialog by remember { mutableStateOf(false) }
    var prTitle by remember { mutableStateOf("") }
    var prBody by remember { mutableStateOf("") }
    var prBase by remember { mutableStateOf("") }
    var prDraft by remember { mutableStateOf(false) }
    var prBusy by remember { mutableStateOf(false) }
    var draftingPr by remember { mutableStateOf(false) }



    // Git Config Dialog State
    var showConfigDialog by remember { mutableStateOf(false) }
    var configPromptReason by remember { mutableStateOf<String?>(null) }
    var configUserName by remember { mutableStateOf("") }
    var configUserEmail by remember { mutableStateOf("") }
    var configPullRebase by remember { mutableStateOf("") }
    var configRemoteUrl by remember { mutableStateOf("") }
    var configIsGlobal by remember { mutableStateOf(false) }
    var isLoadingConfig by remember { mutableStateOf(false) }

    // Error / Detailed Output Modal State
    var executionError by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun refreshGitData() {
        val projPath = activeProject?.path ?: return
        scope.launch {
            val s = GitApiClient.getStatus(projPath)
            status = s
            if (s != null) GitChatContext.observe(projPath, s)
            if (s != null && s.isGitRepo) {
                branches = GitApiClient.getBranches(projPath)
                commitLogs = GitApiClient.getLog(projPath, 20)
            } else {
                branches = emptyList()
                commitLogs = emptyList()
            }
        }
    }

    /**
     * Asks the engine for a commit message from the staged diff (or the unstaged one when nothing is staged). The
     * diff is capped per file: a commit message does not need a whole lockfile.
     */
    suspend fun writeCommitMessage() {
        val projPath = activeProject?.path ?: return
        val current = status ?: return
        val staged = current.stagedFiles.isNotEmpty()
        val files = (if (staged) current.stagedFiles else current.unstagedFiles).ifEmpty { current.untrackedFiles }
        if (files.isEmpty()) {
            Toast.makeText(context, L.ide.gitSourceControlView.nothingToDescribe, Toast.LENGTH_SHORT).show()
            return
        }
        generatingMessage = true
        val diff = buildString {
            files.take(8).forEach { file ->
                val d = GitApiClient.getDiff(projPath, file.path, staged = staged)
                val body = d?.diff?.take(4000).orEmpty()
                if (body.isNotBlank()) {
                    appendLine("### ${file.path} (${file.status})")
                    appendLine(body)
                }
            }
        }
        runCatching {
            Engine.generate(
                system = "You write git commit messages. Reply with the message only: no quotes, no markdown " +
                    "fence, no preamble. First line: an imperative summary of at most 72 characters. Then, only if it " +
                    "helps, a short body wrapped at 72 characters saying what changed and why.",
                user = "These are the changes to commit:\n\n" +
                    diff.ifBlank { files.joinToString("\n") { "${it.status} ${it.path}" } }.take(24_000),
                maxTokens = 300
            )
        }.onSuccess { reply ->
            commitMessage = reply.text.trim().take(2_000)
        }.onFailure { error ->
            Toast.makeText(
                context,
                L.ide.gitSourceControlView.aiMessageFailed(error.message ?: "unknown error"),
                Toast.LENGTH_LONG
            ).show()
        }
        generatingMessage = false
    }

    /** Asks the engine for a pull request title and body from the branch's recent commits and changed files. */
    suspend fun draftPullRequest() {
        val projPath = activeProject?.path ?: return
        draftingPr = true
        val log = GitApiClient.getLog(projPath, 15)
        val changed = (status?.stagedFiles.orEmpty() + status?.unstagedFiles.orEmpty()).map { "${it.status} ${it.path}" }
        val summary = buildString {
            appendLine("Branch: ${status?.branch ?: "HEAD"}")
            appendLine("Recent commits:")
            log.forEach { entry ->
                appendLine("- ${entry.message.lineSequence().firstOrNull().orEmpty()}")
            }
            if (changed.isNotEmpty()) {
                appendLine("Changed files:")
                changed.take(30).forEach { appendLine("- $it") }
            }
        }
        runCatching {
            Engine.generate(
                system = "You write pull request descriptions. Reply in two parts separated by one blank line: " +
                    "the first line is the title (at most 72 characters, imperative), the rest is the body in " +
                    "Markdown. The body says what changed, why, how it was checked and what is still open. Never " +
                    "claim a test was run if the input does not show it. No code fences around the answer.",
                user = summary,
                maxTokens = 500
            )
        }.onSuccess { reply ->
            val lines = reply.text.trim().lines()
            prTitle = lines.firstOrNull().orEmpty().trim().take(120)
            prBody = lines.drop(1).joinToString("\n").trim()
        }.onFailure { error ->
            Toast.makeText(
                context,
                L.ide.gitSourceControlView.aiDraftFailed(error.message ?: "unknown error"),
                Toast.LENGTH_LONG
            ).show()
        }
        draftingPr = false
    }

    // Initial load & Project switch
    LaunchedEffect(activeProject?.path) {
        if (activeProject != null) {
            isLoading = true
            refreshGitData()
            isLoading = false
        }
    }

    // Auto-detection: smart debounced background observer while Git tab is open (every 3 seconds)
    LaunchedEffect(activeProject?.path) {
        while (true) {
            delay(3000)
            val projPath = activeProject?.path ?: continue
            val freshStatus = GitApiClient.getStatus(projPath)
            if (freshStatus != null && freshStatus != status) {
                status = freshStatus
                GitChatContext.observe(projPath, freshStatus)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        // --- 1. Branch & Sync Header ---
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (status?.isGitRepo != false) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ClaudeTerracotta.copy(alpha = 0.15f),
                            modifier = Modifier.clickable { showBranchMenu = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AltRoute,
                                    contentDescription = null,
                                    tint = ClaudeTerracotta,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = status?.branch ?: L.ide.gitSourceControlView.head,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = ClaudeTerracotta,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = ClaudeTerracotta,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showBranchMenu,
                            onDismissRequest = { showBranchMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("+ Create New Branch", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showBranchMenu = false
                                    newBranchName = ""
                                    showNewBranchDialog = true
                                }
                            )
                            HorizontalDivider()
                            branches.forEach { b ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (b.isCurrent) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = ClaudeTerracotta,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                            Text(
                                                text = b.name,
                                                fontWeight = if (b.isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                color = if (b.isCurrent) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    },
                                    onClick = {
                                        showBranchMenu = false
                                        val projPath = activeProject?.path ?: return@DropdownMenuItem
                                        scope.launch {
                                            isOperating = true
                                            val ok = GitApiClient.checkoutBranch(projPath, b.name, create = false)
                                            if (ok) {
                                                refreshGitData()
                                                Toast.makeText(context, L.ide.gitSourceControlView.switchedToName(b.name), Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, L.ide.gitSourceControlView.failedToSwitchBranch, Toast.LENGTH_SHORT).show()
                                            }
                                            isOperating = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = L.ide.gitSourceControlView.gitControl,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (status?.isGitRepo != false) {
                    // Pull request: gh pr create, with an optional AI draft
                    IconButton(
                        onClick = {
                            prTitle = ""
                            prBody = ""
                            prBase = ""
                            prDraft = false
                            showPullRequestDialog = true
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CallMerge,
                            contentDescription = L.ide.gitSourceControlView.pullRequest,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Pull Button
                    IconButton(
                        onClick = { showPullDialog = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(imageVector = Icons.Default.CloudDownload, contentDescription = L.ide.gitSourceControlView.pull, modifier = Modifier.size(16.dp))
                    }

                    // Push Button with Unpushed Commit Count Badge
                    val unpushedCount = status?.unpushedCount ?: status?.ahead ?: 0
                    Box {
                        IconButton(
                            onClick = { showPushDialog = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudUpload,
                                contentDescription = L.ide.gitSourceControlView.push,
                                tint = if (unpushedCount > 0) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (unpushedCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ClaudeTerracotta,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp)
                            ) {
                                Text(
                                    text = if (unpushedCount > 99) "99+" else "$unpushedCount",
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                                )
                            }
                        }
                    }

                    // Stash Menu
                    Box {
                        IconButton(
                            onClick = { showStashMenu = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Archive, contentDescription = L.ide.gitSourceControlView.stash, modifier = Modifier.size(16.dp))
                        }

                        DropdownMenu(
                            expanded = showStashMenu,
                            onDismissRequest = { showStashMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(L.ide.gitSourceControlView.stashChanges) },
                                onClick = {
                                    showStashMenu = false
                                    stashMessage = ""
                                    showStashDialog = true
                                }
                            )
                            if (status?.hasStash == true) {
                                DropdownMenuItem(
                                    text = { Text(L.ide.gitSourceControlView.popStashApplyDrop) },
                                    onClick = {
                                        showStashMenu = false
                                        val projPath = activeProject?.path ?: return@DropdownMenuItem
                                        scope.launch {
                                            isOperating = true
                                            val ok = GitApiClient.stashPop(projPath)
                                            refreshGitData()
                                            Toast.makeText(context, if (ok) L.ide.gitSourceControlView.stashApplied else L.ide.gitSourceControlView.stashPopFailed, Toast.LENGTH_SHORT).show()
                                            isOperating = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Config / Settings Button
                IconButton(
                    onClick = {
                        val projPath = activeProject?.path ?: return@IconButton
                        scope.launch {
                            isLoadingConfig = true
                            val cfg = GitApiClient.getConfig(projPath)
                            if (cfg != null) {
                                configUserName = cfg.userName
                                configUserEmail = cfg.userEmail
                                configPullRebase = cfg.pullRebase
                                configRemoteUrl = cfg.remoteUrl
                            }
                            isLoadingConfig = false
                            showConfigDialog = true
                        }
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(imageVector = Icons.Outlined.Settings, contentDescription = L.ide.gitSourceControlView.gitConfig, modifier = Modifier.size(16.dp))
                }

                // Refresh Button
                IconButton(
                    onClick = { refreshGitData() },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = L.common.refresh, modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // --- NON-GIT REPOSITORY VIEW ---
        if (status != null && !status!!.isGitRepo) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = L.ide.gitSourceControlView.notAGitRepository,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = L.ide.gitSourceControlView.initializeThisWorkspaceToTrackChanges,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                val projPath = activeProject?.path ?: return@Button
                                scope.launch {
                                    isOperating = true
                                    val res = GitApiClient.initRepo(projPath)
                                    if (res.success) {
                                        Toast.makeText(context, L.ide.gitSourceControlView.gitRepositoryInitialized, Toast.LENGTH_SHORT).show()
                                        refreshGitData()
                                    } else {
                                        executionError = Pair(L.ide.gitSourceControlView.initializationFailed, res.error.ifBlank { L.ide.gitSourceControlView.couldNotInitializeGitRepository })
                                    }
                                    isOperating = false
                                }
                            },
                            enabled = !isOperating,
                            colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                        ) {
                            if (isOperating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(L.ide.gitSourceControlView.initializeGitRepository, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            // --- 2. Commit Message Box ---
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (commitMessage.isNotBlank()) ClaudeTerracotta.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = commitMessage,
                    onValueChange = { commitMessage = it },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(ClaudeTerracotta),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp, max = 90.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.TopStart) {
                            if (commitMessage.isEmpty()) {
                                Text(
                                    text = L.ide.gitSourceControlView.commitMessage,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    enabled = !generatingMessage && !isOperating && status?.hasChanges == true,
                    onClick = {
                        if (!Engine.draftConsent) {
                            consentForPr = false
                            showDraftConsent = true
                        } else {
                            scope.launch { writeCommitMessage() }
                        }
                    }
                ) {
                    if (generatingMessage) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = ClaudeTerracotta
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (generatingMessage) L.ide.gitSourceControlView.writingMessage
                        else L.ide.gitSourceControlView.aiMessage,
                        fontSize = 12.sp,
                        color = ClaudeTerracotta
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = L.ide.gitSourceControlView.gitStateInChat,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Switch(
                    checked = GitChatContext.enabled,
                    onCheckedChange = { GitChatContext.setEnabled(it) }
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Commit Button
            Button(
                onClick = {
                    if (commitMessage.isBlank()) {
                        Toast.makeText(context, L.ide.gitSourceControlView.pleaseEnterACommitMessage, Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val projPath = activeProject?.path ?: return@Button
                    scope.launch {
                        isOperating = true
                        val cfg = GitApiClient.getConfig(projPath)
                        isOperating = false
                        if (cfg == null || cfg.userName.isBlank() || cfg.userEmail.isBlank()) {
                            if (cfg != null) {
                                configUserName = cfg.userName
                                configUserEmail = cfg.userEmail
                                configPullRebase = cfg.pullRebase
                                configRemoteUrl = cfg.remoteUrl
                            }
                            configPromptReason = L.ide.gitSourceControlView.authorNameAndEmailAreRequired
                            showConfigDialog = true
                        } else {
                            showCommitDialog = true
                        }
                    }
                },
                enabled = !isOperating && (status?.hasChanges == true || commitMessage.isNotBlank()),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClaudeTerracotta,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
            ) {
                if (isOperating) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(L.ide.gitSourceControlView.commit, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // --- 3. Changes / Staged Lists & History (Scrollable) ---
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // STAGED CHANGES SECTION
                val staged = status?.stagedFiles ?: emptyList()
                if (staged.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "STAGED CHANGES",
                            count = staged.size,
                            isExpanded = stagedExpanded,
                            onToggle = { stagedExpanded = !stagedExpanded },
                            actions = {
                                IconButton(
                                    onClick = { showUnstageAllDialog = true },
                                    modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Remove, contentDescription = L.ide.gitSourceControlView.unstageAll, modifier = Modifier.size(14.dp))
                                }
                            }
                        )
                    }

                    if (stagedExpanded) {
                        items(staged) { file ->
                            GitFileRow(
                                file = file,
                                onClick = { onOpenFileDiff(file.path, true) },
                                onAction = {
                                    val projPath = activeProject?.path ?: return@GitFileRow
                                    scope.launch {
                                        GitApiClient.unstage(projPath, listOf(file.path))
                                        refreshGitData()
                                    }
                                },
                                actionIcon = Icons.Default.Remove,
                                actionDesc = L.ide.gitSourceControlView.unstage,
                                talkBackOn = talkBackOn
                            )
                        }
                    }
                }

                // UNSTAGED CHANGES SECTION
                val unstaged = status?.unstagedFiles ?: emptyList()
                if (unstaged.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "CHANGES",
                            count = unstaged.size,
                            isExpanded = changesExpanded,
                            onToggle = { changesExpanded = !changesExpanded },
                            actions = {
                                Row {
                                    IconButton(
                                        onClick = { showDiscardAllDialog = true },
                                        modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Undo, contentDescription = L.ide.gitSourceControlView.discardAll, modifier = Modifier.size(13.dp), tint = ai.antigem.theme.AppColors.danger)
                                    }
                                    IconButton(
                                        onClick = {
                                            val projPath = activeProject?.path ?: return@IconButton
                                            scope.launch {
                                                GitApiClient.stage(projPath, emptyList())
                                                refreshGitData()
                                            }
                                        },
                                        modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Add, contentDescription = L.ide.gitSourceControlView.stageAll, modifier = Modifier.size(14.dp), tint = ai.antigem.theme.AppColors.success)
                                    }
                                }
                            }
                        )
                    }

                    if (changesExpanded) {
                        items(unstaged) { file ->
                            GitFileRow(
                                file = file,
                                onClick = { onOpenFileDiff(file.path, false) },
                                onAction = {
                                    val projPath = activeProject?.path ?: return@GitFileRow
                                    scope.launch {
                                        GitApiClient.stage(projPath, listOf(file.path))
                                        refreshGitData()
                                    }
                                },
                                actionIcon = Icons.Default.Add,
                                actionDesc = L.ide.gitSourceControlView.stage,
                                onDiscard = {
                                    pendingDiscardFile = file.path
                                },
                                talkBackOn = talkBackOn
                            )
                        }
                    }
                }

                // UNTRACKED FILES SECTION
                val untracked = status?.untrackedFiles ?: emptyList()
                if (untracked.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "UNTRACKED",
                            count = untracked.size,
                            isExpanded = untrackedExpanded,
                            onToggle = { untrackedExpanded = !untrackedExpanded },
                            actions = {
                                Row {
                                    IconButton(
                                        onClick = { showDiscardAllUntrackedDialog = true },
                                        modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Undo, contentDescription = L.ide.gitSourceControlView.discardAllUntracked, modifier = Modifier.size(13.dp), tint = ai.antigem.theme.AppColors.danger)
                                    }
                                    IconButton(
                                        onClick = {
                                            val projPath = activeProject?.path ?: return@IconButton
                                            scope.launch {
                                                GitApiClient.stage(projPath, untracked.map { it.path })
                                                refreshGitData()
                                            }
                                        },
                                        modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Add, contentDescription = L.ide.gitSourceControlView.stageAllUntracked, modifier = Modifier.size(14.dp), tint = ai.antigem.theme.AppColors.success)
                                    }
                                }
                            }
                        )
                    }

                    if (untrackedExpanded) {
                        items(untracked) { file ->
                            GitFileRow(
                                file = file,
                                onClick = { onOpenFileDiff(file.path, false) },
                                onAction = {
                                    val projPath = activeProject?.path ?: return@GitFileRow
                                    scope.launch {
                                        GitApiClient.stage(projPath, listOf(file.path))
                                        refreshGitData()
                                    }
                                },
                                actionIcon = Icons.Default.Add,
                                actionDesc = L.ide.gitSourceControlView.stage,
                                onDiscard = {
                                    pendingDiscardFile = file.path
                                },
                                untracked = true,
                                talkBackOn = talkBackOn
                            )
                        }
                    }
                }

                // Empty state if no changes
                if (status != null && status?.hasChanges == false) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = ai.antigem.theme.AppColors.success, modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(L.ide.gitSourceControlView.workingTreeIsClean, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // COMMIT HISTORY SECTION
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    SectionHeader(
                        title = "COMMIT HISTORY",
                        count = commitLogs.size,
                        isExpanded = historyExpanded,
                        onToggle = {
                            historyExpanded = !historyExpanded
                            if (historyExpanded && commitLogs.isEmpty()) {
                                val projPath = activeProject?.path ?: return@SectionHeader
                                scope.launch { commitLogs = GitApiClient.getLog(projPath, 20) }
                            }
                        }
                    )
                }

                if (historyExpanded) {
                    items(commitLogs) { commit ->
                        val isExpanded = expandedCommitHash == commit.hash
                        val details = commitDetailsCache[commit.hash]
                        val isLoadingDetails = loadingCommitHash == commit.hash

                        CommitLogRow(
                            commit = commit,
                            isExpanded = isExpanded,
                            details = details,
                            isLoadingDetails = isLoadingDetails,
                            onToggle = {
                                if (isExpanded) {
                                    expandedCommitHash = null
                                } else {
                                    expandedCommitHash = commit.hash
                                    if (details == null && activeProject != null) {
                                        loadingCommitHash = commit.hash
                                        scope.launch {
                                            val d = GitApiClient.getCommitDetails(activeProject.path, commit.hash)
                                            if (d != null) {
                                                commitDetailsCache = commitDetailsCache + (commit.hash to d)
                                            }
                                            loadingCommitHash = null
                                        }
                                    }
                                }
                            },
                            onOpenFileDiff = { filePath ->
                                val projPath = activeProject?.path ?: return@CommitLogRow
                                scope.launch {
                                    val diffText = GitApiClient.getCommitFileDiff(projPath, commit.hash, filePath) ?: ""
                                    IdeDaemonManager.openDiffTab(filePath, diffText, false, commit.hash)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // --- DIALOGS ---

    // 1. Git Config Dialog
    if (showConfigDialog) {
        var pullRebaseMenuOpen by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                showConfigDialog = false
                configPromptReason = null
            },
            icon = { Icon(Icons.Default.Tune, contentDescription = null, tint = ClaudeTerracotta) },
            title = {
                Text(
                    text = if (configPromptReason != null) L.ide.gitSourceControlView.gitAuthorSetup else L.ide.gitSourceControlView.gitConfiguration,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (configPromptReason != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ai.antigem.theme.AppColors.warningContainer,
                            border = androidx.compose.foundation.BorderStroke(1.dp, ai.antigem.theme.AppColors.warning),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = ai.antigem.theme.AppColors.warning, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = configPromptReason!!,
                                    fontSize = 12.sp,
                                    color = ai.antigem.theme.AppColors.warning,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    // user.name
                    Column {
                        Text(L.ide.gitSourceControlView.authorNameUserName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        OutlinedTextField(
                            value = configUserName,
                            onValueChange = { configUserName = it },
                            placeholder = { Text(L.ide.gitSourceControlView.eGJohnDoe, fontSize = 12.5.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // user.email
                    Column {
                        Text(L.ide.gitSourceControlView.authorEmailUserEmail, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        OutlinedTextField(
                            value = configUserEmail,
                            onValueChange = { configUserEmail = it },
                            placeholder = { Text("e.g. john@example.com", fontSize = 12.5.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // pull.rebase strategy
                    Column {
                        Text(L.ide.gitSourceControlView.pullRebaseStrategyPullRebase, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        Box {
                            OutlinedCard(
                                onClick = { pullRebaseMenuOpen = true },
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val label = when (configPullRebase) {
                                        "true" -> L.ide.gitSourceControlView.rebaseTrue
                                        "merges" -> L.ide.gitSourceControlView.preserveMergesMerges
                                        "false" -> L.ide.gitSourceControlView.mergeDefaultFalse
                                        else -> if (configPullRebase.isNotBlank()) configPullRebase else L.ide.gitSourceControlView.mergeDefaultFalse
                                    }
                                    Text(label, fontSize = 13.sp)
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }

                            DropdownMenu(
                                expanded = pullRebaseMenuOpen,
                                onDismissRequest = { pullRebaseMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(L.ide.gitSourceControlView.mergeDefaultFalse) },
                                    onClick = {
                                        configPullRebase = "false"
                                        pullRebaseMenuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(L.ide.gitSourceControlView.rebaseTrue) },
                                    onClick = {
                                        configPullRebase = "true"
                                        pullRebaseMenuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(L.ide.gitSourceControlView.preserveMergesMerges) },
                                    onClick = {
                                        configPullRebase = "merges"
                                        pullRebaseMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    // Remote Origin URL
                    Column {
                        Text(L.ide.gitSourceControlView.remoteOriginUrl, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        OutlinedTextField(
                            value = configRemoteUrl,
                            onValueChange = { configRemoteUrl = it },
                            placeholder = { Text("https://github.com/user/repo.git", fontSize = 12.5.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Global Checkbox
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { configIsGlobal = !configIsGlobal }
                            .semantics { role = Role.Checkbox; toggleableState = ToggleableState(configIsGlobal) }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = configIsGlobal,
                            onCheckedChange = { configIsGlobal = it },
                            colors = CheckboxDefaults.colors(checkedColor = ClaudeTerracotta),
                            modifier = Modifier.mergedIntoRow()
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(L.ide.gitSourceControlView.saveAsGlobalConfigGlobal, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Text(L.ide.gitSourceControlView.appliesAcrossAllRepositoriesInTermux, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val projPath = activeProject?.path ?: return@Button
                        if (configUserName.trim().isBlank() || configUserEmail.trim().isBlank()) {
                            Toast.makeText(context, L.ide.gitSourceControlView.authorNameAndEmailCannotBe, Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        scope.launch {
                            isOperating = true
                            val res = GitApiClient.setConfig(
                                projectPath = projPath,
                                userName = configUserName.trim(),
                                userEmail = configUserEmail.trim(),
                                pullRebase = configPullRebase.trim(),
                                remoteUrl = configRemoteUrl.trim(),
                                isGlobal = configIsGlobal
                            )
                            if (res.success) {
                                Toast.makeText(context, L.ide.gitSourceControlView.gitConfigurationSaved, Toast.LENGTH_SHORT).show()
                                val wasPromptedForCommit = configPromptReason != null
                                showConfigDialog = false
                                configPromptReason = null
                                if (wasPromptedForCommit) {
                                    showCommitDialog = true
                                }
                            } else {
                                executionError = Pair(L.ide.gitSourceControlView.configUpdateFailed, res.error.ifBlank { L.ide.gitSourceControlView.couldNotSaveGitConfiguration })
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(if (configPromptReason != null) L.ide.gitSourceControlView.saveContinue else L.common.save)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showConfigDialog = false
                    configPromptReason = null
                }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 2. Execution Error / Output Dialog
    if (executionError != null) {
        AlertDialog(
            onDismissRequest = { executionError = null },
            icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ai.antigem.theme.AppColors.danger) },
            title = { Text(executionError!!.first, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        Text(
                            text = executionError!!.second,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { executionError = null }) {
                    Text(L.common.dismiss, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // 3. Create New Branch Dialog
    if (showNewBranchDialog) {
        AlertDialog(
            onDismissRequest = { showNewBranchDialog = false },
            title = { Text(L.ide.gitSourceControlView.createCheckoutBranch, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(ClaudeTerracotta),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (newBranchName.isEmpty()) {
                                    Text(
                                        text = L.ide.gitSourceControlView.branchNameEGFeatureLogin,
                                        fontSize = 13.5.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val projPath = activeProject?.path ?: return@TextButton
                        val name = newBranchName.trim()
                        if (name.isNotBlank()) {
                            scope.launch {
                                isOperating = true
                                val ok = GitApiClient.checkoutBranch(projPath, name, create = true)
                                if (ok) {
                                    refreshGitData()
                                    Toast.makeText(context, L.ide.gitSourceControlView.branchNameCreatedActive(name), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, L.ide.gitSourceControlView.failedToCreateBranch, Toast.LENGTH_SHORT).show()
                                }
                                isOperating = false
                            }
                        }
                        showNewBranchDialog = false
                    }
                ) {
                    Text(L.common.create, fontWeight = FontWeight.Bold, color = ClaudeTerracotta)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewBranchDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 4. Stash Changes Dialog
    if (showStashDialog) {
        AlertDialog(
            onDismissRequest = { showStashDialog = false },
            title = { Text(L.ide.gitSourceControlView.stashChanges2, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = stashMessage,
                        onValueChange = { stashMessage = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(ClaudeTerracotta),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (stashMessage.isEmpty()) {
                                    Text(
                                        text = L.ide.gitSourceControlView.stashMessageOptional,
                                        fontSize = 13.5.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val projPath = activeProject?.path ?: return@TextButton
                        scope.launch {
                            isOperating = true
                            val ok = GitApiClient.stash(projPath, stashMessage.trim())
                            if (ok) {
                                refreshGitData()
                                Toast.makeText(context, L.ide.gitSourceControlView.changesStashed, Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, L.ide.gitSourceControlView.stashFailed, Toast.LENGTH_SHORT).show()
                            }
                            isOperating = false
                        }
                        showStashDialog = false
                    }
                ) {
                    Text(L.ide.gitSourceControlView.stash, fontWeight = FontWeight.Bold, color = ClaudeTerracotta)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStashDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 5. Discard Single File Confirmation Dialog
    if (pendingDiscardFile != null) {
        val targetPath = pendingDiscardFile!!
        val fileName = File(targetPath).name
        AlertDialog(
            onDismissRequest = { pendingDiscardFile = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = ai.antigem.theme.AppColors.danger) },
            title = { Text(L.ide.gitSourceControlView.discardChanges, fontWeight = FontWeight.Bold) },
            text = { Text(L.ide.gitSourceControlView.areYouSureYouWantTo(fileName)) },
            confirmButton = {
                Button(
                    onClick = {
                        val filePath = pendingDiscardFile ?: return@Button
                        pendingDiscardFile = null
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            GitApiClient.discard(projPath, listOf(filePath))
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ai.antigem.theme.AppColors.danger)
                ) {
                    Text(L.ide.gitSourceControlView.discard)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDiscardFile = null }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 6. Discard All Unstaged Changes Confirmation Dialog
    if (showDiscardAllDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardAllDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = ai.antigem.theme.AppColors.danger) },
            title = { Text(L.ide.gitSourceControlView.discardAllChanges, fontWeight = FontWeight.Bold) },
            text = { Text(L.ide.gitSourceControlView.areYouSureYouWantTo2) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardAllDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            GitApiClient.discard(projPath, emptyList())
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ai.antigem.theme.AppColors.danger)
                ) {
                    Text(L.ide.gitSourceControlView.discardAll)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardAllDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // Discard All Untracked Files Confirmation Dialog
    if (showDiscardAllUntrackedDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardAllUntrackedDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = ai.antigem.theme.AppColors.danger) },
            title = { Text(L.ide.gitSourceControlView.discardUntrackedFiles, fontWeight = FontWeight.Bold) },
            text = { Text(L.ide.gitSourceControlView.areYouSureYouWantTo3) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardAllUntrackedDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        val untrackedPaths = status?.untrackedFiles?.map { it.path } ?: emptyList()
                        scope.launch {
                            isOperating = true
                            GitApiClient.discard(projPath, untrackedPaths)
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ai.antigem.theme.AppColors.danger)
                ) {
                    Text(L.ide.gitSourceControlView.discardUntracked)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardAllUntrackedDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // Unstage All Confirmation Dialog

    if (showUnstageAllDialog) {
        AlertDialog(
            onDismissRequest = { showUnstageAllDialog = false },
            icon = { Icon(Icons.Default.RemoveCircleOutline, contentDescription = null, tint = ai.antigem.theme.AppColors.danger) },
            title = { Text(L.ide.gitSourceControlView.unstageAllChanges, fontWeight = FontWeight.Bold) },
            text = { Text(L.ide.gitSourceControlView.areYouSureYouWantTo4) },
            confirmButton = {
                Button(
                    onClick = {
                        showUnstageAllDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            val stagedPaths = status?.stagedFiles?.map { it.path } ?: emptyList()
                            GitApiClient.unstage(projPath, stagedPaths)
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(L.ide.gitSourceControlView.unstageAll)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnstageAllDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 7. Git Pull Confirmation Dialog
    if (showPullDialog) {
        AlertDialog(
            onDismissRequest = { showPullDialog = false },
            icon = { Icon(Icons.Default.CloudDownload, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(L.ide.gitSourceControlView.gitPull, fontWeight = FontWeight.Bold) },
            text = { Text(L.ide.gitSourceControlView.pullLatestChangesFromTheRemote) },
            confirmButton = {
                Button(
                    onClick = {
                        showPullDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            val res = GitApiClient.pullDetailed(projPath)
                            refreshGitData()
                            if (res.success) {
                                Toast.makeText(context, L.ide.gitSourceControlView.gitPullSuccessful, Toast.LENGTH_SHORT).show()
                            } else {
                                executionError = Pair(L.ide.gitSourceControlView.gitPullFailed, (res.error.ifBlank { res.output }).ifBlank { L.ide.gitSourceControlView.gitPullFailed2 })
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(L.ide.gitSourceControlView.pull)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPullDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 8. Git Push Confirmation Dialog
    if (showPushDialog) {
        val unpushedCount = status?.unpushedCount ?: status?.ahead ?: 0
        AlertDialog(
            onDismissRequest = { showPushDialog = false },
            icon = { Icon(Icons.Default.CloudUpload, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(L.ide.gitSourceControlView.gitPush, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    if (unpushedCount > 0) {
                        Text(L.ide.gitSourceControlView.pushUnpushedCommitsOnBranch(unpushedCount, status?.branch ?: "HEAD"))
                    } else {
                        Text(L.ide.gitSourceControlView.pushCommittedChangesOnBranchValue(status?.branch ?: "HEAD"))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPushDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            val res = GitApiClient.pushDetailed(projPath)
                            refreshGitData()
                            if (res.success) {
                                Toast.makeText(context, L.ide.gitSourceControlView.gitPushSuccessful, Toast.LENGTH_SHORT).show()
                            } else {
                                executionError = Pair(L.ide.gitSourceControlView.gitPushFailed, (res.error.ifBlank { res.output }).ifBlank { L.ide.gitSourceControlView.gitPushFailed2 })
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(if (unpushedCount > 0) "Push ($unpushedCount)" else L.ide.gitSourceControlView.push)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPushDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // 9. Commit Confirmation Dialog
    if (showCommitDialog) {
        AlertDialog(
            onDismissRequest = { showCommitDialog = false },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(L.ide.gitSourceControlView.confirmCommit, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(L.ide.gitSourceControlView.areYouSureYouWantTo5)
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = commitMessage.trim(),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCommitDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            if (status?.stagedFiles.isNullOrEmpty()) {
                                GitApiClient.stage(projPath, emptyList())
                            }
                            val res = GitApiClient.commitDetailed(projPath, commitMessage.trim())
                            if (res.success) {
                                commitMessage = ""
                                refreshGitData()
                                Toast.makeText(context, L.ide.gitSourceControlView.committedSuccessfully, Toast.LENGTH_SHORT).show()
                            } else {
                                val err = res.error.takeIf { it.isNotBlank() } ?: L.ide.gitSourceControlView.commitFailed
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(L.ide.gitSourceControlView.commit)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCommitDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // First AI draft: where the diff goes, once
    if (showDraftConsent) {
        AlertDialog(
            onDismissRequest = { showDraftConsent = false },
            icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(L.ide.gitSourceControlView.aiDraftConsentTitle, fontWeight = FontWeight.Bold) },
            text = { Text(L.ide.gitSourceControlView.aiDraftConsentBody) },
            confirmButton = {
                Button(
                    onClick = {
                        Engine.draftConsent = true
                        showDraftConsent = false
                        if (consentForPr) scope.launch { draftPullRequest() }
                        else scope.launch { writeCommitMessage() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) { Text(L.common.continueText) }
            },
            dismissButton = {
                TextButton(onClick = { showDraftConsent = false }) { Text(L.common.cancel) }
            }
        )
    }

    // Pull request: title, body, base and draft, with an optional AI draft
    if (showPullRequestDialog) {
        AlertDialog(
            onDismissRequest = { if (!prBusy) showPullRequestDialog = false },
            icon = { Icon(Icons.Outlined.CallMerge, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(L.ide.gitSourceControlView.pullRequest, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = prTitle,
                        onValueChange = { prTitle = it },
                        label = { Text(L.ide.gitSourceControlView.prTitle) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = prBody,
                        onValueChange = { prBody = it },
                        label = { Text(L.ide.gitSourceControlView.prBody) },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = prBase,
                        onValueChange = { prBase = it },
                        label = { Text(L.ide.gitSourceControlView.prBase) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = L.ide.gitSourceControlView.prDraft,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = prDraft, onCheckedChange = { prDraft = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !prBusy && prTitle.isNotBlank(),
                    onClick = {
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            prBusy = true
                            GitHubManager.init(context)
                            GitHubManager.createPullRequestNow(projPath, prTitle.trim(), prBody, prBase, prDraft)
                                .onSuccess { url ->
                                    showPullRequestDialog = false
                                    Toast.makeText(
                                        context,
                                        L.ide.gitSourceControlView.prCreated(url),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                .onFailure { error ->
                                    Toast.makeText(
                                        context,
                                        error.message ?: L.ide.gitSourceControlView.prFailed,
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            prBusy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    if (prBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(L.ide.gitSourceControlView.creating)
                    } else {
                        Text(L.ide.gitSourceControlView.createPr)
                    }
                }
            },
            dismissButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !draftingPr && !prBusy,
                        onClick = {
                            if (!Engine.draftConsent) {
                                consentForPr = true
                                showDraftConsent = true
                            } else {
                                scope.launch { draftPullRequest() }
                            }
                        }
                    ) {
                        if (draftingPr) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(L.ide.gitSourceControlView.draftWithAi)
                    }
                    TextButton(
                        enabled = !prBusy,
                        onClick = { showPullRequestDialog = false }
                    ) { Text(L.common.cancel) }
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    actions: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = count.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        actions?.invoke()
    }
}

@Composable
private fun GitFileRow(
    file: GitFileStatus,
    onClick: () -> Unit,
    onAction: () -> Unit,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    actionDesc: String,
    onDiscard: (() -> Unit)? = null,
    /** A row of the Untracked list: the bridge marks those "U", which elsewhere means a conflict. */
    untracked: Boolean = false,
    talkBackOn: Boolean = false
) {
    val fileName = remember(file.path) { File(file.path).name }
    val parentDir = remember(file.path) { File(file.path).parent ?: "" }

    val (statusBg, statusFg) = when (file.status) {
        "M" -> Pair(ai.antigem.theme.AppColors.warningContainer, ai.antigem.theme.AppColors.warning)
        "A", "U" -> Pair(ai.antigem.theme.AppColors.successContainer, ai.antigem.theme.AppColors.success)
        "D" -> Pair(ai.antigem.theme.AppColors.dangerContainer, ai.antigem.theme.AppColors.danger)
        "R" -> Pair(ai.antigem.theme.AppColors.infoContainer, ai.antigem.theme.AppColors.info)
        else -> Pair(ai.antigem.theme.AppColors.fill, ai.antigem.theme.AppColors.textSecondary)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Status badge (M, A, D, U)
        Surface(
            shape = RoundedCornerShape(3.dp),
            color = statusBg,
            // TalkBack: the status as a word ("Modified"), not the letter
            modifier = Modifier.clearAndSetSemantics { contentDescription = gitStatusSpokenName(file.status, untracked) }
        ) {
            Text(
                text = file.status,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = statusFg,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fileName,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (parentDir.isNotBlank()) {
                Text(
                    text = parentDir,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onDiscard != null) {
            IconButton(
                onClick = onDiscard,
                modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Undo,
                    contentDescription = L.ide.gitSourceControlView.discard,
                    tint = ai.antigem.theme.AppColors.danger,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        IconButton(
            onClick = onAction,
            modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(24.dp)
        ) {
            Icon(
                imageVector = actionIcon,
                contentDescription = actionDesc,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun CommitLogRow(
    commit: GitCommitLog,
    isExpanded: Boolean = false,
    details: GitCommitDetails? = null,
    isLoadingDetails: Boolean = false,
    onToggle: () -> Unit = {},
    onOpenFileDiff: (filePath: String) -> Unit = {}
) {
    Card(
        shape = RoundedCornerShape(6.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isExpanded) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = commit.shortHash,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ClaudeTerracotta,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                if (commit.isUnpushed) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = ai.antigem.theme.AppColors.warningContainer,
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, ai.antigem.theme.AppColors.warning)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = ai.antigem.theme.AppColors.warning,
                                modifier = Modifier.size(9.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = L.ide.gitSourceControlView.notPushed,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = ai.antigem.theme.AppColors.warning
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = commit.author,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = commit.date,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = commit.message,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (isExpanded) 4 else 2,
                overflow = TextOverflow.Ellipsis
            )

            // Expanded Commit Details
            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(6.dp))

                if (isLoadingDetails) {
                    Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = ClaudeTerracotta, strokeWidth = 2.dp)
                    }
                } else if (details != null) {
                    if (details.body.isNotBlank()) {
                        Text(
                            text = details.body,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    if (details.changedFiles.isNotEmpty()) {
                        Text(
                            text = "CHANGED FILES (${details.changedFiles.size})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )

                        details.changedFiles.forEach { fileChange ->
                            val (badgeBg, badgeFg) = when (fileChange.status) {
                                "M" -> Pair(ai.antigem.theme.AppColors.warningContainer, ai.antigem.theme.AppColors.warning)
                                "A" -> Pair(ai.antigem.theme.AppColors.successContainer, ai.antigem.theme.AppColors.success)
                                "D" -> Pair(ai.antigem.theme.AppColors.dangerContainer, ai.antigem.theme.AppColors.danger)
                                else -> Pair(ai.antigem.theme.AppColors.fill, ai.antigem.theme.AppColors.textSecondary)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onOpenFileDiff(fileChange.path) }
                                    .padding(vertical = 3.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(3.dp),
                                    color = badgeBg,
                                    // TalkBack: the status as a word ("Renamed"), not "R100"
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = gitStatusSpokenName(fileChange.status) }
                                ) {
                                    Text(
                                        text = fileChange.status,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 0.5.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = fileChange.path,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Text(
                            text = L.ide.gitSourceControlView.noChangedFilesInThisCommit,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
    }
}
