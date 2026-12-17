package com.flowchat.app.data.repository

import com.flowchat.app.data.db.ConversationDao
import com.flowchat.app.data.db.MessageDao
import com.flowchat.app.data.db.toDomain
import com.flowchat.app.data.db.toEntity
import com.flowchat.app.data.attachment.ImageAttachmentStore
import com.flowchat.app.data.workspace.WorkspaceManager
import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageAttachment
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageBlocksCodec
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.repository.ChatRepository
import com.flowchat.app.domain.chat.CheckpointCodec
import com.flowchat.app.domain.chat.TaskCheckpoint
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class RoomChatRepository @Inject constructor(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val imageAttachmentStore: ImageAttachmentStore? = null,
    private val appSettingsStore: com.flowchat.app.data.preferences.AppSettingsStore? = null,
    private val workspaceManager: WorkspaceManager? = null
) : ChatRepository {
    private val recoveryMutex = Mutex()
    private var recoveryResult: Set<String>? = null

    override suspend fun recoverInterruptedTasks(): Set<String> = recoveryMutex.withLock {
        recoveryResult ?: run {
            workspaceManager?.recoverConversationDeletions { getConversation(it) != null }
            messageDao.recoverInterruptedTasks(System.currentTimeMillis()).also { recoveryResult = it }
        }
    }

    override fun observeConversations(): Flow<List<Conversation>> =
        conversationDao.observeConversations().map { rows -> rows.map { it.toDomain() } }

    override fun observeMessages(conversationId: String): Flow<List<Message>> =
        messageDao.observeMessages(conversationId).map { rows -> rows.map { it.toDomain() } }

    override fun observeMessageWindow(conversationId: String, limit: Int): Flow<com.flowchat.app.domain.repository.MessageWindow> {
        val size = limit.coerceAtLeast(1)
        return messageDao.observeRecentMessages(conversationId, size + 1).map { rows ->
            com.flowchat.app.domain.repository.MessageWindow(rows.takeLast(size).map { it.toDomain() }, rows.size > size)
        }
    }

    override fun searchConversationIds(query: String): Flow<Set<String>> {
        val escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return conversationDao.searchConversationIds("%$escaped%").map { it.toSet() }
    }

    override suspend fun setConversationPinned(id: String, pinned: Boolean) = conversationDao.setPinned(id, pinned)
    override suspend fun setConversationArchived(id: String, archived: Boolean) = conversationDao.setArchived(id, archived)

    override suspend fun getConversation(id: String): Conversation? =
        conversationDao.getConversation(id)?.toDomain()

    override suspend fun getMessages(conversationId: String): List<Message> =
        messageDao.getMessages(conversationId).map { it.toDomain() }

    override suspend fun getMessage(conversationId: String, messageId: String): Message? =
        messageDao.getMessage(messageId)?.takeIf { it.conversationId == conversationId }?.toDomain()

    override suspend fun updateExecutionContext(id: String, context: String) {
        messageDao.updateExecutionContext(id, context)
    }

    override suspend fun getContextCheckpoint(conversationId: String): TaskCheckpoint? =
        CheckpointCodec.decode(messageDao.getContextCheckpoint(conversationId))

    override suspend fun saveContextCheckpoint(checkpoint: TaskCheckpoint, expected: TaskCheckpoint?): Boolean =
        messageDao.saveContextCheckpoint(checkpoint, expected)

    override suspend fun createConversation(providerId: String, modelName: String): Conversation {
        val now = System.currentTimeMillis()
        val conversation = Conversation(
            providerId = providerId,
            modelName = modelName,
            createdAt = now,
            updatedAt = now,
            workspace = appSettingsStore?.state?.value?.defaultWorkspace
        )
        conversationDao.upsert(conversation.toEntity())
        return conversation
    }

    override suspend fun updateConversationWorkspace(id: String, workspace: com.flowchat.app.domain.workspace.WorkspaceLocation?) {
        conversationDao.updateWorkspace(id, com.flowchat.app.domain.workspace.WorkspaceCodec.encode(workspace), System.currentTimeMillis())
    }

    override suspend fun updateConversationSettings(
        id: String,
        assistantName: String,
        assistantAvatarPath: String?,
        showAvatars: Boolean,
        enableThinking: Boolean,
        systemPrompt: String,
        temperature: Double,
        topP: Double,
        maxTokens: Int?,
        thinkingEffort: com.flowchat.app.domain.model.ThinkingEffort
    ) {
        conversationDao.updateSettings(
            id,
            assistantName,
            assistantAvatarPath,
            showAvatars,
            enableThinking,
            systemPrompt,
            temperature,
            topP,
            maxTokens,
            System.currentTimeMillis(),
            thinkingEffort.wireValue
        )
    }

    override suspend fun updateThinkingSettings(id: String, enabled: Boolean, effort: com.flowchat.app.domain.model.ThinkingEffort) {
        conversationDao.updateThinkingSettings(id, enabled, effort.wireValue, System.currentTimeMillis())
    }

    override suspend fun updateConversationPresetId(id: String, presetId: String?) {
        conversationDao.updatePresetId(id, presetId, System.currentTimeMillis())
    }

    override suspend fun clearPresetReferences(presetId: String) {
        conversationDao.clearPresetReferences(presetId)
    }

    override suspend fun updateConversationModel(id: String, providerId: String, modelName: String) {
        conversationDao.updateModel(id, providerId, modelName, System.currentTimeMillis())
    }

    override suspend fun updateConversationTitle(id: String, title: String) {
        conversationDao.updateTitle(id, title, System.currentTimeMillis())
    }

    override suspend fun replaceTitleIfUnchanged(id: String, expected: String, title: String): Boolean =
        conversationDao.replaceTitleIfUnchanged(id, expected, title) == 1

    override suspend fun appendMessage(
        conversationId: String,
        role: MessageRole,
        content: String,
        status: MessageStatus,
        modelName: String?,
        attachmentName: String?,
        attachmentText: String?,
        attachmentImagePath: String?,
        attachmentMimeType: String?,
        additionalAttachments: List<MessageAttachment>
    ): Message {
        val now = System.currentTimeMillis()
        val message = Message(
            conversationId = conversationId,
            role = role,
            content = content,
            attachmentName = attachmentName,
            attachmentText = attachmentText,
            attachmentImagePath = attachmentImagePath,
            attachmentMimeType = attachmentMimeType,
            additionalAttachments = additionalAttachments,
            status = status,
            modelName = modelName,
            createdAt = now,
            updatedAt = now
        )
        messageDao.appendAndTouchConversation(message.toEntity())
        return message
    }

    override suspend fun updateMessage(
        id: String,
        content: String,
        status: MessageStatus,
        reasoningContent: String,
        reasoningDurationMillis: Long?,
        replyPhase: com.flowchat.app.domain.model.ReplyPhase?
    ) {
        updateMessageWithBlocks(id, content, status, reasoningContent, reasoningDurationMillis, replyPhase, blocks = null)
    }

    override suspend fun updateMessageBlocks(id: String, blocks: List<MessageBlock>) {
        messageDao.updateBlocks(id, MessageBlocksCodec.encode(blocks), System.currentTimeMillis())
    }

    override suspend fun updateMessageWithBlocks(
        id: String,
        content: String,
        status: MessageStatus,
        reasoningContent: String,
        reasoningDurationMillis: Long?,
        replyPhase: com.flowchat.app.domain.model.ReplyPhase?,
        blocks: List<MessageBlock>?
    ) {
        messageDao.updateContentReasoningAndStatus(
            id,
            content,
            reasoningContent,
            reasoningDurationMillis,
            status.name,
            System.currentTimeMillis(),
            replyPhase?.name,
            blocks?.let { MessageBlocksCodec.encode(it) }
        )
    }

    override suspend fun markMessageFailed(id: String, error: String) {
        updateMessage(id, error, MessageStatus.Failed)
    }

    override suspend fun deleteConversation(id: String) = deleteConversation(id, emptySet())

    override suspend fun deleteConversation(id: String, reviewedOutputs: Set<String>) {
        val paths = getMessages(id).flatMap { message -> message.attachments.mapNotNull { it.imagePath } }
        if (workspaceManager == null) conversationDao.delete(id)
        else workspaceManager.deleteConversation(id, getConversation(id)?.workspace, reviewedOutputs) { conversationDao.delete(id) }
        paths.forEach { imageAttachmentStore?.discard(it) }
    }
}
