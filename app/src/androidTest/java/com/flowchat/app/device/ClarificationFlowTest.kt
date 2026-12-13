package com.flowchat.app.device

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.R
import com.flowchat.app.data.applauncher.AndroidAppLauncher
import com.flowchat.app.data.appusage.AndroidAppUsageReader
import com.flowchat.app.data.db.FlowChatDatabase
import com.flowchat.app.data.network.ChatCompletionClient
import com.flowchat.app.data.preferences.AppSettings
import com.flowchat.app.data.preferences.AppSettingsStore
import com.flowchat.app.data.repository.*
import com.flowchat.app.data.security.ApiKeyStore
import com.flowchat.app.data.task.TaskRunJournal
import com.flowchat.app.domain.model.*
import com.flowchat.app.presentation.chat.*
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.job
import org.junit.*
import org.junit.Assert.*

/** Real ChatScreen, Room, journal and runtime with a deterministic, offline model. */
class ClarificationFlowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val theme = mutableStateOf(AppAppearance.Light)
    private val shortWindow = mutableStateOf(false)
    private val requests = CopyOnWriteArrayList<ChatRequest>()
    private lateinit var db: FlowChatDatabase
    private lateinit var runtime: ChatTaskRuntime
    private var previousPermissionPrompt: Boolean? = null
    private val prefs get() = compose.activity.getSharedPreferences("task_notifications", Context.MODE_PRIVATE)
    private val multi = """{"questions":[
        {"question":"这趟旅行想体验什么？","multiple":true,"options":[
        {"title":"湖边慢游","description":"西湖、杨公堤","recommended":true},
        {"title":"茶园和山景","description":"龙井村、九溪"},
        {"title":"老街小吃","description":"河坊街、南宋御街"},
        {"title":"博物馆","description":"省博、丝绸博物馆"}]},
        {"question":"喜欢怎样的旅行节奏？","options":[
        {"title":"轻松一些","description":"每天留出一段休息时间","recommended":true},
        {"title":"尽量多逛","description":"把顺路的景点排在一起"},
        {"title":"随性安排","description":"每天只定一个主要区域"}]}]}"""
    private val single = """{"question":"想用哪种语言？","options":["中文","English"]}"""
    private val many = """{"question":"这次整理的范围包括哪些内容？可选择多个项目，也可以自行补充未列出的范围。","multiple":true,"options":[${
        (1..24).joinToString(",") { """{"title":"资料分组 $it","description":"包含这一组的归档资料及所有子目录中的文件，保留原始顺序。"}""" }
    }]}"""
    private val model = object : ChatCompletionClient {
        override fun streamChat(request: ChatRequest, provider: ProviderConfig, apiKey: String?) = flow {
            requests += request
            val prompt = request.messages.last { it.role == "user" }.content.orEmpty()
            val result = request.messages.lastOrNull { it.role == "tool" }?.content
            when {
                result != null -> {
                    check(request.messages.last().toolCallId == "question")
                    check("preferences_only_no_authorization" in result)
                    emit(ChatDelta.Content(when {
                        "English" in result -> "Good morning!"
                        "Español" in result -> "¡Buenos días!"
                        "老街小吃" in result && "轻松一些" in result && "少走路" in result ->
                            "第一天沿西湖慢游，午后休息。第二天去河坊街尝小吃，两地之间打车，尽量少走路。"
                        else -> "Unexpected answer"
                    }))
                    emit(ChatDelta.Done)
                }
                prompt == "用中文说早安" -> { emit(ChatDelta.Content("早安！")); emit(ChatDelta.Done) }
                else -> {
                    val trip = "杭州" in prompt
                    if (trip) emit(ChatDelta.Content("出发前，想先了解你的偏好。"))
                    emit(ChatDelta.ToolCalls(listOf(ChatToolCall("question", "request_user_input", if (trip) multi else if ("整理" in prompt) many else single))))
                }
            }
        }
    }

    @Before fun setup() {
        val context = compose.activity
        compose.runOnUiThread {
            context.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            context.enableEdgeToEdge()
        }
        if (prefs.contains("requested")) previousPermissionPrompt = prefs.getBoolean("requested", false)
        prefs.edit().putBoolean("requested", true).apply()
        db = Room.inMemoryDatabaseBuilder(context, FlowChatDatabase::class.java).build()
        val providers = RoomProviderRepository(db.providerDao(), db.conversationDao(), object : ApiKeyStore {
            override suspend fun read(alias: String): String? = error("No credentials")
            override suspend fun save(alias: String, value: String) = error("No credentials")
            override suspend fun delete(alias: String) = error("No credentials")
        })
        val chats = RoomChatRepository(db.conversationDao(), db.messageDao())
        val fixture = ProviderConfig(displayName = "Mock", baseUrl = "https://example.test", defaultModel = "deepseek-v4-flash")
        runBlocking {
            providers.upsertProvider(fixture, null)
            chats.createConversation(fixture.id, fixture.defaultModel)
        }
        runtime = ChatTaskRuntime(chats, providers, model, AndroidAppUsageReader(context), AndroidAppLauncher(context),
            promptProfileRepository = FilePromptProfileRepository(context), memoryRepository = FileMemoryRepository(context),
            appSettingsStore = AppSettingsStore(AppSettings(installId = "offline", memoryEnabled = false, powerModeEnabled = false)),
            taskJournal = TaskRunJournal(db.taskRunDao()))
        val vm = ChatViewModel(runtime)
        compose.setContent {
            Box(if (shortWindow.value) Modifier.heightIn(max = 330.dp) else Modifier) {
                FlowChatTheme(theme.value) { ChatScreen({}, {}, {}, theme.value, {}, vm) }
            }
        }
        waitFor { runtime.uiState.value.currentConversation != null }
    }

    @After fun cleanup() {
        compose.runOnUiThread { runtime.close() }
        runBlocking { runtime.scope.coroutineContext.job.join() }
        db.close()
        val old = previousPermissionPrompt
        if (old == null) prefs.edit().remove("requested").apply() else prefs.edit().putBoolean("requested", old).apply()
    }

    private fun waitFor(condition: () -> Boolean) {
        compose.waitUntil(12_000, condition)
        compose.waitForIdle()
    }

    private fun send(text: String) {
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.send)).performClick()
    }

    private fun click(id: Int) = compose.onNodeWithText(compose.activity.getString(id)).performClick()
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureQuestions") != "true") return
        compose.waitForIdle()
        android.os.SystemClock.sleep(450)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(compose.activity.cacheDir, "question-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun stepByStep() {
        waitFor { runtime.uiState.value.awaitingFirstMessage }
        val greetings = listOf(R.string.greeting_chat, R.string.greeting_do, R.string.greeting_ideas)
        check(greetings.count { id ->
            compose.onAllNodesWithText(compose.activity.getString(id)).fetchSemanticsNodes().isNotEmpty()
        } == 1)
        send("帮我安排一次杭州两日游。")
        waitFor { runtime.uiState.value.pendingInput != null }
        compose.onNodeWithText("老街小吃").performScrollTo().performClick()
        capture("light")
        val field = compose.onNodeWithTag("question-text")
        field.performClick()
        compose.runOnIdle {
            val window = compose.activity.window
            WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.ime())
        }
        field.performTextInput("少走路")
        waitFor { runtime.uiState.value.pendingInput?.answer?.text == "少走路" }
        if (InstrumentationRegistry.getArguments().getString("verifyIme") == "true") {
            val decor = compose.activity.window.decorView
            waitFor {
                androidx.core.view.ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            android.os.SystemClock.sleep(450)
            val bottom = requireNotNull(androidx.core.view.ViewCompat.getRootWindowInsets(decor))
                .getInsets(WindowInsetsCompat.Type.ime()).bottom
            val action = compose.onNodeWithText(compose.activity.getString(R.string.ask_next)).fetchSemanticsNode()
            InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                putString("stream", "IME height=$bottom, window=${decor.height}, action bottom=${action.boundsInWindow.bottom}\n")
            })
            check(action.boundsInWindow.bottom <= decor.height - bottom + 1) {
                "Next button at ${action.boundsInWindow.bottom}, keyboard begins at ${decor.height - bottom}"
            }
            field.assertIsDisplayed()
            compose.onNodeWithText(compose.activity.getString(R.string.ask_next)).assertIsDisplayed()
        }
        capture("keyboard")
        // Lets an external adb session screenshot and dump the real IME window while it is showing.
        InstrumentationRegistry.getArguments().getString("holdImeMs")?.toLongOrNull()?.let {
            android.os.SystemClock.sleep(it)
        }
        // Some emulator IMEs float and report no reserved space. Also exercise a short viewport.
        if (androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom == 0) {
            compose.runOnIdle { shortWindow.value = true }
            field.assertIsDisplayed()
            compose.onNodeWithText(compose.activity.getString(R.string.ask_next)).assertIsDisplayed()
            compose.onNodeWithText("博物馆").performScrollTo().assertIsDisplayed()
            compose.runOnIdle { shortWindow.value = false }
        }
        click(R.string.ask_next)
        compose.onNodeWithText("尽量多逛").performScrollTo().performClick()
        click(R.string.ask_back)
        field.assertTextContains("少走路")
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.ask_fold)).performClick()
        waitFor { runtime.uiState.value.pendingInput?.folded == true }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.onNodeWithText(compose.activity.getString(R.string.ask_resume)).assertIsDisplayed()
        capture("folded")
        assertEquals(1, requests.size)
        click(R.string.ask_resume)
        click(R.string.ask_next)
        compose.onNodeWithText("轻松一些").performScrollTo().performClick()
        compose.runOnIdle { theme.value = AppAppearance.Dark }
        capture("dark")
        click(R.string.ask_submit)
        waitFor { !runtime.uiState.value.isStreaming }
        assertEquals(2, requests.size)
        compose.onNodeWithText("第一天沿西湖慢游", substring = true).assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.message_to_floryx)).assertExists()
        compose.runOnIdle { runtime.updateConversationSettings("小雨", null, false, "", 0.7, 1.0, null) }
        waitFor { runtime.uiState.value.currentConversation?.assistantName == "小雨" }
        compose.onNodeWithText(compose.activity.getString(R.string.message_to, "小雨")).assertExists()
        capture("result")
        compose.onNodeWithText("修改回答").assertDoesNotExist()
        compose.onNodeWithText("Edit answers").assertDoesNotExist()
    }

    @Test fun longListAndConversationSwitch() {
        val original = requireNotNull(runtime.uiState.value.currentConversation).id
        send("整理资料")
        waitFor { runtime.uiState.value.pendingInput != null }
        compose.onNodeWithText("资料分组 24").performScrollTo().performClick()
        waitFor { runtime.uiState.value.pendingInput?.answer?.selected == setOf(23) }
        capture("long")
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.ask_fold)).performClick()
        waitFor { runtime.uiState.value.pendingInput?.folded == true }
        compose.runOnIdle { runtime.newConversation() }
        waitFor { runtime.uiState.value.currentConversation?.id?.let { it != original } == true }
        compose.onNodeWithTag("question-panel").assertDoesNotExist()
        compose.runOnIdle { runtime.selectConversation(original) }
        waitFor { runtime.uiState.value.pendingInput?.folded == true }
        click(R.string.ask_resume)
        compose.onNodeWithText("资料分组 24").performScrollTo().assertIsOn()
        compose.onNodeWithTag("question-stop").performClick()
        waitFor { !runtime.uiState.value.isStreaming }
        assertEquals(1, requests.size)
    }

    @Test fun singleCustomStopAndDirect() {
        send("帮我写一句早安")
        waitFor { runtime.uiState.value.pendingInput != null }
        compose.onNodeWithText("English").performScrollTo().performClick()
        click(R.string.ask_submit)
        waitFor { !runtime.uiState.value.isStreaming }
        compose.onNodeWithText("Good morning!", substring = true).assertExists()
        send("换一种语言")
        waitFor { runtime.uiState.value.pendingInput != null }
        compose.onNodeWithTag("question-text").performTextInput("Español")
        click(R.string.ask_submit)
        waitFor { !runtime.uiState.value.isStreaming }
        compose.onNodeWithText("¡Buenos días!", substring = true).assertExists()
        send("再换一种")
        waitFor { runtime.uiState.value.pendingInput != null }
        compose.onNodeWithTag("question-stop").performClick()
        waitFor { !runtime.uiState.value.isStreaming && runtime.uiState.value.pendingInput == null }
        assertEquals(5, requests.size)
        send("用中文说早安")
        waitFor { requests.size == 6 && !runtime.uiState.value.isStreaming }
        compose.onNodeWithText("早安！", substring = true).assertExists()
    }
}
