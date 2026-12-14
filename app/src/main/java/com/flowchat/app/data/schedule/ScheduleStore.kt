package com.flowchat.app.data.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.AtomicFile
import android.util.Log
import com.flowchat.app.domain.schedule.RunStatus
import com.flowchat.app.domain.schedule.ScheduleBook
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class ScheduleStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "schedules-v1.json"))
    private val mutex = Mutex()
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val current = MutableStateFlow(ScheduleBook())
    val book = current.asStateFlow()
    private val problem = MutableStateFlow(false)
    val unavailable = problem.asStateFlow()
    private var loaded = false

    fun exact() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    suspend fun refresh() = change { it }

    // All entry points share this mutex, including boot, permission changes and notification retries.
    suspend fun change(transform: (ScheduleBook) -> ScheduleBook): ScheduleBook = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                if (!loaded) {
                    val restored = try {
                        Json.decodeFromString<ScheduleBook>(file.readFully().decodeToString())
                    } catch (missing: java.io.FileNotFoundException) {
                        if (file.baseFile.exists()) throw missing
                        ScheduleBook()
                    }
                    val recovered = restored.copy(runs = restored.runs.map {
                        if (it.status == RunStatus.Running) it.copy(status = RunStatus.Interrupted) else it
                    })
                    if (recovered != restored) write(recovered)
                    current.value = recovered
                    loaded = true
                }
                val next = transform(current.value)
                if (next != current.value) {
                    write(next)
                    current.value = next
                }
                // A dispatch already durably claimed must still run if arming the next alarm fails.
                problem.value = runCatching { arm(next) }.isFailure
                next
            } catch (e: Exception) {
                problem.value = true
                throw e
            }
        }
    }

    private fun write(book: ScheduleBook) {
        val bytes = Json.encodeToString(book).encodeToByteArray()
        // AtomicFile.finishWrite can silently leave the old book in place when rename
        // fails. Publish state and arm alarms only after a checked same-directory move.
        val target = file.baseFile
        val staging = File(target.parentFile, target.name + ".tmp")
        staging.outputStream().use { stream ->
            stream.write(bytes)
            stream.fd.sync()
        }
        Files.move(staging.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private fun arm(book: ScheduleBook) {
        val trigger = book.plans.mapNotNull { it.nextAt() }.minOrNull()
        val alarm = PendingIntent.getBroadcast(context, 0,
            Intent(context, ScheduleReceiver::class.java).setAction(ScheduleReceiver.Fire),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        when {
            trigger == null -> alarms.cancel(alarm)
            exact() -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, alarm)
            else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, alarm)
        }
    }
}

@AndroidEntryPoint
class ScheduleReceiver : BroadcastReceiver() {
    @Inject lateinit var store: ScheduleStore
    @Inject lateinit var runner: dagger.Lazy<ScheduleRunner>

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                if (intent.action == Fire) runner.get().fire() else store.refresh()
            } catch (e: Exception) {
                Log.e("ScheduleReceiver", "Schedule dispatch unavailable: ${e.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object { const val Fire = "com.flowchat.app.SCHEDULE_DUE" }
}
