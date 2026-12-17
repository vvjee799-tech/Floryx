package com.flowchat.app.presentation.chat

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.descendants
import com.flowchat.app.R
import com.flowchat.app.domain.model.ContextBreakdown
import com.flowchat.app.domain.model.ContextWindowUsage
import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.ui.theme.FlowChatTheme
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class ChatEntryControlsTest {
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun plusWaitsForAChoiceAndRoutesEachItemOnce() {
        // Compose popups poll their anchor every frame. Bound the virtual clock while the menu is open.
        val paused = ShadowChoreographer.isPaused()
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val requests = mutableListOf<AttachmentSource>()
            activity.setContent {
                FlowChatTheme {
                    androidx.compose.foundation.layout.Column {
                        AttachmentButton(true) { requests += it }
                        ContextWindowIndicator(ContextWindowUsage(257_000, 1_000_000,
                            modelWindowTokens = 1_000_000, outputReserveTokens = 384_000,
                            breakdown = ContextBreakdown(2_000, 202_000, 53_000)), enabled = true)
                    }
                }
            }
            fun settle() = shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
            fun lookup(text: String): SemanticsNode? {
                fun find(node: SemanticsNode): SemanticsNode? {
                    val config = node.config
                    if (config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.contains(text) == true ||
                        config.getOrElseNullable(SemanticsProperties.Text) { null }?.any { it.text == text } == true) return node
                    return node.children.firstNotNullOfOrNull(::find)
                }
                return WindowInspector.getGlobalWindowViews().filterIsInstance<ViewGroup>()
                    .flatMap { it.descendants.filterIsInstance<ViewRootForTest>().toList() }
                    .firstNotNullOfOrNull { find(it.semanticsOwner.unmergedRootSemanticsNode) }
            }
            fun clickText(text: String) {
                val target = lookup(text)
                val action = generateSequence(requireNotNull(target) { text }) { it.parent }
                    .first { it.config.contains(SemanticsActions.OnClick) }.config[SemanticsActions.OnClick]
                assertTrue(action.action!!.invoke())
                settle()
            }
            fun click(label: Int) = clickText(activity.getString(label))
            settle()
            click(R.string.upload_file)
            assertTrue(requests.isEmpty())
            click(R.string.attachment_image)
            click(R.string.upload_file)
            click(R.string.attachment_file)
            assertEquals(listOf(AttachmentSource.Image, AttachmentSource.File), requests)
            val label = activity.getString(R.string.context_window_used, 26)
            clickText(activity.getString(R.string.context_window_title) + ", " + label)
            for (text in listOf(label, "~257K / 1M", "~2K", "~202K", "~53K",
                activity.getString(R.string.context_system), activity.getString(R.string.context_tools),
                activity.getString(R.string.context_messages))) {
                assertNotNull(text, lookup(text))
            }
        } finally {
            controller.pause().stop().destroy()
            ShadowChoreographer.setPaused(paused)
        }
    }

    @Test fun photosAndFilesOpenDifferentSystemPickers() {
        val context = RuntimeEnvironment.getApplication()
        val image = AttachmentSource.Image.pickerIntent(context)
        assertEquals(MediaStore.ACTION_PICK_IMAGES, image.action)
        assertEquals("image/*", image.type)
        assertTrue(image.getIntExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, 1) > 1)
        val file = AttachmentSource.File.pickerIntent(context)
        assertTrue(file.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, file.action)
        assertTrue(file.hasCategory(Intent.CATEGORY_OPENABLE))
        assertTrue("application/pdf" in file.getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty())
    }

    @Test fun singleAndBatchResultsPreserveOrderWithoutRepeatingThePrimaryUri() {
        val a = Uri.parse("content://picker/first")
        val b = Uri.parse("content://picker/second")
        val data = Intent().setData(a)
        assertEquals(listOf(a), selectedAttachmentUris(Activity.RESULT_OK, data))
        data.clipData = ClipData.newRawUri("selection", a).apply { addItem(ClipData.Item(b)) }
        assertEquals(listOf(a, b), selectedAttachmentUris(Activity.RESULT_OK, data))
        assertTrue(selectedAttachmentUris(Activity.RESULT_CANCELED, data).isEmpty())
    }

    @Test fun swipeRevealsOneActionAndOnlyTappingItRequestsConfirmation() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val first = Conversation(id = "a", title = "One", providerId = "test", modelName = "test")
            val rows = listOf(first, first.copy(id = "b", title = "Two"))
            val selected = mutableListOf<String>()
            val prompts = mutableListOf<String>()
            activity.setContent {
                FlowChatTheme {
                    val drawer = rememberDrawerState(DrawerValue.Open)
                    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
                        ModalDrawerSheet {
                            ConversationHistory(rows, first.id, { selected += it }, { _, _ -> }, { _, _ -> },
                                { _, _ -> }, {}, { prompts += it.id }, drawerOpen = drawer.isOpen)
                        }
                    }) {}
                }
            }
            val main = shadowOf(Looper.getMainLooper())
            fun advance(ms: Long) = main.idleFor(ms, TimeUnit.MILLISECONDS)
            advance(500)
            val root = (activity.window.decorView as ViewGroup).descendants.filterIsInstance<ViewRootForTest>().first()
            fun node(tag: String): SemanticsNode? {
                fun find(n: SemanticsNode): SemanticsNode? =
                    if (n.config.getOrElseNullable(SemanticsProperties.TestTag) { null } == tag) n
                    else n.children.firstNotNullOfOrNull(::find)
                return find(root.semanticsOwner.unmergedRootSemanticsNode)
            }
            fun gesture(tag: String, distance: Float = 0f) {
                val center = requireNotNull(node(tag)) { tag }.boundsInWindow.center
                val start = SystemClock.uptimeMillis()
                fun send(action: Int, dx: Float) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, center.x + dx, center.y, 0)
                    activity.dispatchTouchEvent(event)
                    event.recycle()
                    advance(16)
                }
                send(MotionEvent.ACTION_DOWN, 0f)
                if (distance != 0f) repeat(8) { send(MotionEvent.ACTION_MOVE, distance * (it + 1) / 8) }
                send(MotionEvent.ACTION_UP, distance)
                advance(450)
            }
            gesture("history-row-a", 110f)
            assertNotNull(node("history-delete-a"))
            gesture("history-row-b", 110f)
            assertNull(node("history-delete-a"))
            assertNotNull(node("history-delete-b"))
            gesture("history-row-b", -100f)
            assertNull(node("history-delete-b"))
            gesture("history-row-b", 110f)
            assertTrue(prompts.isEmpty())
            assertTrue(selected.isEmpty())
            gesture("history-delete-b")
            assertEquals(listOf("b"), prompts)
            assertNull(node("history-delete-b"))
            gesture("history-row-a")
            assertEquals(listOf("a"), selected)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
