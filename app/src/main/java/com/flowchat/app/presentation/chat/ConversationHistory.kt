package com.flowchat.app.presentation.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.flowchat.app.R
import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.presentation.common.FlowIconButton
import com.flowchat.app.presentation.common.roundedPress
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationHistory(
    conversations: List<Conversation>, currentId: String?,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit, onPin: (String, Boolean) -> Unit,
    onArchive: (String, Boolean) -> Unit, onExport: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit, modifier: Modifier = Modifier,
    scrollHeaderAndFooter: Boolean = false,
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
    searchQuery: String = "",
    overlayFooter: Boolean = false,
    runningIds: Set<String> = emptySet(),
    titleReveals: Map<String, TitleReveal> = emptyMap(),
    drawerOpen: Boolean = true,
    onTitleRevealed: (String) -> Unit = {}
) {
    var archived by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Conversation?>(null) }
    var sheetTarget by remember { mutableStateOf<Conversation?>(null) }
    val normalizedQuery = searchQuery.trim()
    var openRow by remember(drawerOpen, archived, normalizedQuery, currentId) { mutableStateOf<String?>(null) }
    BackHandler(enabled = drawerOpen && openRow != null) { openRow = null }
    val defaultTitle = stringResource(R.string.default_conversation_title)
    val visible = remember(conversations, archived, normalizedQuery, defaultTitle) {
        conversations.filter { it.isArchived == archived }
            .filter { normalizedQuery.isBlank() || it.title.ifBlank { defaultTitle }.contains(normalizedQuery, ignoreCase = true) }
            .sortedWith(compareByDescending<Conversation> { it.isPinned }.thenByDescending { it.updatedAt }.thenBy { it.id })
    }
    val toggleArchiveDescription = stringResource(if (archived) R.string.active_conversations else R.string.archived_conversations)
    val historyHeader: @Composable () -> Unit = {
        header()
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(if (archived) R.string.archived_conversations else R.string.recent_conversations),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            FlowIconButton(
                onClick = { archived = !archived },
                modifier = Modifier.size(36.dp).testTag("history-toggle-archive").semantics {
                    selected = archived
                    contentDescription = toggleArchiveDescription
                }
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(if (archived) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        contentDescription = null,
                        tint = if (archived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (visible.isEmpty()) Text(
            stringResource(if (normalizedQuery.isNotBlank()) R.string.no_matching_conversations else R.string.no_conversations_here),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)
        )
    }
    Column(modifier.fillMaxWidth()) {
        if (!scrollHeaderAndFooter) historyHeader()
        val listContentPadding = if (overlayFooter && !scrollHeaderAndFooter) {
            PaddingValues(top = 4.dp, bottom = 88.dp)
        } else {
            PaddingValues(vertical = 4.dp)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val listState = rememberLazyListState()
            LaunchedEffect(listState.isScrollInProgress, visible) {
                val id = openRow ?: return@LaunchedEffect
                if (listState.isScrollInProgress || visible.none { it.id == id }) openRow = null
            }
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = listContentPadding) {
                if (scrollHeaderAndFooter) item(key = "drawer-header") { Column { historyHeader() } }
                items(visible, key = { it.id }) { conversation ->
                    val reveal = titleReveals[conversation.id]?.takeIf { it.title == conversation.title }
                    val inView by remember(listState, conversation.id) {
                        derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key == conversation.id } }
                    }
                    SwipeForDelete(
                        id = conversation.id,
                        enabled = drawerOpen,
                        expanded = openRow == conversation.id,
                        onExpand = { openRow = if (it) conversation.id else null },
                        onDelete = { openRow = null; onDelete(conversation) }
                    ) {
                        HistoryRow(
                            conversation = conversation,
                            reveal = reveal,
                            playReveal = reveal != null && drawerOpen && inView,
                            onRevealed = { onTitleRevealed(conversation.id) },
                            active = conversation.id == currentId,
                            running = conversation.id in runningIds,
                            onSelect = {
                                val closeOnly = openRow == conversation.id
                                openRow = null
                                if (!closeOnly) onSelect(conversation.id)
                            },
                            onOpenActions = { openRow = null; sheetTarget = conversation }
                        )
                    }
                }
                if (scrollHeaderAndFooter) item(key = "drawer-footer") { Column { footer() } }
            }
            if (!scrollHeaderAndFooter && overlayFooter) {
                val bg = MaterialTheme.colorScheme.background
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.34f to bg, 1f to bg))
                        .padding(top = 24.dp)
                ) {
                    footer()
                }
            }
        }
        if (!scrollHeaderAndFooter && !overlayFooter) footer()
    }
    sheetTarget?.let { conversation ->
        ConversationActionsSheet(
            conversation = conversation,
            onDismiss = { sheetTarget = null },
            onRename = { sheetTarget = null; renaming = conversation },
            onPin = { sheetTarget = null; onPin(conversation.id, !conversation.isPinned) },
            onArchive = { sheetTarget = null; onArchive(conversation.id, !conversation.isArchived) },
            onExport = { sheetTarget = null; onExport(conversation) },
            onDelete = { sheetTarget = null; onDelete(conversation) }
        )
    }
    renaming?.let { conversation ->
        var title by remember(conversation.id) { mutableStateOf(conversation.title) }
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text(stringResource(R.string.rename_conversation)) },
            text = { OutlinedTextField(title, { title = it.take(160) }, singleLine = true,
                label = { Text(stringResource(R.string.conversation_title)) }, modifier = Modifier.testTag("history-rename-field")) },
            confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = {
                onRename(conversation.id, title.trim()); renaming = null
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun SwipeForDelete(
    id: String,
    enabled: Boolean,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val width = with(LocalDensity.current) { 52.dp.toPx() }
    val expand by rememberUpdatedState(onExpand)
    var drag by remember { mutableStateOf<Float?>(null) }
    val offset by animateFloatAsState(
        targetValue = drag ?: if (expanded) width else 0f,
        animationSpec = if (drag != null) snap() else tween(160),
        label = "historyDelete"
    )
    Box(
        Modifier.padding(horizontal = 12.dp, vertical = 1.dp).clipToBounds()
            .pointerInput(enabled, expanded, width) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var x = offset
                    // Leave leftward swipes on closed rows to the navigation drawer.
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, delta ->
                        if (expanded || delta > 0f) {
                            change.consume()
                            x = (x + delta).coerceIn(0f, width)
                        }
                    } ?: return@awaitEachGesture
                    if (!expanded) expand(false)
                    drag = x
                    try {
                        val released = horizontalDrag(start.id) { change ->
                            x = (x + change.positionChange().x).coerceIn(0f, width)
                            drag = x
                            change.consume()
                        }
                        if (released) expand(x >= width / 2)
                    } finally {
                        drag = null
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        if (expanded || offset > 0f) {
            FlowIconButton(
                onClick = onDelete,
                enabled = expanded && drag == null,
                modifier = Modifier.absoluteOffset { IntOffset((offset - width).roundToInt(), 0) }
                    .size(44.dp).testTag("history-delete-$id")
            ) {
                Box(
                    Modifier.size(40.dp).background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete),
                        Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
        Box(Modifier.absoluteOffset { IntOffset(offset.roundToInt(), 0) }) { content() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    conversation: Conversation,
    reveal: TitleReveal?,
    playReveal: Boolean,
    onRevealed: () -> Unit,
    active: Boolean,
    running: Boolean,
    onSelect: () -> Unit,
    onOpenActions: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .testTag("history-row-${conversation.id}")
            .semantics { selected = active }
            .background(if (active) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent, shape)
            .roundedPress(interactionSource, shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onSelect,
                onLongClick = onOpenActions,
                onLongClickLabel = stringResource(R.string.conversation_actions)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HistoryTitle(
            title = conversation.displayTitle(),
            reveal = reveal,
            play = playReveal,
            onRevealed = onRevealed,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
            ),
            modifier = Modifier.weight(1f)
        )
        if (running) {
            Spacer(Modifier.width(8.dp))
            val label = stringResource(R.string.terminal_running)
            com.flowchat.app.presentation.common.BloomSpinnerFlower(Modifier.semantics { contentDescription = label })
        }
        if (conversation.isPinned) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Outlined.PushPin,
                contentDescription = stringResource(R.string.pinned_conversation),
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationActionsSheet(
    conversation: Conversation,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                conversation.displayTitle(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            SheetActionRow(Icons.Outlined.Edit, stringResource(R.string.rename_conversation), onClick = onRename)
            SheetActionRow(
                Icons.Outlined.PushPin,
                stringResource(if (conversation.isPinned) R.string.unpin_conversation else R.string.pin_conversation),
                onClick = onPin
            )
            SheetActionRow(
                if (conversation.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                stringResource(if (conversation.isArchived) R.string.restore_conversation else R.string.archive_conversation),
                onClick = onArchive
            )
            SheetActionRow(Icons.Outlined.FileDownload, stringResource(R.string.export_conversation), onClick = onExport)
            SheetActionRow(
                Icons.Outlined.DeleteOutline,
                stringResource(R.string.delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    val iconTint = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurfaceVariant
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .roundedPress(interactionSource, RoundedCornerShape(12.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}
