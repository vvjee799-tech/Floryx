package com.flowchat.app.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.flowchat.app.data.attachment.ImageAttachmentStore
import com.flowchat.app.data.db.FlowChatDatabase
import com.flowchat.app.data.db.MessageDao
import com.flowchat.app.data.db.MessageEntity
import com.flowchat.app.data.db.toDomain
import com.flowchat.app.data.db.toEntity
import com.flowchat.app.diagnostics.nativevoice.completedVoiceReply
import com.flowchat.app.domain.chat.AttachmentTools
import com.flowchat.app.domain.chat.ChatRequestFactory
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageAttachment
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.model.ReplyPhase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChatRepositoryTest {
    private lateinit var database: FlowChatDatabase
    private lateinit var repository: RoomChatRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FlowChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomChatRepository(database.conversationDao(), database.messageDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createsConversationAndAppendsMessages() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "gpt-4o-mini")
        repository.appendMessage(conversation.id, MessageRole.User, "Hello", MessageStatus.Sent, "gpt-4o-mini")

        val messages = repository.observeMessages(conversation.id).first()

        assertEquals(1, messages.size)
        assertEquals("Hello", messages.single().content)
        assertEquals(MessageRole.User, messages.single().role)
    }

    @Test
    fun mixedAttachmentsSurviveStoragePagingAndSendAndAreCleanedUpTogether() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ImageAttachmentStore(context)
        val chats = RoomChatRepository(database.conversationDao(), database.messageDao(), store)
        val chat = chats.createConversation("p1", "test")
        val first = "attachments/images/first.jpg"
        val second = "attachments/images/second.png"
        val files = listOf(first, second).map { ImageAttachmentStore.resolve(context, it) }
        files.forEachIndexed { index, file ->
            file.parentFile!!.mkdirs()
            file.writeBytes(byteArrayOf(index.toByte()))
        }
        val parts = listOf(
            MessageAttachment("first.jpg", imagePath = first, mimeType = "image/jpeg"),
            MessageAttachment("notes.txt", "first document"),
            MessageAttachment("second.png", imagePath = second, mimeType = "image/png"),
            MessageAttachment("long.txt", "x".repeat(6000) + "LAST_PAGE")
        )
        val user = chats.appendMessage(chat.id, MessageRole.User, "compare", MessageStatus.Sent, "test",
            attachmentName = parts.first().name, attachmentImagePath = first, attachmentMimeType = "image/jpeg",
            additionalAttachments = parts.drop(1))
        val messages = chats.getMessages(chat.id)
        assertEquals(parts, messages.single().attachments)
        val request = ChatRequestFactory.create(chat, messages, imageAttachments = store.loadRecent(messages))
        val turn = request.messages.last { it.role == "user" }
        assertEquals(2, turn.images.size)
        val body = requireNotNull(turn.content)
        assertTrue(body.contains("first document"))
        assertTrue(body.contains("attachment_index=\"3\""))
        assertTrue("LAST_PAGE" !in body)
        val args = """{"message_id":"ID","attachment_index":3,"offset":6000}""".replace("ID", user.id)
        assertTrue("LAST_PAGE" in AttachmentTools.read(args, chat.id, messages))
        assertTrue("LAST_PAGE" !in AttachmentTools.read(args, "other", messages))
        chats.deleteConversation(chat.id)
        assertTrue(files.none { it.exists() })
    }

    @Test
    fun malformedMultipartEntityDecodesSafelyAndSingleAdditionalAttachmentSurvivesRoundTrip() {
        val corrupted = MessageEntity(
            id = "m-corrupt",
            conversationId = "c1",
            role = MessageRole.User.name,
            content = "hello",
            attachmentName = "fallback.txt",
            attachmentText = "{not valid json",
            reasoningContent = "",
            reasoningDurationMillis = 0L,
            status = MessageStatus.Sent.name,
            modelName = "test",
            createdAt = 1L,
            updatedAt = 1L,
            attachmentMimeType = "application/vnd.floryx.attachments+json"
        )
        val decodedCorrupt = corrupted.toDomain()
        assertEquals("fallback.txt", decodedCorrupt.attachmentName)
        assertTrue(decodedCorrupt.additionalAttachments.isEmpty())

        val nullPayload = corrupted.copy(id = "m-null", attachmentText = null)
        val decodedNull = nullPayload.toDomain()
        assertEquals("fallback.txt", decodedNull.attachmentName)
        assertNull(decodedNull.attachmentText)

        val singleAdditional = Message(
            id = "m-single",
            conversationId = "c1",
            role = MessageRole.User,
            content = "check",
            additionalAttachments = listOf(MessageAttachment("only.txt", text = "content", mimeType = "text/plain"))
        )
        val roundTripped = singleAdditional.toEntity().toDomain()
        assertEquals(singleAdditional.attachments, roundTripped.attachments)
    }

    @Test
    fun recentImageBudgetKeepsTheWholeLatestSelectionAndHistoricalText() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ImageAttachmentStore(context)
        val chat = repository.createConversation("p1", "test")
        val paths = (0..8).map { "attachments/images/batch-$it.jpg" }
        val files = paths.map { ImageAttachmentStore.resolve(context, it) }
        try {
            files.forEach { file ->
                file.parentFile!!.mkdirs()
                java.io.RandomAccessFile(file, "rw").use { it.setLength(ImageAttachmentStore.MaxImageBytes.toLong()) }
            }
            repository.appendMessage(chat.id, MessageRole.User, "old text", MessageStatus.Sent, "test",
                attachmentImagePath = paths.first())
            repository.appendMessage(chat.id, MessageRole.User, "latest", MessageStatus.Sent, "test",
                attachmentImagePath = paths[1], additionalAttachments = paths.drop(2).map { MessageAttachment(it, imagePath = it) })
            val messages = repository.getMessages(chat.id)
            val images = store.loadRecent(messages, includePixels = false)
            val turns = ChatRequestFactory.create(chat, messages, imageAttachments = images).messages.filter { it.role == "user" }
            assertTrue(turns.first().images.isEmpty())
            assertTrue(turns.first().content.orEmpty().startsWith("old text"))
            assertTrue("omitted" in turns.first().content.orEmpty())
            assertEquals(8, turns.last().images.size)
        } finally {
            files.forEach { it.delete() }
        }
    }

    @Test
    fun failedConversationTouchRollsBackAppend() = runTest {
        val id = repository.createConversation("p1", "test").id
        val other = repository.createConversation("p1", "test").id
        database.conversationDao().touch(id, 1L)
        database.conversationDao().touch(other, 2L)
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE TRIGGER fail_touch BEFORE UPDATE OF updatedAt ON conversations " +
                "BEGIN SELECT RAISE(ABORT, 'touch failed'); END"
        )
        val failure = runCatching {
            repository.appendMessage(id, MessageRole.User, "Hello", MessageStatus.Sent, null)
        }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals(0, repository.getMessages(id).size)
        assertEquals(1L, repository.getConversation(id)?.updatedAt)

        sqlite.execSQL("DROP TRIGGER fail_touch")
        val appended = repository.appendMessage(id, MessageRole.User, "Hello", MessageStatus.Sent, null)
        assertEquals(appended.id, repository.getMessages(id).single().id)
        assertEquals(appended.createdAt, repository.getConversation(id)?.updatedAt)
        assertEquals(2L, repository.getConversation(other)?.updatedAt)
    }

    @Test
    fun voiceReplyReadsOnlyTheRequestedMessageAndChecksOwnership() = runTest {
        val owner = repository.createConversation("p1", "test").id
        val other = repository.createConversation("p1", "test").id
        val answer = repository.appendMessage(owner, MessageRole.Assistant, "answer", MessageStatus.Complete, null)
        val dao = database.messageDao()
        val seed = requireNotNull(dao.getMessage(answer.id))
        repeat(128) { index ->
            dao.upsert(seed.copy(id = "later-$index", content = "later", createdAt = seed.createdAt + index + 1))
        }
        val reads = mutableListOf<String>()
        val tracked = object : MessageDao by dao {
            override suspend fun getMessages(conversationId: String): List<MessageEntity> =
                error("Voice replies must not load the conversation history")

            override suspend fun getMessage(id: String): MessageEntity? {
                reads += id
                return dao.getMessage(id)
            }
        }
        val chats = RoomChatRepository(database.conversationDao(), tracked)
        assertNull(chats.completedVoiceReply(owner, null))
        assertNull(chats.completedVoiceReply(owner, " "))
        assertEquals("answer", chats.completedVoiceReply(owner, answer.id))
        assertEquals(listOf(answer.id), reads)
        assertNull(chats.completedVoiceReply(owner, "missing"))
        assertNull(chats.completedVoiceReply(other, answer.id))
    }

    @Test
    fun voiceReplyRequiresNonBlankCompleteAssistantAnswer() = runTest {
        val owner = repository.createConversation("p1", "test").id
        val user = repository.appendMessage(owner, MessageRole.User, "user", MessageStatus.Complete, null)
        assertNull(repository.completedVoiceReply(owner, user.id))
        val assistant = repository.appendMessage(owner, MessageRole.Assistant, "partial", MessageStatus.Streaming, null)
        assertNull(repository.completedVoiceReply(owner, assistant.id))
        repository.updateMessage(assistant.id, "progress", MessageStatus.Complete, replyPhase = ReplyPhase.Commentary)
        assertNull(repository.completedVoiceReply(owner, assistant.id))
        repository.updateMessage(assistant.id, " ", MessageStatus.Complete, replyPhase = ReplyPhase.Answer)
        assertNull(repository.completedVoiceReply(owner, assistant.id))
    }

    @Test
    fun persistsTextAttachmentAndUpdatesConversationTitle() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "gpt-test")

        repository.appendMessage(
            conversationId = conversation.id,
            role = MessageRole.User,
            content = "请总结",
            status = MessageStatus.Sent,
            modelName = "gpt-test",
            attachmentName = "notes.txt",
            attachmentText = "附件正文"
        )
        repository.updateConversationTitle(conversation.id, "请总结")

        val savedMessage = repository.getMessages(conversation.id).single()
        assertEquals("notes.txt", savedMessage.attachmentName)
        assertEquals("附件正文", savedMessage.attachmentText)
        assertEquals("请总结", repository.getConversation(conversation.id)?.title)
    }

    @Test
    fun marksAssistantMessageFailedForRetry() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "gpt-4o-mini")
        val assistant = repository.appendMessage(
            conversation.id,
            MessageRole.Assistant,
            "",
            MessageStatus.Streaming,
            "gpt-4o-mini"
        )

        repository.markMessageFailed(assistant.id, "Unauthorized")

        val messages = repository.observeMessages(conversation.id).first()
        assertEquals(MessageStatus.Failed, messages.single().status)
        assertEquals("Unauthorized", messages.single().content)
    }

    @Test
    fun updatesAssistantMessageWithSeparateReasoningContent() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "deepseek-v4-pro")
        val assistant = repository.appendMessage(
            conversation.id,
            MessageRole.Assistant,
            "",
            MessageStatus.Streaming,
            "deepseek-v4-pro"
        )

        repository.updateMessage(
            id = assistant.id,
            content = "Final answer",
            reasoningContent = "Visible reasoning",
            status = MessageStatus.Complete
        )

        val messages = repository.observeMessages(conversation.id).first()
        assertEquals("Final answer", messages.single().content)
        assertEquals("Visible reasoning", messages.single().reasoningContent)
        assertEquals(MessageStatus.Complete, messages.single().status)
    }

    @Test
    fun preservesReasoningDurationWhenOnlyFinalContentChanges() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "deepseek-v4-pro")
        val assistant = repository.appendMessage(
            conversation.id,
            MessageRole.Assistant,
            "",
            MessageStatus.Streaming,
            "deepseek-v4-pro"
        )

        repository.updateMessage(
            id = assistant.id,
            content = "",
            reasoningContent = "Visible reasoning",
            status = MessageStatus.Streaming,
            reasoningDurationMillis = 2400L
        )
        repository.updateMessage(
            id = assistant.id,
            content = "Final answer",
            reasoningContent = "Visible reasoning",
            status = MessageStatus.Complete
        )

        val message = repository.observeMessages(conversation.id).first().single()
        assertEquals("Final answer", message.content)
        assertEquals("Visible reasoning", message.reasoningContent)
        assertEquals(2400L, message.reasoningDurationMillis)
        assertEquals(MessageStatus.Complete, message.status)
    }

    @Test
    fun deletesConversationWithMessages() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "gpt-4o-mini")
        repository.appendMessage(conversation.id, MessageRole.User, "Hello", MessageStatus.Sent, "gpt-4o-mini")

        repository.deleteConversation(conversation.id)

        assertEquals(emptyList<Any>(), repository.observeConversations().first())
        assertEquals(emptyList<Any>(), repository.observeMessages(conversation.id).first())
    }

    @Test
    fun updatesAssistantProfileWithConversationSettings() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "gpt-4o-mini")

        repository.updateConversationSettings(
            id = conversation.id,
            assistantName = "毅凯",
            assistantAvatarPath = "/avatar/custom.jpg",
            showAvatars = false,
            enableThinking = false,
            systemPrompt = "用轻松语气回复",
            temperature = 0.8,
            topP = 0.9,
            maxTokens = 1024
        )

        val saved = repository.getConversation(conversation.id)!!
        assertEquals("毅凯", saved.assistantName)
        assertEquals("/avatar/custom.jpg", saved.assistantAvatarPath)
        assertEquals("用轻松语气回复", saved.systemPrompt)
        assertEquals(0.8, saved.temperature, 0.0)
        assertEquals(0.9, saved.topP, 0.0)
        assertEquals(1024, saved.maxTokens)
    }

    @Test
    fun updatesAvatarVisibilityWithConversationSettings() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "gpt-4o-mini")
        assertEquals(false, conversation.showAvatars)

        repository.updateConversationSettings(
            id = conversation.id,
            assistantName = "",
            assistantAvatarPath = null,
            showAvatars = true,
            enableThinking = false,
            systemPrompt = "",
            temperature = 0.7,
            topP = 1.0,
            maxTokens = null
        )

        val saved = repository.getConversation(conversation.id)!!
        assertEquals(true, saved.showAvatars)
    }

    @Test
    fun updatesThinkingModeWithConversationSettings() = runTest {
        val conversation = repository.createConversation(providerId = "p1", modelName = "deepseek-v4-pro")
        assertEquals(true, conversation.enableThinking)

        repository.updateConversationSettings(
            id = conversation.id,
            assistantName = "",
            assistantAvatarPath = null,
            showAvatars = false,
            enableThinking = true,
            systemPrompt = "",
            temperature = 0.7,
            topP = 1.0,
            maxTokens = null
        )

        val saved = repository.getConversation(conversation.id)!!
        assertEquals(true, saved.enableThinking)
    }
}
