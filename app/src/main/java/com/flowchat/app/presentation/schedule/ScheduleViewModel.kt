package com.flowchat.app.presentation.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowchat.app.R
import com.flowchat.app.data.schedule.ScheduleRunner
import com.flowchat.app.data.schedule.ScheduleStore
import com.flowchat.app.domain.schedule.RunStatus
import com.flowchat.app.domain.schedule.Schedule
import com.flowchat.app.domain.schedule.ScheduleBook
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun stamp(time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern(if (time % 60_000 < 1000) "MM/dd HH:mm" else "MM/dd HH:mm:ss", Locale.ROOT))

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val store: ScheduleStore,
    private val runner: dagger.Lazy<ScheduleRunner>
) : ViewModel() {
    val book = store.book
    val unavailable = store.unavailable
    val exact = MutableStateFlow(store.exact())
    val nextTime = book.map { value -> value.plans.mapNotNull { it.nextAt() }.minOrNull()?.let(::stamp) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val notices = Channel<Int>(Channel.BUFFERED)
    val messages = notices.receiveAsFlow()

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { notices.send(R.string.schedule_error) }
        }
    }

    fun refresh() = perform {
        exact.value = store.exact()
        store.refresh()
    }

    fun run(plan: Schedule) = perform { runner.get().fire(plan.id) }

    fun save(original: Schedule?, input: Schedule, done: (Schedule) -> Unit) = perform {
        var saved: Schedule? = null
        var error = R.string.schedule_changed
        store.change { state ->
            if (state.plans.find { it.id == input.id } != original) return@change state
            val plan = input.editedFrom(original, System.currentTimeMillis())
            if (input.enabled && !plan.enabled) {
                error = R.string.schedule_invalid
                return@change state
            }
            saved = plan
            if (original == null) state.copy(plans = state.plans + plan) else state.replace(plan)
        }
        saved?.let(done) ?: notices.send(error)
    }

    private fun update(plan: Schedule, transform: (ScheduleBook) -> ScheduleBook) = perform {
        var applied = false
        store.change {
            if (plan !in it.plans) return@change it
            applied = true
            transform(it)
        }
        if (!applied) notices.send(R.string.schedule_changed)
    }

    fun remove(plan: Schedule) = update(plan) { it.copy(plans = it.plans - plan) }

    fun skip(plan: Schedule) = update(plan) {
        it.claim(plan.id, System.currentTimeMillis(), ZoneId.systemDefault(), skip = true)
    }

    fun undoSkip(runId: String) = perform {
        var applied = false
        store.change { state ->
            val run = state.runs.firstOrNull { it.id == runId && it.status == RunStatus.Skipped } ?: return@change state
            val plan = state.plans.find { it.id == run.planId } ?: return@change state
            val day = Instant.ofEpochMilli(run.plannedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            if (!plan.matches(day) || plan.at(day) != run.plannedAt || run.plannedAt <= System.currentTimeMillis() ||
                state.runs.firstOrNull { it.planId == plan.id && !it.manual } != run) return@change state
            applied = true
            state.replace(plan.copy(enabled = true, nextDay = day)).copy(runs = state.runs - run)
        }
        if (!applied) notices.send(R.string.schedule_changed)
    }
}
