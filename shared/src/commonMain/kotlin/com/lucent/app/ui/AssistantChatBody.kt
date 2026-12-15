package com.lucent.app.ui
import com.lucent.app.platform.applicationContext

import com.lucent.app.platform.PlatformContext
import com.lucent.app.data.createSettingsRepository

import com.lucent.app.data.createAppDatabase
import kotlinx.datetime.toLocalDateTime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import kotlin.io.encoding.Base64
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import com.lucent.app.ui.LucentGlassAlertDialog
import com.lucent.app.ui.LucentGlassDropdownMenu
import com.lucent.app.ui.LucentGlassDropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.lucent.app.BackClaim
import com.lucent.app.platform.LocalPlatformContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.sp
import com.lucent.app.data.AppDatabase
import com.lucent.app.data.ChatMessage
import com.lucent.app.data.ChatSearch
import com.lucent.app.data.MemoryTier
import com.lucent.app.data.SettingsCache
import com.lucent.app.data.SettingsRepository
import com.lucent.app.data.TokenEstimator
import com.lucent.app.network.ApiSpec
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val MAX_CHAT_UPLOAD_BYTES = 1_000_000L

data class AssistantAttachmentDraft(val mime: String, val data: String, val name: String)

class AssistantChatDraft {
    var input by mutableStateOf("")
    var error by mutableStateOf("")
    var attachments by mutableStateOf<List<AssistantAttachmentDraft>>(emptyList())
    var quoteTarget by mutableStateOf<ChatMessage?>(null)
}

private suspend fun LazyListState.scrollToLatest() {
    val lastIndex = layoutInfo.totalItemsCount - 1
    if (lastIndex < 0) return
    scrollToItem(lastIndex)
    var passes = 0
    while (canScrollForward && passes < 4) {
        if (scrollBy(100_000f) == 0f) break
        passes++
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AssistantChatBody(
    active: Boolean,
    draft: AssistantChatDraft,
    exportLocale: java.util.Locale,
    attachMenuContent: @Composable (close: () -> Unit) -> Unit,
    inputModifier: (submit: () -> Unit, sending: Boolean) -> Modifier,
    inputSingleLine: Boolean,
    inputMaxLines: Int,
    onSubmitted: () -> Unit,
    onSaveText: (fileName: String, text: String) -> Unit,
    onSaveFile: (fileName: String, bytes: ByteArray) -> Unit,
    onSaveZip: (suggestedName: String, entries: List<Pair<String, ByteArray>>) -> Unit
) {
    val context = LocalPlatformContext.current
    val repo = remember { createSettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val onGradient = LocalOnGradient.current
    val onGradientMuted = LocalOnGradientMuted.current

    LaunchedEffect(Unit) { AssistantController.ensureMessagesLoaded(context) }
    val messages = AssistantController.messages
    val chatAttachments = remember(messages) {
        messages.flatMap { m ->
            com.lucent.app.data.ChatAttachments.all(
                m.attachmentMime, m.attachmentData, m.attachmentName, m.attachmentList)
        }
    }
    val savedUrl by repo.baseUrl.collectAsState(initial = SettingsCache.baseUrl)
    val savedSpecStr by repo.apiSpec.collectAsState(initial = SettingsCache.apiSpec)
    val savedKey by repo.apiKey.collectAsState(initial = SettingsCache.apiKey)
    val savedModel by repo.model.collectAsState(initial = SettingsCache.model)
    val assistantNameOrNull by repo.assistantName.collectAsState(initial = SettingsCache.assistantName)
    val assistantName = assistantNameOrNull.orEmpty()
    val assistantStyle by repo.assistantStyle.collectAsState(initial = SettingsCache.assistantStyle)
    val memoryTierKey by repo.memoryTier.collectAsState(initial = SettingsCache.memoryTier)
    val webSearchEnabled by repo.webSearchEnabled.collectAsState(initial = SettingsCache.webSearchEnabled)
    val typingHapticsEnabled by repo.typingHapticsEnabled.collectAsState(initial = SettingsCache.typingHapticsEnabled)
    val confirmToolsEnabled by repo.assistantConfirmToolsEnabled.collectAsState(
        initial = SettingsCache.assistantConfirmToolsEnabled
    )
    val localModelEnabled by repo.localModelEnabled.collectAsState(initial = SettingsCache.localModelEnabled)
    val localToolsEnabled by repo.localToolsEnabled.collectAsState(initial = SettingsCache.localToolsEnabled)
    val localGpuEnabled by repo.localGpuEnabled.collectAsState(initial = SettingsCache.localGpuEnabled)
    val agentModeOn by repo.agentMode.collectAsState(initial = SettingsCache.agentMode)
    val reasoningKey by repo.reasoning.collectAsState(initial = SettingsCache.reasoning)
    val memoryTierLocalKey by repo.memoryTierLocal.collectAsState(initial = SettingsCache.memoryTierLocal)
    val effectiveTier = MemoryTier.fromKey(if (localModelEnabled) memoryTierLocalKey else memoryTierKey)
    val canReply = effectiveTier != MemoryTier.LOW
    val modelRecents by repo.modelRecents.collectAsState(initial = emptyList())
    val smallModelMode by repo.smallModelModeEnabled.collectAsState(initial = SettingsCache.smallModelModeEnabled)
    val savedProfilesJson by repo.apiProfilesJson.collectAsState(initial = SettingsCache.apiProfilesJson)
    val savedSelectedIdx by repo.apiProfileSelected.collectAsState(initial = SettingsCache.apiProfileSelected)
    val activeApiProfile = remember(savedProfilesJson, savedSelectedIdx) {
        val parsed = com.lucent.app.data.ApiProfiles.parse(savedProfilesJson)
        parsed.getOrNull(savedSelectedIdx.coerceIn(0, (parsed.size - 1).coerceAtLeast(0)))
    }

    LaunchedEffect(canReply) {
        if (!canReply && draft.quoteTarget != null) {
            draft.quoteTarget = null
        }
    }

    fun persistSelectedModels(picked: List<String>) {
        val parsed = com.lucent.app.data.ApiProfiles.parse(savedProfilesJson)
        if (parsed.isEmpty()) return
        val idx = savedSelectedIdx.coerceIn(0, parsed.size - 1)
        val updated = parsed.mapIndexed { index, profile ->
            if (index == idx) profile.copy(selectedModels = picked) else profile
        }
        scope.launch { repo.saveApiProfiles(updated, idx) }
    }

    LaunchedEffect(com.lucent.app.AppNavigation.terminalRequested) {
        if (com.lucent.app.AppNavigation.consumeTerminal()) {
            com.lucent.app.AppNavigation.terminalOpen = true
        }
    }

    if (com.lucent.app.AppNavigation.terminalOpen) {
        TerminalScreen(onBack = { com.lucent.app.AppNavigation.terminalOpen = false })
    } else if (com.lucent.app.AppNavigation.subAgentPageId != null) {
        SubAgentChatPage(
            agentId = com.lucent.app.AppNavigation.subAgentPageId.orEmpty(),
            tint = onGradient,
            mutedTint = onGradientMuted,
            onBack = { com.lucent.app.AppNavigation.backFromSubAgent() }
        )
    } else {
    var viewingAttachment by remember { mutableStateOf<com.lucent.app.data.Attachment?>(null) }

    var attachMenuOpen by remember { mutableStateOf(false) }

    var contextMenuMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var contextMenuOffset by remember { mutableStateOf(Offset.Zero) }
    var selectingMessageId by remember { mutableStateOf<Long?>(null) }
    var selectionSeedPoint by remember { mutableStateOf<Offset?>(null) }
    var messageToDelete by remember { mutableStateOf<ChatMessage?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var conversationMenuOpen by remember { mutableStateOf(false) }
    var conversationSearch by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    BackClaim(active && conversationSearch.isNotBlank())
    LucentBackHandler(enabled = active && conversationSearch.isNotBlank()) {
        conversationSearch = ""
        focusManager.clearFocus()
    }
    var renameTarget by remember { mutableStateOf<com.lucent.app.data.ChatConversation?>(null) }
    var renameText by remember { mutableStateOf("") }
    var convoActions by remember { mutableStateOf<com.lucent.app.data.ChatConversation?>(null) }
    var convoToDelete by remember { mutableStateOf<com.lucent.app.data.ChatConversation?>(null) }

    var deepMatches by remember { mutableStateOf<List<ChatSearch.MessageMatch>>(emptyList()) }
    var pendingJump by remember { mutableStateOf<ChatSearch.MessageMatch?>(null) }
    var highlightMessageId by remember { mutableStateOf<Long?>(null) }
    var highlightStart by remember { mutableStateOf(0) }
    var highlightLen by remember { mutableStateOf(0) }
    var highlightPulse by remember { mutableStateOf(0) }

    LaunchedEffect(active) {
        if (!active) {
            conversationMenuOpen = false
            conversationSearch = ""
            focusManager.clearFocus()
            renameTarget = null
            convoActions = null
            convoToDelete = null
            showClearConfirm = false
            contextMenuMessage = null
            messageToDelete = null
        }
    }

    LaunchedEffect(conversationSearch, conversationMenuOpen) {
        val q = conversationSearch.trim()
        if (q.isEmpty()) {
            deepMatches = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(180)
        val titles = AssistantController.conversations.associate { it.id to it.title }
        val matches = withContext(Dispatchers.IO) {
            val messageDocs = try {
                createAppDatabase(context.applicationContext).chatDao.getAllOnce().map { m ->
                    ChatSearch.MessageDoc(
                        conversationId = m.conversationId,
                        conversationTitle = titles[m.conversationId] ?: "",
                        messageId = m.id,
                        content = m.content,
                        timestamp = m.timestamp
                    )
                }
            } catch (t: Throwable) {
                emptyList()
            }
            ChatSearch.messageMatches(q, messageDocs)
        }
        deepMatches = matches
    }

    val streamingText = AssistantController.streamingTextFor(AssistantController.currentConversationId)
    val sending = AssistantController.isGenerating(AssistantController.currentConversationId)
    val thinking = AssistantController.thinkingFor(AssistantController.currentConversationId)
    val loadingModel = AssistantController.loadingModelFor(AssistantController.currentConversationId)
    val liveTrace = AssistantController.agentTraceFor(AssistantController.currentConversationId)
    val pendingConfirmation = AssistantController.pendingConfirmation
    val networkError = AssistantController.networkErrorMessage
    val controllerError =
        if (AssistantController.errorConversationId == AssistantController.currentConversationId) {
            AssistantController.errorText
        } else ""
    val controllerErrorTrace =
        if (AssistantController.errorTraceConversationId == AssistantController.currentConversationId) {
            AssistantController.errorTrace
        } else null
    val shownError = if (controllerError.isNotBlank()) controllerError else draft.error

    LaunchedEffect(active) {
        if (!active) {
            draft.error = ""
            AssistantController.clearError()
            highlightMessageId = null
            conversationMenuOpen = false
            conversationSearch = ""
        }
    }

    DisposableEffect(Unit) {
        onDispose { AssistantController.clearError() }
    }

    val variantGroups = remember(messages) {
        messages.filter { it.role == "assistant" && it.replyToId != 0L }.groupBy { it.replyToId }
    }
    val filteredMessages = remember(messages, variantGroups, AssistantController.variantSelection.toMap()) {
        val emitted = HashSet<Long>()
        messages.mapNotNull { msg ->
            val group = if (msg.role == "assistant" && msg.replyToId != 0L) variantGroups[msg.replyToId] else null
            if (group == null || group.size <= 1) return@mapNotNull msg
            if (!emitted.add(msg.replyToId)) return@mapNotNull null
            val index = (AssistantController.variantSelection[msg.replyToId] ?: (group.size - 1))
                .coerceIn(0, group.size - 1)
            group[index]
        }
    }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = AssistantController.messages.size.coerceAtLeast(0)
    )

    var autoScroll by remember { mutableStateOf(true) }

    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) autoScroll = false
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && !listState.canScrollForward) autoScroll = true
        }
    }
    LaunchedEffect(messages.size, streamingText, autoScroll, thinking, pendingConfirmation != null, liveTrace?.steps?.size) {
        if (autoScroll && pendingJump == null) listState.scrollToLatest()
    }
    LaunchedEffect(AssistantController.currentConversationId) {
        contextMenuMessage = null
        messageToDelete = null
        if (pendingJump == null) {
            autoScroll = true
            listState.scrollToLatest()
        }
    }
    LaunchedEffect(pendingJump, AssistantController.currentConversationId, messages) {
        val jump = pendingJump ?: return@LaunchedEffect
        if (AssistantController.currentConversationId != jump.conversationId) return@LaunchedEffect
        val idx = filteredMessages.indexOfFirst { it.id == jump.messageId }
        if (idx < 0) return@LaunchedEffect
        listState.animateScrollToItem(idx.coerceAtLeast(0))
        highlightMessageId = jump.messageId
        highlightStart = jump.matchStart
        highlightLen = jump.matchLength
        highlightPulse++
        pendingJump = null
    }
    LaunchedEffect(shownError) {
        if (shownError.isNotBlank()) {
            autoScroll = true
            listState.scrollToLatest()
        }
    }

    if (showClearConfirm) {
        LucentGlassAlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(com.lucent.app.i18n.S.deleteConversationTitle) },
            text = { Text(com.lucent.app.i18n.S.deleteConversationBodyAll) },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    val id = AssistantController.currentConversationId
                    if (id != null) AssistantController.deleteConversation(context.applicationContext, id)
                }) { Text(com.lucent.app.i18n.S.actionDelete) }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text(com.lucent.app.i18n.S.actionCancel) } }
        )
    }

    convoActions?.let { convo ->
        LucentGlassAlertDialog(
            onDismissRequest = { convoActions = null },
            title = { Text(convDisplayTitle(convo.title).ifBlank { com.lucent.app.i18n.S.conversationFallback }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                renameTarget = convo
                                renameText = convo.title
                                convoActions = null
                            }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(com.lucent.app.i18n.S.actionRename)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                convoToDelete = convo
                                convoActions = null
                            }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = OverdueColor)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(com.lucent.app.i18n.S.actionDelete, color = OverdueColor)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { convoActions = null }) { Text(com.lucent.app.i18n.S.actionCancel) } }
        )
    }

    convoToDelete?.let { convo ->
        LucentGlassAlertDialog(
            onDismissRequest = { convoToDelete = null },
            title = { Text(com.lucent.app.i18n.S.deleteConversationTitle) },
            text = {
                Text(
                    com.lucent.app.i18n.S.deleteConversationBodyNamed(convDisplayTitle(convo.title).ifBlank { com.lucent.app.i18n.S.conversationFallback })
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = convo.id
                    convoToDelete = null
                    AssistantController.deleteConversation(context.applicationContext, id)
                }) { Text(com.lucent.app.i18n.S.actionDelete) }
            },
            dismissButton = { TextButton(onClick = { convoToDelete = null }) { Text(com.lucent.app.i18n.S.actionCancel) } }
        )
    }

    renameTarget?.let { target ->
        LucentGlassAlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(com.lucent.app.i18n.S.renameConversationTitle) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText  = com.lucent.app.collapseExcessBlankLines(it) },
                    label = { Text(com.lucent.app.i18n.S.labelName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    AssistantController.renameConversation(context.applicationContext, target.id, renameText)
                    renameTarget = null
                }) { Text(com.lucent.app.i18n.S.actionSave) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(com.lucent.app.i18n.S.actionCancel) } }
        )
    }

    viewingAttachment?.let { att ->
        AttachmentViewerDialog(
            attachments = chatAttachments,
            initialIndex = chatAttachments.indexOfFirst { it.data == att.data }.coerceAtLeast(0),
            onDismiss = { viewingAttachment = null }
        )
    }


    networkError?.let { message ->
        LucentGlassAlertDialog(
            onDismissRequest = { AssistantController.clearNetworkError() },
            title = { Text(com.lucent.app.i18n.S.connectionProblem) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { AssistantController.retryLast() }) { Text(com.lucent.app.i18n.S.actionRetry) }
            },
            dismissButton = {
                TextButton(onClick = { AssistantController.clearNetworkError() }) { Text(com.lucent.app.i18n.S.actionOk) }
            }
        )
    }


    messageToDelete?.let { target ->
        LucentGlassAlertDialog(
            onDismissRequest = { messageToDelete = null },
            title = { Text(com.lucent.app.i18n.S.batchDeleteTitle) },
            text = { Text(com.lucent.app.i18n.S.batchDeleteBody(1)) },
            confirmButton = {
                TextButton(onClick = {
                    messageToDelete = null
                    AssistantController.deleteMessages(context.applicationContext, setOf(target.id))
                }) { Text(com.lucent.app.i18n.S.actionDelete) }
            },
            dismissButton = {
                TextButton(onClick = { messageToDelete = null }) { Text(com.lucent.app.i18n.S.actionCancel) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp).padding(bottom = LocalBottomBarInset.current)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { conversationMenuOpen = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val current = AssistantController.conversations.firstOrNull { it.id == AssistantController.currentConversationId }
                    Icon(Icons.Default.Forum, contentDescription = null, tint = onGradient, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        current?.title?.let { convDisplayTitle(it) }?.ifBlank { com.lucent.app.i18n.S.conversationFallback } ?: com.lucent.app.i18n.S.newConversation,
                        color = onGradient,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = com.lucent.app.i18n.S.a11ySwitchConversation,
                        tint = onGradient,
                        modifier = Modifier.size(24.dp)
                    )
                }
                LucentGlassDropdownMenu(
                    expanded = conversationMenuOpen,
                    onDismissRequest = {
                        conversationMenuOpen = false
                        conversationSearch = ""
                        focusManager.clearFocus()
                    },
                    backgroundAlpha = 0.95f
                ) {
                    val convos = AssistantController.conversations
                    Column(modifier = Modifier.width(210.dp).clearFocusOnTap(focusManager)) {
                        OutlinedTextField(
                            value = conversationSearch,
                            onValueChange = { conversationSearch  = com.lucent.app.collapseExcessBlankLines(it) },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                        HorizontalDivider()

                        val searching = conversationSearch.isNotBlank()
                        if (searching) {
                            if (deepMatches.isEmpty()) {
                                LucentGlassDropdownMenuItem(text = { Text(com.lucent.app.i18n.S.noMatches) }, onClick = { }, enabled = false)
                            } else {
                                Column(
                                    modifier = Modifier
                                        .heightIn(max = 280.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    deepMatches.forEachIndexed { i, match ->
                                        key(match.messageId, match.matchStart, i) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        conversationMenuOpen = false
                                                        conversationSearch = ""
                                                        focusManager.clearFocus()
                                                        autoScroll = false
                                                        pendingJump = match
                                                        if (AssistantController.currentConversationId != match.conversationId) {
                                                            AssistantController.switchConversation(
                                                                context.applicationContext,
                                                                match.conversationId
                                                            )
                                                        }
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        convDisplayTitle(match.conversationTitle).ifBlank { com.lucent.app.i18n.S.conversationFallback },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        fontSize = 11.sp,
                                                        color = onGradientMuted
                                                    )
                                                    val previewed = remember(match.snippet, match.hitInSnippetStart, match.hitInSnippetLength) {
                                                        buildAnnotatedString {
                                                            val s = match.hitInSnippetStart.coerceIn(0, match.snippet.length)
                                                            val e = (match.hitInSnippetStart + match.hitInSnippetLength).coerceIn(s, match.snippet.length)
                                                            append(match.snippet.substring(0, s))
                                                            withStyle(SpanStyle(color = onGradient, fontWeight = FontWeight.Bold)) {
                                                                append(match.snippet.substring(s, e))
                                                            }
                                                            append(match.snippet.substring(e))
                                                        }
                                                    }
                                                    Text(
                                                        previewed,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        fontSize = 13.sp,
                                                        color = onGradientMuted
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (convos.isEmpty()) {
                            LucentGlassDropdownMenuItem(text = { Text(com.lucent.app.i18n.S.noSavedConversations) }, onClick = { conversationMenuOpen = false }, enabled = false)
                        } else {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 280.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                convos.forEach { convo ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    conversationMenuOpen = false
                                                    conversationSearch = ""
                                                    focusManager.clearFocus()
                                                    AssistantController.switchConversation(context.applicationContext, convo.id)
                                                }
                                                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
                                        ) {
                                            Text(
                                                convDisplayTitle(convo.title).ifBlank { com.lucent.app.i18n.S.conversationFallback },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = if (convo.id == AssistantController.currentConversationId) onGradient else onGradientMuted
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                conversationMenuOpen = false
                                                conversationSearch = ""
                                                focusManager.clearFocus()
                                                convoActions = convo
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.MoreVert,
                                                contentDescription = com.lucent.app.i18n.S.a11yConversationOptions(convo.title.ifBlank { com.lucent.app.i18n.S.thisConversation }),
                                                tint = onGradientMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val toolkit = com.lucent.app.harness.HarnessRuntime.config()
                TodoChip(
                    conversationId = AssistantController.currentConversationId,
                    tint = onGradient,
                    mutedTint = onGradientMuted
                )
                GoalChip(
                    conversationId = AssistantController.currentConversationId,
                    tint = onGradient,
                    mutedTint = onGradientMuted
                )
                if (toolkit.enabled) {
                    JobsChip(tint = onGradient, mutedTint = onGradientMuted)
                }
                if (toolkit.enabled && toolkit.subAgents) {
                    SubAgentChip(
                        conversationId = AssistantController.currentConversationId,
                        tint = onGradient,
                        mutedTint = onGradientMuted
                    )
                }
                GlassRoundButton(
                    icon = Icons.Default.Archive,
                    contentDescription = com.lucent.app.i18n.S.a11yExportChat,
                    onClick = {
                        onSaveZip(
                            "lucent-chat.zip",
                            buildChatExportEntries(messages, assistantName.ifBlank { "Lucent" })
                        )
                    },
                    tint = onGradient,
                    enabled = messages.isNotEmpty(),
                    diameter = 40.dp
                )
                GlassRoundButton(
                    icon = Icons.Default.Delete,
                    contentDescription = com.lucent.app.i18n.S.deleteConversationTitle.removeSuffix("?").removeSuffix("？"),
                    onClick = { showClearConfirm = true },
                    tint = onGradient,
                    enabled = AssistantController.currentConversationId != null && messages.isNotEmpty(),
                    diameter = 40.dp
                )
                GlassRoundButton(
                    icon = androidx.compose.material.icons.Icons.Default.Keyboard,
                    contentDescription = com.lucent.app.i18n.S.tabTerminal,
                    onClick = { com.lucent.app.AppNavigation.requestTerminal() },
                    tint = onGradient,
                    diameter = 40.dp
                )
                GlassRoundButton(
                    icon = Icons.Default.Add,
                    contentDescription = com.lucent.app.i18n.S.newConversation,
                    onClick = {
                        conversationMenuOpen = false
                        conversationSearch = ""
                        pendingJump = null
                        AssistantController.startNewConversation(context.applicationContext)
                    },
                    tint = onGradient,
                    diameter = 40.dp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (selectingMessageId != null) {
                                selectingMessageId = null
                                selectionSeedPoint = null
                            }
                        }
                    )
                }
        ) {
            val bubbleWidths = remember(maxWidth) { computeChatBubbleWidths(maxWidth.value) }
            val assistantMinWidth = bubbleWidths.assistantMinDp.dp
            val assistantMaxWidth = bubbleWidths.assistantMaxDp.dp
            val userMaxWidth = bubbleWidths.userMaxDp.dp
            LazyColumn(
                modifier = Modifier.fillMaxSize().hazeSource(state = LocalHazeState.current),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (messages.isEmpty() && assistantName.isNotBlank()) {
                    item(key = "greeting") {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .widthIn(min = assistantMinWidth, max = assistantMaxWidth)
                                    .width(IntrinsicSize.Max)
                                    .frostedGlass()
                                    .padding(12.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        com.lucent.app.i18n.S.assistantGreeting(assistantName)
                                            .withLineStartPunctuationAllowed(),
                                        color = onGradient
                                    )
                                }
                            }
                        }
                    }
                }
                items(filteredMessages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    val isHighlighted = msg.id == highlightMessageId
                    val bounce = remember(msg.id) { Animatable(1f) }
                    LaunchedEffect(msg.id, isHighlighted, highlightPulse) {
                        if (isHighlighted) {
                            repeat(2) {
                                bounce.animateTo(1.06f, tween(110))
                                bounce.animateTo(1f, tween(140))
                            }
                        }
                    }
                    var messageSize by remember(msg.id) { mutableStateOf(IntSize.Zero) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .swipeToReply(enabled = canReply) { draft.quoteTarget = msg },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                        val widthModifier = if (isUser) {
                            Modifier
                                .widthIn(max = userMaxWidth)
                                .width(IntrinsicSize.Max)
                        } else {
                            Modifier
                                .widthIn(min = assistantMinWidth, max = assistantMaxWidth)
                                .width(IntrinsicSize.Max)
                        }
                        Column(
                            modifier = Modifier
                                .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                                .then(widthModifier)
                                .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
                                .frostedGlass()
                                .onSizeChanged { messageSize = it }
                                .onSecondaryClick {
                                    Haptics.tick(context)
                                    contextMenuOffset = Offset.Zero
                                    contextMenuMessage = msg
                                }
                                .pointerInput(msg.id) {
                                    detectTapGestures(
                                        onLongPress = { press ->
                                            if (selectingMessageId != msg.id) {
                                                Haptics.tick(context)
                                                contextMenuOffset = press
                                                selectionSeedPoint = press
                                                contextMenuMessage = msg
                                            }
                                        },
                                        onTap = {
                                            if (selectingMessageId != null) {
                                                selectingMessageId = null
                                                selectionSeedPoint = null
                                            }
                                        }
                                    )
                                }
                                .padding(12.dp)
                        ) {
                            val savedTrace = if (!isUser) remember(msg.id, msg.agentTrace) {
                                AgentTraceCodec.decode(msg.agentTrace)
                            } else null
                            val reasoning = if (!isUser) msg.reasoningText.orEmpty() else ""
                            val hasProcessContent = savedTrace != null || reasoning.isNotBlank()
                            var processVisible by remember(msg.id) { mutableStateOf<Boolean?>(null) }

                            if (!isUser && (assistantName.isNotBlank() || hasProcessContent)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (assistantName.isNotBlank()) {
                                        Text(
                                            assistantName,
                                            color = onGradientMuted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    if (hasProcessContent) {
                                        IconButton(
                                            onClick = { processVisible = !(processVisible ?: false) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                if (processVisible ?: false) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null,
                                                tint = onGradientMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            val quotedText = msg.quotedText
                            if (quotedText != null) {
                                val quotedAuthor = if (msg.quotedRole == "user") com.lucent.app.i18n.S.exportYou
                                    else assistantName.ifBlank { "Assistant" }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(onGradient.copy(alpha = 0.08f))
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Text(quotedAuthor, color = onGradientMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(quotedText.replace('\n', ' '), color = onGradientMuted.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            val attachmentsAll = remember(msg.id, msg.attachmentData, msg.attachmentList) {
                                com.lucent.app.data.ChatAttachments.all(
                                    msg.attachmentMime, msg.attachmentData, msg.attachmentName, msg.attachmentList)
                            }
                            attachmentsAll.forEach { att ->
                                val fileName = att.name.ifBlank { "file" }
                                Row(
                                    modifier = Modifier
                                        .padding(bottom = 8.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.10f))
                                        .clickable {
                                            viewingAttachment = chatAttachments.firstOrNull { it.data == att.data }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = onGradient)
                                    Text(
                                        fileName,
                                        color = onGradient,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false).padding(start = 6.dp)
                                    )
                                }
                            }

                            if (!isUser && (processVisible ?: false)) {
                                if (agentModeOn && savedTrace != null) {
                                    AgentTracePanel(
                                        trace = savedTrace,
                                        tint = onGradient,
                                        mutedTint = onGradientMuted
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                                if (reasoning.isNotBlank()) {
                                    AssistantReasoningBlock(
                                        reasoning = reasoning,
                                        tint = onGradient,
                                        mutedTint = onGradientMuted
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                }
                            }
                            val messageContent: @Composable () -> Unit = {
                                val plainContent = isUser ||
                                    (isHighlighted && highlightLen > 0)
                                if (!plainContent) {
                                    MarkdownText(msg.content.withLineStartPunctuationAllowed())
                                } else {
                                    val contentText = if (isHighlighted && highlightLen > 0) {
                                        buildAnnotatedString {
                                            val s = highlightStart.coerceIn(0, msg.content.length)
                                            val e = (highlightStart + highlightLen).coerceIn(s, msg.content.length)
                                            appendWithUrls(msg.content.substring(0, s).withLineStartPunctuationAllowed(), onGradient)
                                            withStyle(SpanStyle(background = Color(0x66FFC107), fontWeight = FontWeight.Bold)) {
                                                append(msg.content.substring(s, e).withLineStartPunctuationAllowed())
                                            }
                                            appendWithUrls(msg.content.substring(e).withLineStartPunctuationAllowed(), onGradient)
                                        }
                                    } else {
                                        buildAnnotatedStringWithUrls(msg.content.withLineStartPunctuationAllowed(), onGradient)
                                    }
                                    Text(contentText, color = onGradient)
                                }
                            }
                            if (selectingMessageId == msg.id) {
                                SelectableMessageContent(
                                    msg = msg,
                                    seedPoint = selectionSeedPoint,
                                    onSeedConsumed = { selectionSeedPoint = null },
                                    onSelectionDone = {
                                        selectingMessageId = null
                                        selectionSeedPoint = null
                                    }
                                )
                            } else {
                                messageContent()
                            }
                            if (!isUser) {
                                val siblings = variantGroups[msg.replyToId]
                                if (msg.replyToId != 0L && siblings != null && siblings.size > 1) {
                                    val current = siblings.indexOfFirst { it.id == msg.id }.coerceAtLeast(0)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { AssistantController.selectVariant(msg.replyToId, current - 1) },
                                            enabled = current > 0,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.ChevronLeft, contentDescription = com.lucent.app.i18n.S.variantPrevious, tint = onGradientMuted, modifier = Modifier.size(18.dp))
                                        }
                                        Text(
                                            "${current + 1}/${siblings.size}",
                                            color = onGradientMuted,
                                            fontSize = 11.sp
                                        )
                                        IconButton(
                                            onClick = { AssistantController.selectVariant(msg.replyToId, current + 1) },
                                            enabled = current < siblings.size - 1,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.ChevronRight, contentDescription = com.lucent.app.i18n.S.variantNext, tint = onGradientMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                if (msg.tokens > 0) {
                                    Text(
                                        TokenEstimator.label(msg.tokens),
                                        color = onGradientMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.align(Alignment.End)
                                    )
                                }
                            }
                        LucentGlassDropdownMenu(
                            expanded = contextMenuMessage?.id == msg.id,
                            onDismissRequest = { contextMenuMessage = null },
                            offset = with(androidx.compose.ui.platform.LocalDensity.current) {
                                DpOffset(
                                    contextMenuOffset.x.toDp(),
                                    (contextMenuOffset.y - messageSize.height - 12.dp.toPx()).toDp()
                                )
                            }
                        ) {
                            LucentGlassDropdownMenuItem(
                                text = { Text(com.lucent.app.i18n.S.msgCopyWhole) },
                                onClick = {
                                    contextMenuMessage = null
                                    copyToClipboard(context, msg.content)
                                }
                            )
                            LucentGlassDropdownMenuItem(
                                text = { Text(com.lucent.app.i18n.S.actionSelectText) },
                                onClick = {
                                    contextMenuMessage = null
                                    selectingMessageId = msg.id
                                }
                            )
                            if (canReply) {
                                LucentGlassDropdownMenuItem(
                                    text = { Text(com.lucent.app.i18n.S.actionReply) },
                                    onClick = {
                                        contextMenuMessage = null
                                        draft.quoteTarget = msg
                                    }
                                )
                            }
                            LucentGlassDropdownMenuItem(
                                text = { Text(com.lucent.app.i18n.S.a11yExportChat) },
                                onClick = {
                                    contextMenuMessage = null
                                    onSaveZip(
                                        "lucent-message.zip",
                                        buildChatExportEntries(listOf(msg), assistantName.ifBlank { "Lucent" })
                                    )
                                }
                            )
                            if (isUser) {
                                LucentGlassDropdownMenuItem(
                                    text = { Text(com.lucent.app.i18n.S.actionResend) },
                                    enabled = !sending,
                                    onClick = {
                                        contextMenuMessage = null
                                        val useLocal = localModelEnabled
                                        AssistantController.resend(
                                            appContext = context.applicationContext,
                                            message = msg,
                                            url = savedUrl,
                                            spec = when (savedSpecStr) {
                                                "anthropic" -> ApiSpec.ANTHROPIC
                                                "google" -> ApiSpec.GOOGLE
                                                else -> ApiSpec.OPENAI
                                            },
                                            key = savedKey, model = savedModel,
                                            name = assistantName.ifBlank { "Lucent" }, style = assistantStyle,
                                            memoryTier = effectiveTier,
                                            webSearchEnabled = webSearchEnabled,
                                            typingHapticsEnabled = typingHapticsEnabled,
                                            useLocalModel = useLocal,
                                            useLocalTools = localToolsEnabled,
                                            useLocalGpu = localGpuEnabled,
                                            confirmTools = confirmToolsEnabled,
                                            smallModelMode = smallModelMode,
                                            agentMode = agentModeOn,
                                            localWebSearch = webSearchEnabled,
                                            reasoning = reasoningKey
                                        )
                                    }
                                )
                            }
                            LucentGlassDropdownMenuItem(
                                text = { Text(com.lucent.app.i18n.S.actionDelete) },
                                isDestructive = true,
                                onClick = {
                                    contextMenuMessage = null
                                    messageToDelete = msg
                                }
                            )
                        }
                        }
                        }
                    }
                }
                if (streamingText != null) {
                    item(key = "streaming") {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .widthIn(min = assistantMinWidth, max = assistantMaxWidth)
                                    .width(IntrinsicSize.Max)
                                    .frostedGlass()
                                    .padding(12.dp)
                            ) {
                                if (assistantName.isNotBlank()) {
                                    Text(
                                        assistantName,
                                        color = onGradientMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }
                                if (liveTrace != null) {
                                    if (agentModeOn) {
                                        AgentTracePanel(
                                            trace = liveTrace,
                                            tint = onGradient,
                                            mutedTint = onGradientMuted,
                                            initiallyExpanded = false,
                                            showWhenEmpty = true
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                    } else if (liveTrace.reasoning.isNotBlank()) {
                                        AssistantReasoningBlock(
                                            reasoning = liveTrace.reasoning,
                                            tint = onGradient,
                                            mutedTint = onGradientMuted
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                }
                                SelectionContainer {
                                    MarkdownText(streamingText.withLineStartPunctuationAllowed())
                                }
                            }
                        }
                    }
                }
                if (thinking && streamingText == null && pendingConfirmation == null) {
                    item(key = "thinking") {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .widthIn(min = assistantMinWidth, max = assistantMaxWidth)
                                    .width(IntrinsicSize.Max)
                                    .frostedGlass()
                                    .padding(12.dp)
                            ) {
                                if (liveTrace != null) {
                                    if (agentModeOn) {
                                        AgentTracePanel(
                                            trace = liveTrace,
                                            tint = onGradient,
                                            mutedTint = onGradientMuted,
                                            initiallyExpanded = false,
                                            showWhenEmpty = true
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                    } else if (liveTrace.reasoning.isNotBlank()) {
                                        AssistantReasoningBlock(
                                            reasoning = liveTrace.reasoning,
                                            tint = onGradient,
                                            mutedTint = onGradientMuted
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                }
                                ThinkingBubble(
                                    name = assistantName,
                                    tint = onGradient,
                                    mutedTint = onGradientMuted,
                                    loadingModel = loadingModel
                                )
                            }
                        }
                    }
                }
                if (shownError.isNotBlank()) {
                    item(key = "error") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (agentModeOn && controllerErrorTrace != null) {
                                AgentTracePanel(
                                    trace = controllerErrorTrace,
                                    tint = onGradient,
                                    mutedTint = onGradientMuted,
                                    initiallyExpanded = false
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                            Text(
                                shownError,
                                color = if (onGradient == Color.White) Color(0xFFFFC1C1) else Color(0xFFC62828),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).longPressCopy(context, shownError)
                            )
                        }
                    }
                }
            }

            JumpToLatestButton(
                visible = !atBottom,
                tint = onGradient,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                onClick = {
                    autoScroll = true
                    scope.launch { listState.scrollToLatest() }
                }
            )
        }

        if (localModelEnabled && !localToolsEnabled) {
            Text(
                com.lucent.app.i18n.S.localToolsOffHint,
                color = onGradientMuted,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
        if (canReply && draft.quoteTarget != null) {
            val q = draft.quoteTarget!!
            val author = if (q.role == "user") com.lucent.app.i18n.S.exportYou else assistantName.ifBlank { "Lucent" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(author, color = onGradient, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        q.content.replace('\n', ' '),
                        color = onGradientMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { draft.quoteTarget = null }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = com.lucent.app.i18n.S.actionCancel, tint = onGradientMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (draft.attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                draft.attachments.forEachIndexed { index, att ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = null, tint = onGradientMuted, modifier = Modifier.size(14.dp))
                        Text(
                            att.name,
                            color = onGradientMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        IconButton(
                            onClick = { draft.attachments = draft.attachments.filterIndexed { i, _ -> i != index } },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = com.lucent.app.i18n.S.a11yRemoveAttachment,
                                tint = onGradientMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
        val submitMessage: () -> Unit = submit@{
            val text = draft.input.trim()
            val attachments = draft.attachments.map {
                com.lucent.app.data.Attachment(it.mime, it.data, it.name)
            }
            val quoteTarget = draft.quoteTarget
            if (text.isBlank() && attachments.isEmpty()) return@submit
            val useLocal = localModelEnabled
            if (!useLocal && (savedUrl.isBlank() || savedModel.isBlank())) {
                draft.error = com.lucent.app.i18n.S.setupApiFirst
                return@submit
            }
            draft.input = ""
            draft.attachments = emptyList()
            draft.error = ""
            draft.quoteTarget = null
            autoScroll = true
            val spec = when (savedSpecStr) {
                "anthropic" -> ApiSpec.ANTHROPIC
                "google" -> ApiSpec.GOOGLE
                else -> ApiSpec.OPENAI
            }
            AssistantController.send(
                appContext = context.applicationContext,
                text = text,
                attachmentMime = attachments.firstOrNull()?.mime,
                attachmentData = attachments.firstOrNull()?.data,
                attachmentName = attachments.firstOrNull()?.name,
                attachments = attachments,
                url = savedUrl, spec = spec, key = savedKey, model = savedModel,
                name = assistantName.ifBlank { "Lucent" }, style = assistantStyle,
                memoryTier = effectiveTier,
                webSearchEnabled = webSearchEnabled,
                typingHapticsEnabled = typingHapticsEnabled,
                useLocalModel = useLocal,
                useLocalTools = localToolsEnabled,
                useLocalGpu = localGpuEnabled,
                confirmTools = confirmToolsEnabled,
                smallModelMode = smallModelMode,
                agentMode = agentModeOn,
                localWebSearch = webSearchEnabled,
                reasoning = reasoningKey,
                quoteTarget = quoteTarget
            )
            onSubmitted()
        }

        DisableSelection {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                    ComposerGlassButton(
                        icon = Icons.Default.AttachFile,
                        contentDescription = com.lucent.app.i18n.S.a11yAttachFile,
                        onClick = { attachMenuOpen = true },
                        tint = onGradient
                    )
                    LucentGlassDropdownMenu(expanded = attachMenuOpen, onDismissRequest = { attachMenuOpen = false }) {
                        attachMenuContent { attachMenuOpen = false }
                    }
                }
                OutlinedTextField(
                    value = draft.input,
                    onValueChange = {
                        draft.input = com.lucent.app.collapseExcessBlankLines(it)
                        AssistantController.notifyUserTyping()
                    },
                    trailingIcon = {
                        var inputExpanded by androidx.compose.runtime.remember {
                            androidx.compose.runtime.mutableStateOf(false)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            QuickModelSwitcher(
                                currentModel = savedModel,
                                recents = modelRecents,
                                baseUrl = savedUrl,
                                spec = when (savedSpecStr) {
                                    "anthropic" -> ApiSpec.ANTHROPIC
                                    "google" -> ApiSpec.GOOGLE
                                    else -> ApiSpec.OPENAI
                                },
                                apiKey = savedKey,
                                selectedModels = activeApiProfile?.selectedModels ?: emptyList(),
                                hasProfile = activeApiProfile != null,
                                localModelEnabled = localModelEnabled,
                                tint = onGradient,
                                mutedTint = onGradientMuted,
                                onPickCloudModel = { model -> scope.launch { repo.setActiveModel(model) } },
                                onSelectedModelsChange = { picked -> persistSelectedModels(picked) },
                                buttonSize = 34.dp,
                                plain = true,
                                reasoningProviderId = com.lucent.app.data.ApiProviders.forRequest(savedSpecStr, savedUrl),
                                reasoningCurrent = reasoningKey,
                                onPickReasoning = { picked ->
                                    SettingsCache.reasoning = picked.key
                                    scope.launch { repo.setReasoning(picked.key) }
                                }
                            )
                            DictationButton(
                                onText = { spoken ->
                                    draft.input = com.lucent.app.collapseExcessBlankLines(
                                        if (draft.input.isBlank()) spoken
                                        else draft.input + (if (draft.input.endsWith(" ")) "" else " ") + spoken
                                    )
                                },
                                modifier = Modifier.size(34.dp)
                            )
                            IconButton(
                                onClick = { inputExpanded = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.OpenInFull,
                                    contentDescription = com.lucent.app.i18n.S.expandTextBox,
                                    tint = onGradientMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        if (inputExpanded) {
                            LucentExpandedInput(
                                value = draft.input,
                                onValueChange = {
                                    draft.input = com.lucent.app.collapseExcessBlankLines(it)
                                    AssistantController.notifyUserTyping()
                                },
                                placeholder = com.lucent.app.i18n.S.messagePlaceholder,
                                title = com.lucent.app.i18n.S.messagePlaceholder,
                                onCollapse = { inputExpanded = false }
                            )
                        }
                    },
                    placeholder = { Text(com.lucent.app.i18n.S.messagePlaceholder, fontSize = 13.sp) },
                    singleLine = inputSingleLine,
                    maxLines = inputMaxLines,
                    textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                    modifier = Modifier.weight(1f).then(inputModifier(submitMessage, false))
                )
                if (sending) {
                    ComposerGlassButton(
                        icon = Icons.Default.Stop,
                        contentDescription = com.lucent.app.i18n.S.a11yStopGenerating,
                        onClick = { AssistantController.stopGeneration() },
                        tint = onGradient,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
                ComposerGlassButton(
                    icon = Icons.AutoMirrored.Filled.Send,
                    contentDescription = com.lucent.app.i18n.S.a11ySend,
                    onClick = submitMessage,
                    tint = onGradient,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
        }
    }
}
}


@Composable
private fun JumpToLatestButton(
    visible: Boolean,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.15f))
                .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = com.lucent.app.i18n.S.a11yJumpToLatest, tint = tint)
        }
    }
}

@Composable
private fun ThinkingBubble(name: String, tint: Color, mutedTint: Color, loadingModel: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "thinking")
    Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (loadingModel) com.lucent.app.i18n.S.lmLoadingIndicator
            else com.lucent.app.i18n.S.thinkingIndicator(name),
            color = mutedTint,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.width(4.dp))
        for (i in 0 until 3) {
            val dotAlpha by transition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 600, delayMillis = i * 200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot$i"
            )
            Text(
                "•",
                color = tint,
                fontSize = 18.sp,
                modifier = Modifier.alpha(dotAlpha).padding(horizontal = 1.dp)
            )
        }
    }
    if (loadingModel) {
        Text(
            com.lucent.app.i18n.S.lmFirstLoadHint,
            color = mutedTint,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    }
}



private fun buildChatExportEntries(
    messages: List<ChatMessage>,
    assistantName: String
): List<Pair<String, ByteArray>> {
    val entries = mutableListOf<Pair<String, ByteArray>>()
    val sb = StringBuilder()
    val tz = kotlinx.datetime.TimeZone.currentSystemDefault()
    var attIndex = 1
    messages.forEach { m ->
        val who = if (m.role == "assistant") assistantName else com.lucent.app.i18n.S.exportYou
        val dt = kotlinx.datetime.Instant.fromEpochMilliseconds(m.timestamp).toLocalDateTime(tz)
        val time = "${dt.year.toString().padStart(4, '0')}-${dt.monthNumber.toString().padStart(2, '0')}-${dt.dayOfMonth.toString().padStart(2, '0')} ${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
        sb.append("[").append(time).append("] ").append(who).append(":\n")
        sb.append(m.content).append("\n")
        com.lucent.app.data.ChatAttachments.all(m.attachmentMime, m.attachmentData, m.attachmentName, m.attachmentList)
            .forEach { att ->
                val entryName = "%02d_%s".format(attIndex, sanitizeExportName(att.name.ifBlank { "attachment" }))
                val bytes = try { Base64.Mime.decode(att.data) } catch (t: Throwable) { ByteArray(0) }
                entries.add(entryName to bytes)
                sb.append("[attachment: ").append(entryName).append("]\n")
                attIndex++
            }
        sb.append("\n")
    }
    entries.add(0, "chat.txt" to sb.toString().toByteArray())
    return entries
}

private fun sanitizeExportName(name: String): String =
    name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "file" }

private fun convDisplayTitle(title: String): String =
    if (title == "New conversation") com.lucent.app.i18n.S.newConversation else title

private const val ZWSP = '\u200B'

private const val CLINGY_CJK_PUNCT = "，。、；：！？）】》〉」』〕〗〙〛％…‥"

private fun isCjkContext(ch: Char): Boolean {
    val c = ch.code
    return (c in 0x4E00..0x9FFF) ||
        (c in 0x3400..0x4DBF) ||
        (c in 0x3040..0x30FF) ||
        (c in 0x3000..0x303F) ||
        (c in 0xFF00..0xFFEF) ||
        (c in 0xAC00..0xD7AF) ||
        (c in 0xF900..0xFAFF)
}

private fun String.withLineStartPunctuationAllowed(): String {
    if (isEmpty()) return this
    val sb = StringBuilder(length + 8)
    var prev = '\u0000'
    for (ch in this) {
        if (ch in CLINGY_CJK_PUNCT && isCjkContext(prev)) sb.append(ZWSP)
        sb.append(ch)
        prev = ch
    }
    return sb.toString()
}

@Composable
private fun SelectableMessageContent(
    msg: ChatMessage,
    seedPoint: Offset?,
    onSeedConsumed: () -> Unit,
    onSelectionDone: () -> Unit
) {
    val onGradient = LocalOnGradient.current
    val systemToolbar = LocalTextToolbar.current
    val currentOnSelectionDone by rememberUpdatedState(onSelectionDone)
    val oneShotToolbar = remember(systemToolbar) {
        OneShotTextToolbar(systemToolbar) { currentOnSelectionDone() }
    }
    var fieldValue by remember(msg.id) { mutableStateOf(TextFieldValue(msg.content)) }
    var layoutResult by remember(msg.id) { mutableStateOf<TextLayoutResult?>(null) }
    var fieldPosInBubble by remember(msg.id) { mutableStateOf<Offset?>(null) }
    var seedApplied by remember(msg.id) { mutableStateOf(false) }
    LaunchedEffect(layoutResult, fieldPosInBubble) {
        val result = layoutResult
        val pos = fieldPosInBubble
        if (!seedApplied && result != null && pos != null) {
            seedApplied = true
            val point = seedPoint
            if (point != null) {
                val offset = result.getOffsetForPosition(point - pos)
                fieldValue = fieldValue.copy(selection = result.getWordBoundary(offset))
            }
            onSeedConsumed()
        }
    }
    CompositionLocalProvider(LocalTextToolbar provides oneShotToolbar) {
        BasicTextField(
            value = fieldValue,
            onValueChange = { fieldValue = it },
            readOnly = true,
            textStyle = LocalTextStyle.current.copy(color = onGradient),
            cursorBrush = SolidColor(onGradient),
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { fieldPosInBubble = it.positionInParent() },
            onTextLayout = { layoutResult = it }
        )
    }
}

internal data class ChatBubbleWidths(
    val assistantMinDp: Float,
    val assistantMaxDp: Float,
    val userMaxDp: Float
)

internal fun computeChatBubbleWidths(availableWidthDp: Float): ChatBubbleWidths {
    val safeAvailable = availableWidthDp.coerceAtLeast(120f)
    val rawAssistantMax = when {
        safeAvailable < 480f -> safeAvailable * 0.94f
        safeAvailable < 840f -> (safeAvailable * 0.88f).coerceAtMost(760f)
        else -> (safeAvailable * 0.82f).coerceAtMost(860f)
    }.coerceAtMost(safeAvailable)

    val rawAssistantMin = when {
        safeAvailable < 480f -> (safeAvailable * 0.64f).coerceAtLeast(180f)
        safeAvailable < 840f -> (safeAvailable * 0.52f).coerceIn(240f, 380f)
        else -> (safeAvailable * 0.42f).coerceIn(280f, 440f)
    }.coerceAtMost(rawAssistantMax)

    val rawUserMax = when {
        safeAvailable < 480f -> safeAvailable * 0.86f
        safeAvailable < 840f -> (safeAvailable * 0.78f).coerceAtMost(640f)
        else -> (safeAvailable * 0.72f).coerceAtMost(680f)
    }.coerceAtMost(safeAvailable)

    return ChatBubbleWidths(
        assistantMinDp = rawAssistantMin,
        assistantMaxDp = rawAssistantMax,
        userMaxDp = rawUserMax
    )
}

private class OneShotTextToolbar(
    private val delegate: TextToolbar,
    private val onCopied: () -> Unit
) : TextToolbar by delegate {
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        delegate.showMenu(
            rect,
            onCopyRequested?.let { copy -> { copy(); onCopied() } },
            onPasteRequested,
            onCutRequested,
            onSelectAllRequested
        )
    }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
        onShareRequested: (() -> Unit)?
    ) {
        delegate.showMenu(
            rect,
            onCopyRequested?.let { copy -> { copy(); onCopied() } },
            onPasteRequested,
            onCutRequested,
            onSelectAllRequested,
            onShareRequested
        )
    }
}

private fun Modifier.swipeToReply(
    enabled: Boolean,
    onQuote: () -> Unit
): Modifier {
    if (!enabled) return this
    return composed {
        val context = LocalPlatformContext.current
        val density = LocalDensity.current
        val viewConfig = LocalViewConfiguration.current
        val scope = rememberCoroutineScope()
        val currentOnQuote by rememberUpdatedState(onQuote)
        val onGradient = LocalOnGradient.current
        val offsetX = remember { Animatable(0f) }
        var isArmed by remember { mutableStateOf(false) }
        val triggerPx = with(density) { 56.dp.toPx() }
        val maxOffsetPx = with(density) { 72.dp.toPx() }
        val touchSlop = viewConfig.touchSlop

        this
            .drawWithContent {
                drawContent()
                val currentOffset = offsetX.value
                if (currentOffset > 4.dp.toPx()) {
                    val alpha = (currentOffset / triggerPx).coerceIn(0f, 1f)
                    val centerX = currentOffset / 2f
                    val centerY = size.height / 2f
                    val arrowPath = Path().apply {
                        moveTo(centerX + 7.dp.toPx(), centerY)
                        lineTo(centerX + 1.dp.toPx(), centerY - 6.dp.toPx())
                        moveTo(centerX + 7.dp.toPx(), centerY)
                        lineTo(centerX + 1.dp.toPx(), centerY + 6.dp.toPx())
                        moveTo(centerX + 7.dp.toPx(), centerY)
                        cubicTo(
                            centerX - 2.dp.toPx(), centerY,
                            centerX - 7.dp.toPx(), centerY + 2.dp.toPx(),
                            centerX - 7.dp.toPx(), centerY + 7.dp.toPx()
                        )
                    }
                    drawPath(
                        path = arrowPath,
                        color = onGradient.copy(alpha = alpha * (if (isArmed) 1f else 0.6f)),
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
            .graphicsLayer {
                translationX = offsetX.value
            }
            .pointerInput(enabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var locked = false
                    val pointerId = down.id

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            break
                        }
                        val dx = change.position.x - change.previousPosition.x
                        val dy = change.position.y - change.previousPosition.y
                        totalDx += dx
                        totalDy += dy

                        if (!locked) {
                            if (kotlin.math.abs(totalDx) > kotlin.math.abs(totalDy) * 1.5f && totalDx > 0f) {
                                change.consume()
                            }
                            val distance = kotlin.math.hypot(totalDx, totalDy)
                            if (distance > touchSlop) {
                                if (totalDx > 0f && kotlin.math.abs(totalDx) > kotlin.math.abs(totalDy) * 1.5f) {
                                    locked = true
                                    change.consume()
                                } else {
                                    return@awaitEachGesture
                                }
                            }
                        } else {
                            change.consume()
                            val rawDistance = totalDx.coerceAtLeast(0f)
                            val dampedDistance = if (rawDistance <= triggerPx) {
                                rawDistance
                            } else {
                                triggerPx + (rawDistance - triggerPx) * 0.25f
                            }
                            val targetOffset = dampedDistance.coerceAtMost(maxOffsetPx)
                            scope.launch { offsetX.snapTo(targetOffset) }

                            if (!isArmed && rawDistance >= triggerPx) {
                                isArmed = true
                                Haptics.tick(context)
                            } else if (isArmed && rawDistance < triggerPx) {
                                isArmed = false
                            }
                        }
                    }

                    if (isArmed) {
                        currentOnQuote()
                        isArmed = false
                    }
                    scope.launch {
                        offsetX.animateTo(
                            0f,
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
            }
    }
}

