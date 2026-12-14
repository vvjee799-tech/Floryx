package com.flowchat.app.presentation.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.flowchat.app.R
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.presentation.common.pressFade
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val BottomMessageAnchorKey = "bottom-message-anchor"

private class ViewportHeightTracker {
    var lastMaxHeight: Int = -1
    var previousReadingHeight: Int = 0
    var previousImeBottom: Int = 0
}

internal data class VisibleMessageLayout(val index: Int, val offset: Int, val size: Int)

internal fun resolveKeyboardShrinkSnapIndex(
    followLatest: Boolean,
    isScrollInProgress: Boolean,
    previousHeight: Int,
    newHeight: Int,
    previousImeBottom: Int,
    currentImeBottom: Int,
    visibleMessages: List<VisibleMessageLayout>
): Int? {
    if (followLatest || isScrollInProgress) return null
    if (currentImeBottom <= previousImeBottom) return null
    if (previousHeight <= 0 || newHeight !in 1 until previousHeight) return null
    val firstMessage = visibleMessages.firstOrNull() ?: return null
    val anyItemCleanlyVisible = visibleMessages.any { item ->
        item.offset >= 0 && item.offset + item.size <= newHeight
    }
    if (firstMessage.offset >= 0 || anyItemCleanlyVisible) return null
    val target = visibleMessages.firstOrNull { it.offset >= 0 && it.size <= newHeight }
        ?: firstMessage.takeIf { it.size <= newHeight }
    return target?.index
}

@Composable
internal fun MessageList(
    messages: List<Message>, assistantAvatarPath: String?, userAvatarPath: String?, showAvatars: Boolean,
    modifier: Modifier = Modifier, hasOlderMessages: Boolean = false, onLoadOlder: () -> Unit = {},
    scheduleCards: @Composable (String) -> Unit = {},
    statusKey: Any? = null, statusContent: (@Composable () -> Unit)? = null
) {
    key(messages.firstOrNull()?.conversationId) {
        CompositionLocalProvider(LocalHistoryMarkdown provides remember { HistoryMarkdown() }) {
            ConversationMessageList(messages, assistantAvatarPath, userAvatarPath, showAvatars, modifier,
                hasOlderMessages, onLoadOlder, scheduleCards, statusKey, statusContent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationMessageList(
    messages: List<Message>, assistantAvatarPath: String?, userAvatarPath: String?, showAvatars: Boolean,
    modifier: Modifier, hasOlderMessages: Boolean, onLoadOlder: () -> Unit,
    scheduleCards: @Composable (String) -> Unit,
    statusKey: Any?, statusContent: (@Composable () -> Unit)?
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val isCompactHeight = configuration.screenHeightDp < 480
    val useSideJumpRail = isCompactHeight && configuration.screenWidthDp >= 480
    val displayMessages = remember(messages) { groupChatMessages(messages) }
    val history = LocalHistoryMarkdown.current
    val entries by rememberUpdatedState(displayMessages)
    LaunchedEffect(listState, history, hasOlderMessages) {
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { first ->
            history?.prefetch(entries, first - if (hasOlderMessages) 1 else 0)
        }
    }
    var followLatest by remember { mutableStateOf(true) }
    val viewportTracker = remember { ViewportHeightTracker() }
    var readingViewportHeight by remember { mutableIntStateOf(0) }
    val currentImeBottom by rememberUpdatedState(WindowInsets.ime.getBottom(LocalDensity.current))
    val bottomAnchorIndex = displayMessages.size + (if (hasOlderMessages) 1 else 0) + (if (statusContent != null) 1 else 0)
    val currentBottomAnchorIndex by rememberUpdatedState(bottomAnchorIndex)
    val currentHasMessages by rememberUpdatedState(displayMessages.isNotEmpty())
    var loadingAnchor by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val latestUserId = messages.lastOrNull { it.role == MessageRole.User }?.id
    var previousUserId by remember { mutableStateOf(latestUserId) }
    var tailAtUserChange by remember { mutableStateOf(messages.lastOrNull()?.id) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && listState.canScrollBackward) {
                    followLatest = false
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { !listState.canScrollForward && !listState.isScrollInProgress }.collect { atBottom ->
            if (atBottom) followLatest = true
        }
    }
    LaunchedEffect(latestUserId) {
        if (latestUserId != previousUserId && latestUserId != null &&
            messages.indexOfFirst { it.id == latestUserId } > messages.indexOfFirst { it.id == tailAtUserChange }) {
            // Sending from history is a deliberate navigation, not incremental reply growth.
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (!followLatest || lastVisible < bottomAnchorIndex - 2) {
                listState.requestScrollToItem(bottomAnchorIndex)
            }
            followLatest = true
        }
        previousUserId = latestUserId
        tailAtUserChange = messages.lastOrNull()?.id
    }
    LaunchedEffect(messages.firstOrNull()?.id, hasOlderMessages) {
        loadingAnchor?.let { (id, offset) ->
            val index = displayMessages.indexOfFirst { it.stableKey == id }
            if (index >= 0) listState.requestScrollToItem(index + if (hasOlderMessages) 1 else 0, -offset)
            loadingAnchor = null
        }
    }
    LaunchedEffect(readingViewportHeight) {
        val newHeight = readingViewportHeight
        if (newHeight <= 0) return@LaunchedEffect
        val prevHeight = viewportTracker.previousReadingHeight
        val prevImeBottom = viewportTracker.previousImeBottom
        viewportTracker.previousReadingHeight = newHeight
        viewportTracker.previousImeBottom = currentImeBottom
        // When a soft keyboard shrinks a short viewport, snap past a top-clipped bubble if no full message remains visible.
        val visibleMessages = listState.layoutInfo.visibleItemsInfo
            .filter { item -> displayMessages.any { it.stableKey == item.key } }
            .map { VisibleMessageLayout(it.index, it.offset, it.size) }
        val snapIndex = resolveKeyboardShrinkSnapIndex(
            followLatest = followLatest,
            isScrollInProgress = listState.isScrollInProgress,
            previousHeight = prevHeight,
            newHeight = newHeight,
            previousImeBottom = prevImeBottom,
            currentImeBottom = currentImeBottom,
            visibleMessages = visibleMessages
        )
        if (snapIndex != null) {
            listState.requestScrollToItem(snapIndex, 0)
        }
    }
    LaunchedEffect(followLatest) {
        if (followLatest) listState.followMessageBottom()
    }
    val jumpLabel = stringResource(R.string.jump_to_latest)
    val jumpToLatestAction = {
        scope.launch {
            listState.animateScrollToItem(bottomAnchorIndex)
            followLatest = true
        }
        Unit
    }
    val showJumpButton = !followLatest && listState.canScrollForward
    val messageLazyColumn: @Composable (Modifier) -> Unit = { listModifier ->
        LazyColumn(
            state = listState,
            modifier = listModifier
                .layout { measurable, constraints ->
                    val maxHeight = constraints.maxHeight
                    val previousMaxHeight = viewportTracker.lastMaxHeight
                    if (maxHeight != Constraints.Infinity && maxHeight > 0) {
                        viewportTracker.lastMaxHeight = maxHeight
                        if (followLatest && currentHasMessages && !listState.isScrollInProgress && maxHeight != previousMaxHeight) {
                            listState.requestScrollToItem(currentBottomAnchorIndex)
                        }
                    }
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(0, 0)
                    }
                }
                .onSizeChanged { size ->
                    if (!followLatest) {
                        if (size.height != readingViewportHeight) readingViewportHeight = size.height
                    } else {
                        viewportTracker.previousReadingHeight = size.height
                        viewportTracker.previousImeBottom = currentImeBottom
                    }
                }
                .nestedScroll(connection)
                .testTag("chat-message-list"),
            contentPadding = PaddingValues(
                top = if (isCompactHeight) 4.dp else 28.dp,
                bottom = if (isCompactHeight) 4.dp else 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 26.dp)
        ) {
            if (hasOlderMessages) item(key = "load-older-messages") {
                val interactionSource = remember { MutableInteractionSource() }
                CompositionLocalProvider(LocalRippleConfiguration provides null) {
                    TextButton(
                        onClick = {
                            followLatest = false
                            val anchor = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                displayMessages.any { it.stableKey == item.key }
                            }
                            loadingAnchor = anchor?.let { it.key.toString() to it.offset }
                            onLoadOlder()
                        },
                        enabled = loadingAnchor == null,
                        modifier = Modifier.fillMaxWidth().testTag("load-older-messages"),
                        interactionSource = interactionSource
                    ) {
                        Text(
                            stringResource(R.string.load_older_messages),
                            modifier = Modifier.pressFade(interactionSource)
                        )
                    }
                }
            }
            items(displayMessages, key = { it.stableKey }) { entry ->
                // A provider may deliver its first text and completion in the same frame.
                // Keep this across the waiting -> answer transition, never replay history.
                var sawStream by remember { mutableStateOf(entry.isTurnStreaming) }
                if (entry.isTurnStreaming && !sawStream) SideEffect { sawStream = true }
                when {
                    entry.timelineBlocks.isNotEmpty() -> AssistantTimelineBubble(
                        entry = entry,
                        assistantAvatarPath = assistantAvatarPath,
                        showAvatars = showAvatars,
                        animateTail = (sawStream || entry.isTurnStreaming) &&
                            (entry.isTurnStreaming || entry.message.status == MessageStatus.Complete)
                    )
                    entry.activity.isNotEmpty() -> ReplyActivity(entry)
                    else -> MessageBubble(entry.message, assistantAvatarPath, userAvatarPath, showAvatars, entry.reasoning)
                }
                if (entry.message.role == MessageRole.Assistant && entry.message.status == MessageStatus.Complete) {
                    entry.message.executionContext?.let { scheduleCards(it) }
                }
            }
            if (statusContent != null) item(key = "task-status") { statusContent() }
            item(key = BottomMessageAnchorKey) { Spacer(Modifier.height(1.dp)) }
        }
    }
    if (useSideJumpRail) {
        Row(modifier.fillMaxWidth()) {
            messageLazyColumn(Modifier.weight(1f).fillMaxHeight())
            if (showJumpButton) {
                FilledTonalIconButton(
                    onClick = jumpToLatestAction,
                    modifier = Modifier.align(Alignment.Bottom).padding(start = 8.dp, bottom = 4.dp)
                        .size(48.dp).semantics { contentDescription = jumpLabel }.testTag("jump-to-latest")
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                }
            }
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            messageLazyColumn(Modifier.weight(1f).fillMaxWidth())
            if (showJumpButton) {
                FilledTonalButton(
                    onClick = jumpToLatestAction,
                    modifier = Modifier.align(Alignment.End).padding(end = 8.dp).testTag("jump-to-latest")
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(jumpLabel)
                }
            }
        }
    }
}

@Composable
private fun ReplyActivity(entry: DisplayChatMessage) {
    var expanded by remember(entry.message.id) { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "replyActivityChevron"
    )
    Column {
        entry.reasoning?.let { ReasoningBubble(it, com.flowchat.app.presentation.common.FlowLayout.ContentWidth -
            com.flowchat.app.presentation.common.FlowLayout.Gutter * 2) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(interactionSource = interactionSource, indication = null) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.reply_activity), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Default.KeyboardArrowDown,
                stringResource(if (expanded) R.string.thinking_collapse else R.string.thinking_expand),
                Modifier.size(16.dp).pressFade(interactionSource).rotate(chevronRotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(240, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
        ) {
            Column {
                entry.activity.forEach { message ->
                    if (message.role == MessageRole.Tool) ToolCallBubble(message)
                    else if (message.content.isNotBlank()) Text(message.content,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
    }
}
