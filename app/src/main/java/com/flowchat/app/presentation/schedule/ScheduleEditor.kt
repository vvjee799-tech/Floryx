@file:OptIn(ExperimentalMaterial3Api::class)

package com.flowchat.app.presentation.schedule

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flowchat.app.R
import com.flowchat.app.domain.assistant.AssistantModelSelection
import com.flowchat.app.domain.provider.conversationModelNames
import com.flowchat.app.domain.schedule.*
import com.flowchat.app.domain.validation.ProviderConfigValidator
import com.flowchat.app.presentation.chat.ChatViewModel
import com.flowchat.app.presentation.chat.ProviderModelOptions
import com.flowchat.app.presentation.common.FlowSheetHeader
import com.flowchat.app.presentation.common.FlowToggleRow
import com.flowchat.app.presentation.common.flowFieldColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

@Composable
internal fun ScheduleEditor(
    chat: ChatViewModel, original: Schedule?, input: String, selected: LocalDate, exact: Boolean,
    onExact: () -> Unit, onDismiss: () -> Unit, onOpenModels: () -> Unit, onSave: (Schedule) -> Unit
) {
    val state by chat.uiState.collectAsStateWithLifecycle()
    val catalogs by chat.providerModelOptions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val parsed = remember { ScheduleParser.parse(input, selected, LocalDateTime.now()) }
    val current = state.currentConversation?.let(AssistantModelSelection::from)
    val preferred = original?.model ?: current ?: state.appSettings.assistantModelSelection
    val choices = state.providers.filter { it.isEnabled && ProviderConfigValidator.validate(it).isEmpty() }.flatMap { provider ->
        val models = (catalogs[provider.id] as? ProviderModelOptions.Ready)?.names.orEmpty() + provider.defaultModel
        provider.conversationModelNames(models, preferred?.takeIf { it.providerId == provider.id }?.modelName)
            .map { model ->
                val selection = preferred?.takeIf { it.providerId == provider.id && it.modelName == model }
                    ?: AssistantModelSelection(provider.id, model)
                selection to "${provider.displayName} · $model"
            }
    }
    val initial = preferred?.takeIf { model -> choices.any { it.first == model } } ?: if (original == null) choices.firstOrNull()?.first else null
    val id = rememberSaveable { original?.id ?: UUID.randomUUID().toString() }
    var providerId by rememberSaveable { mutableStateOf(initial?.providerId) }
    var modelName by rememberSaveable { mutableStateOf(initial?.modelName) }
    val model = choices.find { it.first.providerId == providerId && it.first.modelName == modelName }
    var title by rememberSaveable { mutableStateOf(original?.title ?: parsed.instruction.take(22)) }
    var prompt by rememberSaveable { mutableStateOf(original?.instruction ?: parsed.instruction) }
    var start by rememberSaveable { mutableLongStateOf(original?.startDay ?: parsed.date.toEpochDay()) }
    var precision by rememberSaveable { mutableIntStateOf(original?.subMinuteMillis ?: parsed.subMinuteMillis) }
    var minute by rememberSaveable { mutableIntStateOf(original?.minute ?: parsed.minute ?: -1) }
    var days by rememberSaveable { mutableIntStateOf(original?.days ?: parsed.days) }
    var custom by rememberSaveable { mutableStateOf(days !in listOf(0, Daily, Weekdays, Weekends)) }
    var notify by rememberSaveable { mutableStateOf(original?.notify ?: true) }
    var enabled by rememberSaveable { mutableStateOf(original == null || original.enabled ||
        original.days == 0 && original.at(original.startDay) <= System.currentTimeMillis()) }
    var choosing by remember { mutableStateOf(false) }
    val day = LocalDate.ofEpochDay(start)
    val name = title.trim().ifBlank { prompt.trim().take(22) }
    val candidate = if (minute >= 0 && model != null && prompt.isNotBlank() && (!custom || days != 0))
        Schedule(name, prompt.trim(), model.first, start, minute, days, notify, id, enabled, subMinuteMillis = precision) else null
    val next = candidate?.editedFrom(original, System.currentTimeMillis())?.nextAt()
    val confirmation = original == null && input.isNotBlank()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface, dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowSheetHeader(stringResource(when {
                original != null -> R.string.schedule_edit
                confirmation -> R.string.schedule_confirm
                else -> R.string.schedule_create
            }), onDismiss)
            if (confirmation) {
                Text(input, Modifier.align(Alignment.End).clip(RoundedCornerShape(18.dp))
                    .background(colors.primaryContainer).padding(12.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.schedule_check), style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedTextField(title, { title = it.take(60) }, Modifier.fillMaxWidth().testTag("schedule-name"),
                label = { Text(stringResource(R.string.schedule_name)) }, singleLine = true, colors = flowFieldColors())
            OutlinedTextField(prompt, { prompt = it.take(4000) }, Modifier.fillMaxWidth().testTag("schedule-prompt"),
                label = { Text(stringResource(R.string.schedule_prompt)) }, minLines = 2, maxLines = 5, colors = flowFieldColors())
            Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceContainerLowest) {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Setting(stringResource(R.string.schedule_date), day.toString()) {
                        DatePickerDialog(context, { _, year, month, date ->
                            start = LocalDate.of(year, month + 1, date).toEpochDay()
                        }, day.year, day.monthValue - 1, day.dayOfMonth).show()
                    }
                    Setting(stringResource(R.string.schedule_time), if (minute < 0) stringResource(R.string.schedule_pick) else clock(minute, precision)) {
                        TimePickerDialog(context, { _, hour, m -> minute = hour * 60 + m; precision = 0 },
                            if (minute < 0) 8 else minute / 60, if (minute < 0) 0 else minute % 60, true).show()
                    }
                    Box {
                        Setting(stringResource(R.string.model), model?.second ?: stringResource(R.string.schedule_missing)) {
                            chat.loadModelOptions()
                            choosing = true
                        }
                        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false },
                            modifier = Modifier.heightIn(max = 330.dp)) {
                            choices.forEach { (choice, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    providerId = choice.providerId
                                    modelName = choice.modelName
                                    choosing = false
                                })
                            }
                            DropdownMenuItem(text = { Text(stringResource(R.string.schedule_model_settings)) },
                                onClick = { choosing = false; onOpenModels() })
                        }
                    }
                }
            }
            Text(stringResource(R.string.schedule_repeat), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, Daily, Weekdays, Weekends).forEach { mask ->
                    FilterChip(selected = !custom && days == mask, onClick = { days = mask; custom = false },
                        label = { Text(frequency(mask)) })
                }
                FilterChip(selected = custom, onClick = { if (!custom) days = 1 shl (day.dayOfWeek.value - 1); custom = true },
                    label = { Text(stringResource(R.string.schedule_custom)) })
            }
            if (custom) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(7) { i ->
                    val bit = 1 shl i
                    val active = days and bit != 0
                    Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (active) colors.tertiaryContainer else colors.surfaceContainer)
                        .clickable { days = days xor bit }, contentAlignment = Alignment.Center) {
                        Text(DayOfWeek.of(i + 1).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            color = if (active) colors.tertiary else colors.onSurfaceVariant)
                    }
                }
            }
            if (original != null) FlowToggleRow(stringResource(R.string.schedule_enabled), null, enabled, { enabled = it })
            FlowToggleRow(stringResource(R.string.schedule_notify), null, notify, { notify = it })
            if (!exact) TextButton(onClick = onExact) { Text(stringResource(R.string.schedule_permissions)) }
            Text(stringResource(R.string.schedule_explain), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (enabled && next != null) Text(stringResource(R.string.schedule_next_time, stamp(next)), color = colors.tertiary)
            else if (enabled) Text(stringResource(R.string.schedule_invalid), color = colors.error, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { candidate?.let(onSave) }, enabled = candidate != null && (!enabled || next != null),
                    modifier = Modifier.weight(1f).testTag("schedule-save")) {
                    Text(stringResource(if (original == null) R.string.schedule_save else R.string.save))
                }
            }
        }
    }
}

@Composable
private fun Setting(label: String, value: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = action),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End)
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(17.dp))
    }
}
