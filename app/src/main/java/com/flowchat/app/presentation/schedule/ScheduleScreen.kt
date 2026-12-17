@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowchat.app.presentation.schedule

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flowchat.app.R
import com.flowchat.app.data.schedule.label
import com.flowchat.app.domain.schedule.*
import com.flowchat.app.presentation.chat.ChatViewModel
import com.flowchat.app.presentation.common.FlowSheetHeader
import com.flowchat.app.presentation.common.FlowToggleRow
import com.flowchat.app.presentation.common.GuidedFeature
import com.flowchat.app.presentation.common.GuidedPermissionAction
import com.flowchat.app.presentation.common.PermissionGuideDialog
import com.flowchat.app.presentation.common.PermissionGuideSnapshot
import com.flowchat.app.presentation.common.PermissionSettingsNavigator
import com.flowchat.app.presentation.common.buildPermissionGuideState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface PendingScheduleAction {
    val targetPlan: Schedule

    data class TogglePlan(val plan: Schedule) : PendingScheduleAction {
        override val targetPlan: Schedule = plan.copy(enabled = true)
    }

    data class SavePlan(val original: Schedule?, val plan: Schedule) : PendingScheduleAction {
        override val targetPlan: Schedule = plan
    }
}

private enum class Page(val title: Int) {
    Week(R.string.schedule_title), List(R.string.schedule_all), History(R.string.schedule_history)
}

internal fun clock(minute: Int, precision: Int = 0) = "%02d:%02d".format(Locale.ROOT, minute / 60, minute % 60) +
    if (precision < 1000) "" else ":%02d".format(Locale.ROOT, precision / 1000)

@Composable
internal fun frequency(days: Int): String = when (days) {
    0 -> stringResource(R.string.schedule_once)
    Daily -> stringResource(R.string.schedule_daily)
    Weekdays -> stringResource(R.string.schedule_workdays)
    Weekends -> stringResource(R.string.schedule_weekends)
    else -> stringResource(R.string.schedule_weekly) + " " + (0..6).filter { days and (1 shl it) != 0 }
        .joinToString(" ") { java.time.DayOfWeek.of(it + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

@Composable
fun ScheduleScreen(
    vm: ScheduleViewModel, chat: ChatViewModel, history: Boolean,
    onBack: () -> Unit, onOpenModels: () -> Unit, onOpenChat: () -> Unit,
    initialPlan: String? = null, initialAction: String? = null
) {
    val book by vm.book.collectAsStateWithLifecycle()
    val exact by vm.exact.collectAsStateWithLifecycle()
    val error by vm.unavailable.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var selected by rememberSaveable { mutableLongStateOf(now.toLocalDate().toEpochDay()) }
    var page by rememberSaveable { mutableStateOf(if (history) Page.History else Page.Week) }
    var input by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmRun by remember { mutableStateOf<Schedule?>(null) }
    var confirmDelete by remember { mutableStateOf<Schedule?>(null) }
    var notifications by remember { mutableStateOf(false) }
    var pendingSchedule by remember { mutableStateOf<PendingScheduleAction?>(null) }
    var scheduleGuideSession by rememberSaveable { mutableIntStateOf(0) }
    var completedScheduleSession by remember { mutableIntStateOf(-1) }
    var scheduleGuideError by remember { mutableStateOf(false) }
    var notificationRequestStartedAt by remember { mutableLongStateOf(0L) }
    val host = remember { SnackbarHostState() }
    fun message(id: Int) = Toast.makeText(context, id, Toast.LENGTH_SHORT).show()
    fun openExactSettings(): Boolean =
        PermissionSettingsNavigator.openExactAlarmSettings(context).also { launched ->
            if (!launched) message(R.string.schedule_exact_error)
        }
    fun openNotificationSettings(): Boolean =
        PermissionSettingsNavigator.openNotificationSettings(context).also { launched ->
            if (!launched) message(R.string.schedule_exact_error)
        }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!notifications && SystemClock.elapsedRealtime() - notificationRequestStartedAt < 350L) {
            val opened = PermissionSettingsNavigator.openNotificationSettings(context)
            if (pendingSchedule != null) scheduleGuideError = !opened
            else if (!opened) message(R.string.schedule_exact_error)
        }
    }
    LifecycleResumeEffect(Unit) {
        now = LocalDateTime.now()
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
        vm.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            val previous = now.toLocalDate()
            now = LocalDateTime.now()
            if (selected == previous.toEpochDay()) selected = now.toLocalDate().toEpochDay()
        }
    }
    LaunchedEffect(vm) { vm.messages.collect { message(it) } }
    fun back() {
        if (page == Page.Week || history && page == Page.History) onBack() else page = Page.Week
    }
    fun edit(plan: Schedule? = null) {
        focus.clearFocus()
        detailId = null
        editingId = plan?.id
        editing = true
    }
    fun open(run: ScheduleRun) {
        val owner = run.owner
        if (owner != null) scope.launch {
            if (chat.openAnswerConversation(owner)) onOpenChat() else message(R.string.schedule_gone)
        } else detailId = run.planId
    }
    fun skip(plan: Schedule) {
        detailId = null
        vm.skip(plan)
    }
    fun executePendingSchedule(action: PendingScheduleAction) {
        when (action) {
            is PendingScheduleAction.TogglePlan ->
                vm.save(action.plan, action.plan.copy(enabled = true)) {}
            is PendingScheduleAction.SavePlan -> vm.save(action.original, action.plan) { saved ->
                if (editingId == null) input = ""
                editing = false
                saved.nextDay?.let { selected = it; page = Page.Week }
            }
        }
    }
    fun requestEnableOrSave(action: PendingScheduleAction) {
        val plan = action.targetPlan
        if (!plan.enabled) {
            executePendingSchedule(action)
            return
        }
        val currentExact = exact
        val currentNotifications = NotificationManagerCompat.from(context).areNotificationsEnabled().also {
            notifications = it
        }
        val guide = buildPermissionGuideState(
            feature = GuidedFeature.Schedule,
            snapshot = PermissionGuideSnapshot(
                exactAlarmGranted = currentExact,
                notificationsGranted = currentNotifications,
                sdkInt = Build.VERSION.SDK_INT
            ),
            scheduleRequiresNotify = plan.notify
        )
        if (!guide.shouldPrompt) {
            executePendingSchedule(action)
        } else {
            scheduleGuideSession += 1
            scheduleGuideError = false
            pendingSchedule = action
        }
    }
    val scheduleGuideState = pendingSchedule?.let { action ->
        buildPermissionGuideState(
            feature = GuidedFeature.Schedule,
            snapshot = PermissionGuideSnapshot(
                exactAlarmGranted = exact,
                notificationsGranted = notifications,
                sdkInt = Build.VERSION.SDK_INT
            ),
            scheduleRequiresNotify = action.targetPlan.notify
        )
    }
    LaunchedEffect(pendingSchedule, scheduleGuideSession, scheduleGuideState?.allItemsGranted) {
        val action = pendingSchedule ?: return@LaunchedEffect
        if (scheduleGuideState?.allItemsGranted == true && completedScheduleSession != scheduleGuideSession) {
            completedScheduleSession = scheduleGuideSession
            pendingSchedule = null
            scheduleGuideError = false
            executePendingSchedule(action)
        }
    }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialPlan, book.plans) {
        val plan = book.plans.find { it.id == initialPlan } ?: return@LaunchedEffect
        if (opened) return@LaunchedEffect
        opened = true
        selected = plan.nextDay ?: plan.startDay
        when (initialAction) {
            "edit" -> edit(plan)
            "delete" -> confirmDelete = plan
            else -> detailId = plan.id
        }
    }
    val lastSkip = book.runs.firstOrNull()?.takeIf { it.status == RunStatus.Skipped }
    var initialSkip by rememberSaveable { mutableStateOf(lastSkip?.id) }
    LaunchedEffect(lastSkip?.id) {
        if (lastSkip != null && initialSkip != lastSkip.id) {
            initialSkip = lastSkip.id
            if (host.showSnackbar(context.getString(R.string.schedule_skipped),
                    context.getString(R.string.schedule_undo), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed)
                vm.undoSkip(lastSkip.id)
        }
    }
    BackHandler { back() }
    val date = LocalDate.ofEpochDay(selected)
    val today = now.toLocalDate()
    val colors = MaterialTheme.colorScheme
    Scaffold(modifier = Modifier.imePadding(), snackbarHost = { SnackbarHost(host) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(page.title), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton(onClick = ::back) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                } },
                actions = {
                    if (page != Page.History) IconButton(onClick = { page = Page.History }) {
                        Icon(Icons.Outlined.History, stringResource(R.string.schedule_history))
                    }
                }
            )
        },
        bottomBar = {
            if (page != Page.History) Row(Modifier.navigationBarsPadding().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it.take(2000) }, Modifier.weight(1f).testTag("schedule-input"),
                    placeholder = { Text(stringResource(R.string.schedule_ask), style = MaterialTheme.typography.bodyMedium) },
                    shape = RoundedCornerShape(26.dp), maxLines = 4,
                    trailingIcon = {
                        IconButton(onClick = { edit() }, modifier = Modifier.testTag("schedule-draft")
                            .background(colors.tertiary, CircleShape)) {
                            Icon(if (input.isBlank()) Icons.Outlined.Add else Icons.Outlined.ArrowUpward,
                                stringResource(if (input.isBlank()) R.string.schedule_create else R.string.schedule_confirm),
                                tint = colors.onTertiary)
                        }
                    })
            }
        }
    ) { padding ->
        key(page) {
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                if (error) item { TextButton(onClick = { vm.refresh() }) {
                    Text(stringResource(R.string.schedule_error), color = colors.error)
                } }
                if (page == Page.Week) {
                    item {
                        WeekStrip(date, today, book) { selected = it.toEpochDay() }
                        HorizontalDivider(color = colors.outlineVariant)
                    }
                    val upcoming = book.plans.filter { it.planned(selected) }.sortedBy { it.minute }
                    val past = book.runs.filter {
                        !it.manual && Instant.ofEpochMilli(it.plannedAt).atZone(ZoneId.systemDefault()).toLocalDate() == date
                    }.sortedBy { it.plannedAt }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val count = upcoming.size + past.size
                            Text(pluralStringResource(R.plurals.schedule_count, count, if (date == today) stringResource(R.string.schedule_today)
                                else date.format(DateTimeFormatter.ofPattern("MM/dd")), count),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            TextButton(onClick = { page = Page.List }, modifier = Modifier.testTag("schedule-all")) {
                                Icon(Icons.AutoMirrored.Outlined.List, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(stringResource(R.string.schedule_all))
                            }
                        }
                    }
                    items(past, key = { it.id }) { run ->
                        val time = stamp(run.plannedAt).substringAfter(' ')
                        TimelineRow(time, false) {
                            RunRow(run, book.plans.find { it.id == run.planId }, false, { open(run) }) { confirmRun = it }
                        }
                    }
                    if (date == today) item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                            Text(clock(now.hour * 60 + now.minute), Modifier.width(58.dp), color = colors.primary,
                                style = MaterialTheme.typography.labelLarge)
                            Box(Modifier.size(7.dp).background(colors.primary, CircleShape))
                            HorizontalDivider(color = colors.primary.copy(alpha = .6f))
                        }
                    }
                    items(upcoming, key = { it.id }) { plan ->
                        val highlight = plan == upcoming.first() && plan.nextDay == selected
                        TimelineRow(clock(plan.minute), highlight) {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                                .background(if (highlight) colors.tertiaryContainer else Color.Transparent)
                                .clickable { detailId = plan.id }.padding(horizontal = 13.dp, vertical = 12.dp)) {
                                Text(plan.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text((if (highlight) stringResource(R.string.schedule_next) + " · " else "") + frequency(plan.days),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (highlight) colors.tertiary else colors.onSurfaceVariant)
                                if (highlight) {
                                    Spacer(Modifier.height(8.dp))
                                    HorizontalDivider(color = colors.tertiary.copy(alpha = .18f))
                                    Row {
                                        TextButton(onClick = { skip(plan) }) { Text(stringResource(R.string.schedule_skip), color = colors.tertiary) }
                                        TextButton(onClick = { edit(plan) }) { Text(stringResource(R.string.edit), color = colors.tertiary) }
                                    }
                                }
                            }
                        }
                    }
                    if (past.isEmpty() && upcoming.isEmpty()) item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.schedule_nothing), style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { input = context.getString(R.string.schedule_example); edit() }) {
                                Text(stringResource(R.string.schedule_try, stringResource(R.string.schedule_example)))
                            }
                        }
                    }
                } else if (page == Page.List) {
                    if (book.plans.isEmpty()) item { Text(stringResource(R.string.schedule_empty)) }
                    items(book.plans.sortedBy { it.nextAt() ?: Long.MAX_VALUE }, key = { it.id }) { plan ->
                        val ended = plan.days == 0 && plan.at(plan.startDay) <= System.currentTimeMillis()
                        Column(Modifier.clickable { detailId = plan.id }.padding(vertical = 6.dp)) {
                            FlowToggleRow(plan.title, (if (!plan.enabled) stringResource(
                                if (ended) R.string.schedule_ended else R.string.schedule_paused) + " · " else "") +
                                frequency(plan.days) + " · " + clock(plan.minute, plan.subMinuteMillis), plan.enabled, { enabled ->
                                if (ended && enabled) edit(plan)
                                else if (enabled) requestEnableOrSave(PendingScheduleAction.TogglePlan(plan))
                                else vm.save(plan, plan.copy(enabled = false)) {}
                            })
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                    }
                } else {
                    if (book.runs.isEmpty()) item { Text(stringResource(R.string.schedule_no_runs)) }
                    items(book.runs.sortedByDescending { it.startedAt }, key = { it.id }) { run ->
                        RunRow(run, book.plans.find { it.id == run.planId }, true, { open(run) }) { confirmRun = it }
                        HorizontalDivider(color = colors.outlineVariant)
                    }
                }
                if (page != Page.History) {
                    if (!exact && Build.VERSION.SDK_INT >= 31) item {
                        TextButton(onClick = { openExactSettings() }) {
                            Text(stringResource(R.string.schedule_permissions))
                        }
                    }
                    if (!notifications && book.plans.any { it.notify }) item {
                        TextButton(onClick = { openNotificationSettings() }) {
                            Text(stringResource(R.string.schedule_allow_notifications))
                        }
                    }
                }
            }
        }
    }
    book.plans.find { it.id == detailId }?.let { plan ->
        ModalBottomSheet(onDismissRequest = { detailId = null }, containerColor = colors.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
                FlowSheetHeader(plan.title, { detailId = null })
                Text(plan.instruction)
                Spacer(Modifier.height(14.dp))
                Text(frequency(plan.days) + " · " + clock(plan.minute, plan.subMinuteMillis) + " · " + plan.model.modelName,
                    style = MaterialTheme.typography.bodyMedium)
                plan.nextAt()?.let { Text(stringResource(R.string.schedule_next_time, stamp(it)), color = colors.tertiary) }
                FlowToggleRow(stringResource(R.string.schedule_enabled), null, plan.enabled, {
                    if (it && plan.days == 0 && plan.at(plan.startDay) <= System.currentTimeMillis()) edit(plan)
                    else if (it) requestEnableOrSave(PendingScheduleAction.TogglePlan(plan))
                    else vm.save(plan, plan.copy(enabled = false)) {}
                })
                book.runs.filter { it.planId == plan.id }.maxByOrNull { it.startedAt }?.let { run ->
                    RunRow(run, plan, true, { open(run) }) { confirmRun = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { confirmDelete = plan }) { Text(stringResource(R.string.delete), color = colors.error) }
                    Spacer(Modifier.weight(1f))
                    if (plan.enabled) TextButton(onClick = { skip(plan) }) { Text(stringResource(R.string.schedule_skip)) }
                }
                Row(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { edit(plan) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.edit)) }
                    Button(onClick = { confirmRun = plan }, modifier = Modifier.weight(1f),
                        enabled = book.runs.none { it.planId == plan.id && it.status == RunStatus.Running }) {
                        Text(stringResource(R.string.schedule_run))
                    }
                }
            }
        }
    }
    if (editing) {
        val original = book.plans.find { it.id == editingId }
        if (editingId == null || original != null) ScheduleEditor(chat, original, input, date, exact,
            onExact = { if (Build.VERSION.SDK_INT >= 31) openExactSettings() },
            onDismiss = { editing = false }, onOpenModels = onOpenModels,
            onSave = { plan ->
                requestEnableOrSave(PendingScheduleAction.SavePlan(original, plan))
            })
    }
    if (scheduleGuideState != null) {
        PermissionGuideDialog(
            state = scheduleGuideState,
            launchError = scheduleGuideError,
            onAction = { item ->
                val launched = when (item.action) {
                    GuidedPermissionAction.OpenExactAlarmSettings ->
                        PermissionSettingsNavigator.openExactAlarmSettings(context)
                    GuidedPermissionAction.RequestOrOpenNotifications -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationRequestStartedAt = SystemClock.elapsedRealtime()
                            request.launch(Manifest.permission.POST_NOTIFICATIONS)
                            true
                        } else {
                            PermissionSettingsNavigator.openNotificationSettings(context)
                        }
                    }
                    GuidedPermissionAction.OpenOverlaySettings,
                    GuidedPermissionAction.OpenAccessibilitySettings,
                    GuidedPermissionAction.RequestShizukuOrRoot,
                    GuidedPermissionAction.OpenShizukuApp,
                    GuidedPermissionAction.None -> false
                }
                scheduleGuideError = !launched
            },
            onDismiss = {
                pendingSchedule = null
                scheduleGuideError = false
            }
        )
    }
    (confirmDelete ?: confirmRun)?.let { plan ->
        val deleting = confirmDelete != null
        val dismiss = { confirmDelete = null; confirmRun = null }
        AlertDialog(onDismissRequest = dismiss, title = { Text(plan.title) }, text = {
            Text(stringResource(if (deleting) R.string.schedule_delete_confirm else R.string.schedule_run_confirm) +
                if (deleting) "" else "\n\n" + plan.instruction)
        }, confirmButton = {
            TextButton(onClick = {
                dismiss()
                detailId = null
                if (deleting) vm.remove(plan) else { vm.run(plan); page = Page.History }
            }) { Text(stringResource(if (deleting) R.string.delete else R.string.schedule_run)) }
        }, dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun WeekStrip(date: LocalDate, today: LocalDate, book: ScheduleBook, select: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val monday = date.minusDays(date.dayOfWeek.value - 1L)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(date.format(DateTimeFormatter.ofPattern(if (Locale.getDefault().language == "zh") "yyyy年 M月" else "MMM yyyy")),
            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { select(today) }) { Text(stringResource(R.string.schedule_today)) }
        IconButton(onClick = { select(date.minusWeeks(1)) }) {
            Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.schedule_prev_week))
        }
        IconButton(onClick = { select(date.plusWeeks(1)) }) {
            Icon(Icons.Outlined.ChevronRight, stringResource(R.string.schedule_next_week))
        }
    }
    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(7) { index ->
            val day = monday.plusDays(index.toLong())
            val active = day == date
            val ink = when { active -> colors.onTertiary; day == today -> colors.primary; else -> colors.onSurface }
            val fill = when { active -> colors.tertiary; day == today -> colors.primaryContainer; else -> Color.Transparent }
            Column(Modifier.weight(1f).clip(CircleShape).background(fill).clickable { select(day) }
                .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    color = ink, style = MaterialTheme.typography.labelMedium)
                Text(day.dayOfMonth.toString(), color = ink, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                val planned = book.plans.any { it.planned(day.toEpochDay()) } ||
                    book.runs.any { !it.manual && Instant.ofEpochMilli(it.plannedAt).atZone(ZoneId.systemDefault()).toLocalDate() == day }
                Box(Modifier.size(4.dp).background(if (planned) ink else Color.Transparent, CircleShape))
            }
        }
    }
}

@Composable
private fun TimelineRow(time: String, highlight: Boolean, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.height(IntrinsicSize.Min)) {
        Text(time, Modifier.width(55.dp).padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium)
        Canvas(Modifier.width(13.dp).fillMaxHeight()) {
            drawLine(colors.outlineVariant, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.dp.toPx())
            val marker = Offset(size.width / 2, 24.dp.toPx())
            drawCircle(colors.tertiary, 5.dp.toPx(), marker)
            if (!highlight) drawCircle(colors.surface, 3.5.dp.toPx(), marker)
        }
        Box(Modifier.weight(1f).padding(start = 10.dp, bottom = 7.dp)) { content() }
    }
}

@Composable
private fun RunRow(run: ScheduleRun, plan: Schedule?, history: Boolean, open: () -> Unit, retry: (Schedule) -> Unit) {
    val color = MaterialTheme.colorScheme
    val failed = run.status in setOf(RunStatus.Failed, RunStatus.Missed, RunStatus.Interrupted, RunStatus.Blocked,
        RunStatus.ModelUnavailable, RunStatus.Review)
    Row(Modifier.fillMaxWidth().clickable(enabled = run.owner != null || plan != null, onClick = open)
        .padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(run.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (history) Text(stamp(run.plannedAt) + if (run.manual) " · " + stringResource(R.string.schedule_manual) else "",
                style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
            Text(stringResource(run.status.label()), style = MaterialTheme.typography.bodySmall,
                color = if (failed) color.error else color.tertiary)
        }
        if (failed && plan != null) IconButton(onClick = { retry(plan) }) {
            Icon(Icons.Outlined.Refresh, stringResource(R.string.schedule_retry))
        }
        if (run.owner != null) Icon(Icons.Outlined.ChevronRight, stringResource(R.string.schedule_open))
    }
}
