package com.flowchat.app.data.device

import com.flowchat.app.domain.device.DeviceScreenSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScreenReadinessWaiterTest {
    private val canvas = DeviceScreenSnapshot("fixture", "Canvas", emptyList(), windowId = 1)

    @Test fun aCompleteWindowDigestMustSettleEvenWhenItsOutputPreviewIsUnchanged() = runTest {
        val old = canvas.copy(truncated = true, searchComplete = true, windowContentSha256 = "a".repeat(64))
        val changed = old.copy(windowContentSha256 = "b".repeat(64))
        var current = old
        val events = MutableStateFlow(0L)
        launch { delay(50); current = changed; events.value++ }
        val result = ScreenReadinessWaiter({ current }, events) { testScheduler.currentTime }.observe()
        assertSame(changed, result); assertEquals(170L, testScheduler.currentTime)
    }

    @Test fun conditionalWaitIgnoresAnimationAndFindsDelayedResultsWithoutEvents() = runTest {
        for (latency in listOf(2_000L, 9_800L)) {
            val started = testScheduler.currentTime
            var reads = 0
            val condition = com.flowchat.app.domain.device.DeviceScreenCondition(packageName = "result")
            val result = ScreenReadinessWaiter({
                reads++
                canvas.copy(packageName = if (testScheduler.currentTime - started >= latency) "result" else "loading", activityName = "animation-$reads")
            }, MutableStateFlow(0L)) { testScheduler.currentTime }
                .observeCondition(com.flowchat.app.domain.device.DeviceScreenWaitRequest(condition, 10_000), canvas)
            assertTrue(result.asToolContent(), result.success)
            assertEquals(true, result.conditionMatched)
            assertTrue(testScheduler.currentTime - started >= latency)
            assertTrue(reads < 100)
        }
    }

    @Test fun conditionTimeoutSensitiveScreenAndCancellationNeverDispatchAnAction() = runTest {
        val request = com.flowchat.app.domain.device.DeviceScreenWaitRequest(
            com.flowchat.app.domain.device.DeviceScreenCondition(packageName = "completed"), 2_000)
        var reads = 0
        val waiter = ScreenReadinessWaiter({ reads++; canvas.copy(activityName = "changed-$reads") }, MutableStateFlow(0L)) { testScheduler.currentTime }
        val result = waiter.observeCondition(request, canvas)
        assertFalse(result.success)
        assertEquals("screen_condition_timeout", result.errorCode)
        assertEquals(2_000L, testScheduler.currentTime)
        val job = launch { waiter.observeCondition(request) }
        delay(50); job.cancel(); job.join()
        val last = reads
        delay(200)
        assertEquals(last, reads)
        val blocked = ScreenReadinessWaiter({ canvas.copy(sensitive = true) }, MutableStateFlow(0L)) { testScheduler.currentTime }.observeCondition(request)
        assertEquals("sensitive_screen_blocked", blocked.errorCode)
    }

    @Test fun emptyCanvasReturnsWithoutWaitingForNonexistentControls() = runTest {
        val waiter = ScreenReadinessWaiter({ canvas }, MutableStateFlow(0L)) { testScheduler.currentTime }
        assertSame(canvas, waiter.observe())
        assertEquals(120L, testScheduler.currentTime)
    }

    @Test fun eventsWakeAnExplicitWaitAndTheNewWindowMustSettle() = runTest {
        var current = canvas
        val changes = MutableStateFlow(0L)
        val changed = canvas.copy(windowId = 2)
        launch { delay(50); current = changed; changes.value++ }
        val result = ScreenReadinessWaiter({ current }, changes) { testScheduler.currentTime }.observe(canvas)
        assertSame(changed, result)
        assertEquals(170L, testScheduler.currentTime)
    }

    @Test fun pollingFindsChangesWhenAnAppOmitsEvents() = runTest {
        var current = canvas
        val changed = canvas.copy(windowId = 2)
        launch { delay(200); current = changed }
        val result = ScreenReadinessWaiter({ current }, MutableStateFlow(0L)) { testScheduler.currentTime }.observe(canvas)
        assertSame(changed, result)
        assertEquals(360L, testScheduler.currentTime)
    }

    @Test fun explicitWaitDoesNotReturnAnUnchangedPageImmediately() = runTest {
        assertSame(canvas, ScreenReadinessWaiter({ canvas }, MutableStateFlow(0L)) { testScheduler.currentTime }.observe(canvas))
        assertEquals(700L, testScheduler.currentTime)
    }

    @Test fun changeAlreadyPresentDoesNotPayTheLoadingTimeout() = runTest {
        val changed = canvas.copy(windowId = 2)
        assertSame(changed, ScreenReadinessWaiter({ changed }, MutableStateFlow(0L)) { testScheduler.currentTime }.observe(canvas))
        assertEquals(120L, testScheduler.currentTime)
    }

    @Test fun continuousChangesRemainBoundedAndCancellationStopsReading() = runTest {
        var reads = 0
        val changes = MutableStateFlow(0L)
        val producer = launch { repeat(100) { delay(20); changes.value++ } }
        val waiter = ScreenReadinessWaiter({ canvas.copy(windowId = reads++) }, changes) { testScheduler.currentTime }
        assertNotNull(waiter.observe())
        assertEquals(1_200L, testScheduler.currentTime)
        assertTrue("Event storms must not cause unbounded tree reads", reads <= 32)
        producer.cancel()
        val job = launch { waiter.observe() }
        delay(50); job.cancel(); job.join()
        val stoppedAt = reads
        delay(200)
        assertEquals(stoppedAt, reads)
    }

    @Test fun sensitiveScreensReturnImmediatelyAndMissingWindowsAreBounded() = runTest {
        val sensitive = canvas.copy(sensitive = true)
        assertSame(sensitive, ScreenReadinessWaiter({ sensitive }, MutableStateFlow(0L)) { testScheduler.currentTime }.observe())
        assertEquals(0L, testScheduler.currentTime)
        assertNull(ScreenReadinessWaiter({ null }, MutableStateFlow(0L)) { testScheduler.currentTime }.observe())
        assertEquals(1_200L, testScheduler.currentTime)
    }

    @Test fun leavingASensitiveBaselineWaitsForTheAcceptedNavigation() = runTest {
        val sensitive = canvas.copy(sensitive = true)
        var current = sensitive
        val changes = MutableStateFlow(0L)
        launch { delay(50); current = canvas; changes.value++ }
        assertSame(canvas, ScreenReadinessWaiter({ current }, changes) { testScheduler.currentTime }.observe(sensitive))
        assertEquals(170L, testScheduler.currentTime)
    }

    @Test fun completeLiveMediaWindowSettlesWithoutHittingMaxTimeout() = runTest {
        val bounds = com.flowchat.app.domain.device.DeviceBounds(0, 0, 600, 1000)
        var tick = 0
        fun frame(): DeviceScreenSnapshot {
            tick++
            val title = com.flowchat.app.domain.device.DeviceUiElement(0, "TextView", "短视频作者", null, "author",
                com.flowchat.app.domain.device.DeviceBounds(20, 700, 300, 750), false, false, false, true, nodePath = "0/0")
            val clock = com.flowchat.app.domain.device.DeviceUiElement(1, "TextView", "00:0$tick", null, "clock",
                com.flowchat.app.domain.device.DeviceBounds(20, 800, 120, 840), false, false, false, true, nodePath = "0/1")
            val seek = com.flowchat.app.domain.device.DeviceUiElement(2, "android.widget.SeekBar", "00:0$tick", null, "seek",
                com.flowchat.app.domain.device.DeviceBounds(0, 960, 600, 990), false, false, false, true,
                range = com.flowchat.app.domain.device.DeviceRangeInfo(0, 0f, 100f, tick.toFloat()), nodePath = "0/2")
            return DeviceScreenSnapshot("com.ss.android.ugc.aweme", "Main", listOf(title, clock, seek), windowId = 1,
                geometry = com.flowchat.app.domain.device.DeviceScreenGeometry(bounds, 600, 1000, 0),
                windowContentSha256 = "sha-$tick")
        }
        val result = ScreenReadinessWaiter({ frame() }, MutableStateFlow(0L)) { testScheduler.currentTime }.observe()
        assertNotNull(result)
        assertEquals(120L, testScheduler.currentTime)
    }
}
