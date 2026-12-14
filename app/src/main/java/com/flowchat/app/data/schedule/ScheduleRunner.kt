package com.flowchat.app.data.schedule

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.flowchat.app.MainActivity
import com.flowchat.app.R
import com.flowchat.app.data.task.TaskRunJournal
import com.flowchat.app.domain.assistant.AssistantConfiguration
import com.flowchat.app.domain.assistant.AssistantTaskDestination
import com.flowchat.app.domain.chat.TaskGoalStatus
import com.flowchat.app.domain.chat.TaskRunMetadata
import com.flowchat.app.domain.repository.ChatRepository
import com.flowchat.app.domain.repository.ProviderRepository
import com.flowchat.app.domain.schedule.RunStatus
import com.flowchat.app.domain.schedule.Schedule
import com.flowchat.app.domain.schedule.ScheduleRun
import com.flowchat.app.locale.AppLocale
import com.flowchat.app.presentation.chat.ChatTaskRuntime
import com.flowchat.app.presentation.overlay.AnswerModeNavigation
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Singleton
class ScheduleRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: ScheduleStore,
    private val chats: ChatRepository,
    private val providers: ProviderRepository,
    private val journal: TaskRunJournal,
    private val runtime: ChatTaskRuntime
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Called on main. Return as soon as the chat runtime has taken ownership, not at model completion.
    suspend fun fire(manualId: String? = null) {
        val claimed = mutableListOf<Pair<Schedule, ScheduleRun>>()
        store.change { original ->
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            original.plans.fold(original) { book, plan ->
                if (manualId != null && plan.id != manualId) return@fold book
                val next = book.claim(plan.id, now, zone, manual = manualId != null)
                if (next !== book) claimed.add(plan to next.runs.first())
                next
            }
        }
        for ((plan, run) in claimed) {
            if (run.status != RunStatus.Running) {
                if (plan.notify) notifyResult(run)
                continue
            }
            try {
                dispatch(plan, run)
            } catch (e: Exception) {
                finish(plan, run.copy(status = RunStatus.Failed))
            }
        }
    }

    private suspend fun dispatch(plan: Schedule, run: ScheduleRun) {
        val selected = plan.model
        val provider = AssistantConfiguration.provider(selected, providers.getProvidersOnce())
        if (provider == null || provider.conversationModels?.contains(selected.modelName) == false) {
            finish(plan, run.copy(status = RunStatus.ModelUnavailable))
            return
        }
        val owner = chats.createConversation(provider.id, selected.modelName).id
        val linked = run.copy(owner = owner)
        var accepted = false
        try {
            chats.updateThinkingSettings(owner, selected.enableThinking, selected.thinkingEffort)
            store.change { it.record(linked) }
            accepted = runtime.sendFromAssistant(owner, plan.instruction,
                destination = AssistantTaskDestination(owner, selected, provider), titleHint = plan.title)
        } finally {
            if (!accepted) chats.deleteConversation(owner)
        }
        if (!accepted) {
            finish(plan, run.copy(status = RunStatus.Blocked))
            return
        }
        scope.launch {
            val attention = if (plan.notify) scope.launch {
                try {
                    runtime.observeFromAssistant(owner).first {
                        it.pendingDeviceActionConfirmation != null || it.usageAccessPermissionRequest != null ||
                            runtime.isWaitingForUserConfirmation(owner)
                    }
                    notifyResult(linked.copy(status = RunStatus.Waiting))
                } catch (_: Exception) {
                    // The run may have ended while the notification was being prepared.
                }
            } else null
            val status = try {
                runtime.activeConversations.first { owner !in it }
                val row = journal.latest(owner)
                val meta = TaskRunMetadata.decode(row?.metadataJson)
                when {
                    meta?.endedByUser == true || meta?.stopReason == "user_stopped" -> RunStatus.Stopped
                    runtime.isWaitingForUnlock(owner) -> RunStatus.Locked
                    meta?.pendingInput != null || row?.state in setOf("Paused", "WaitingForUser") -> RunStatus.Waiting
                    row?.state != "Completed" || meta?.stopReason != "Completed" -> RunStatus.Failed
                    meta.goalStatus == TaskGoalStatus.Failed -> RunStatus.Failed
                    meta.pendingEffects.isNotEmpty() || meta.toolCallCount > 0 &&
                        meta.goalStatus != TaskGoalStatus.Verified -> RunStatus.Review
                    else -> RunStatus.Completed
                }
            } catch (_: Exception) {
                RunStatus.Interrupted
            } finally {
                attention?.cancel()
            }
            finish(plan, linked.copy(status = status))
        }
    }

    private suspend fun finish(plan: Schedule, run: ScheduleRun) {
        try {
            store.change { it.record(run) }
            if (plan.notify) notifyResult(run)
        } catch (e: Exception) {
            Log.e("ScheduleRunner", "Could not record scheduled result: ${e.javaClass.simpleName}")
        }
    }

    private fun notifyResult(run: ScheduleRun) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            val local = AppLocale.wrapContext(context)
            val channel = "schedule_results"
            manager.createNotificationChannel(NotificationChannel(channel, local.getString(R.string.schedule_title),
                NotificationManager.IMPORTANCE_DEFAULT))
            val intent = run.owner?.let { AnswerModeNavigation.intent(context, it) }
                ?: Intent(context, MainActivity::class.java).setAction(OpenHistory)
            val open = PendingIntent.getActivity(context, run.id.hashCode(), intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify(run.id, 0, NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_launcher_foreground).setContentIntent(open)
                .setContentTitle(run.title).setContentText(local.getString(run.status.label()))
                .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build())
        }
    }

    companion object { const val OpenHistory = "com.flowchat.app.SCHEDULE_HISTORY" }
}

fun RunStatus.label() = when (this) {
    RunStatus.Running -> R.string.schedule_running
    RunStatus.Completed -> R.string.schedule_completed
    RunStatus.Review -> R.string.schedule_review
    RunStatus.Waiting -> R.string.schedule_waiting
    RunStatus.Stopped -> R.string.schedule_stopped
    RunStatus.Failed -> R.string.schedule_failed
    RunStatus.Blocked -> R.string.schedule_blocked
    RunStatus.ModelUnavailable -> R.string.schedule_model_missing
    RunStatus.Skipped -> R.string.schedule_skipped
    RunStatus.Missed -> R.string.schedule_missed
    RunStatus.Interrupted -> R.string.schedule_interrupted
    RunStatus.Busy -> R.string.schedule_busy
    RunStatus.Locked -> R.string.schedule_locked
}
