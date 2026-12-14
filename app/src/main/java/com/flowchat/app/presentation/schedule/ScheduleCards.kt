package com.flowchat.app.presentation.schedule

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flowchat.app.R
import com.flowchat.app.data.schedule.label
import com.flowchat.app.domain.schedule.ScheduleTools
import com.flowchat.app.presentation.chat.ChatViewModel
import com.flowchat.app.presentation.common.ScheduleIcon
import kotlinx.coroutines.launch

@Composable
internal fun ScheduleCards(evidence: String, vm: ScheduleViewModel, chat: ChatViewModel,
    open: (id: String, action: String) -> Unit) {
    val ids = remember(evidence) { ScheduleTools.ids(evidence) }
    if (ids.isEmpty()) return
    val book by vm.book.collectAsStateWithLifecycle()
    val unavailable by vm.unavailable.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    ids.forEach { id ->
        val plan = book.plans.find { it.id == id }
        val run = book.runs.firstOrNull { it.planId == id }
        if (plan == null) {
            Text(stringResource(R.string.schedule_removed), Modifier.padding(12.dp),
                color = colors.onSurfaceVariant, style = type.bodySmall)
            return@forEach
        }
        Surface(onClick = { open(id, "view") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            color = colors.surfaceContainerLow, shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.padding(start = 16.dp, top = 15.dp, end = 16.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(ScheduleIcon, stringResource(R.string.schedule_title), Modifier.size(21.dp), colors.primary)
                    Spacer(Modifier.width(9.dp))
                    Text(plan.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val status = plan.nextAt()?.let { stamp(it) } ?: stringResource(
                    if (plan.days == 0 && plan.at(plan.startDay) <= System.currentTimeMillis()) R.string.schedule_ended
                    else R.string.schedule_paused)
                Text(frequency(plan.days) + " · " + status, Modifier.padding(top = 8.dp),
                    style = type.bodyMedium, color = if (plan.enabled) colors.tertiary else colors.onSurfaceVariant)
                if (plan.title != plan.instruction) Text(plan.instruction, Modifier.padding(top = 6.dp),
                    style = type.bodyMedium, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (unavailable) Text(stringResource(R.string.schedule_error), color = colors.error, style = type.bodySmall)
                if (run != null) Text(stringResource(run.status.label()), Modifier.padding(top = 6.dp),
                    color = colors.onSurfaceVariant, style = type.bodySmall)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    run?.owner?.let { owner ->
                        TextButton(onClick = { scope.launch {
                            if (!chat.openAnswerConversation(owner))
                                Toast.makeText(context, R.string.schedule_gone, Toast.LENGTH_SHORT).show()
                        } }) { Text(stringResource(R.string.schedule_open)) }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { open(id, "edit") }) { Text(stringResource(R.string.edit)) }
                    if (plan.enabled) TextButton(onClick = { open(id, "delete") }) {
                        Text(stringResource(R.string.schedule_cancel_task), color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
