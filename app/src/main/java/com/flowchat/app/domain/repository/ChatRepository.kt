package com.flowchat.app.domain.repository

import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageAttachment
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.chat.TaskCheckpoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class MessageWindow(val messages: List<Message>, val hasOlder: Boolean)

class WorkspaceOutputsChanged : IllegalStateException()

interface ChatRepository {
    fun observeConversations(): Flow<List<Conversation>>
    fun observeMessages(conversationId: String): Flow<List<Message>>
    fun observeMessageWindow(conversationId: String, limit: Int): Flow<MessageWindow> =
        observeMessages(conversationId).map { MessageWindow(it.takeLast(limit), it.size > limit) }
    fun searchConversationIds(query: String): Flow<Set<String>> = observeConversations().map { rows ->
        rows.filter { it.title.contains(query, ignoreCase = true) }.map { it.id }.toSet()
    }
    suspend fun setConversationPinned(id: String, pinned: Boolean) { error("Pinning is unavailable") }
    suspend fun setConversationArchived(id: String, archived: Boolean) { error("Archiving is unavailable") }
    suspend fun getConversation(id: String): Conversation?
    suspend fun getMessages(conversationId: String): List<Message>
    suspend fun getMessage(conversationId: String, messageId: String): Message? =
        getMessages(conversationId).singleOrNull { it.id == messageId && it.conversationId == conversationId }
    /** Reconcile unfinished messages from a previous process before starting a new task. */
    suspend fun recoverInterruptedTasks(): Set<String> = emptySet()
    suspend fun updateExecutionContext(id: String, context: String)
    suspend fun getContextCheckpoint(conversationId: String): TaskCheckpoint?
    suspend fun saveContextCheckpoint(checkpoint: TaskCheckpoint, expected: TaskCheckpoint?): Boolean
    suspend fun createConversation(providerId: String, modelName: String): Conversation
    suspend fun updateConversationWorkspace(id: String, workspace: com.flowchat.app.domain.workspace.WorkspaceLocation?) {
        error("Workspace settings are unavailable.")
    }
    suspend fun updateConversationSettings(
        id: String,
        assistantName: String,
        assistantAvatarPath: String?,
        showAvatars: Boolean,
        enableThinking: Boolean,
        systemPrompt: String,
        temperature: Double,
        topP: Double,
        maxTokens: Int?,
        thinkingEffort: com.flowchat.app.domain.model.ThinkingEffort = com.flowchat.app.domain.model.ThinkingEffort.Auto
    )
    suspend fun updateThinkingSettings(id: String, enabled: Boolean, effort: com.flowchat.app.domain.model.ThinkingEffort)
    suspend fun updateConversationPresetId(id: String, presetId: String?) {}
    suspend fun clearPresetReferences(presetId: String) {}
    suspend fun updateConversationModel(id: String, providerId: String, modelName: String)
    suspend fun updateConversationTitle(id: String, title: String)
    /** Only stores an automatic title when the current title still matches, without changing recency. */
    suspend fun replaceTitleIfUnchanged(id: String, expected: String, title: String): Boolean = false
    suspend fun appendMessage(
        conversationId: String,
        role: MessageRole,
        content: String,
        status: MessageStatus,
        modelName: String?,
        attachmentName: String? = null,
        attachmentText: String? = null,
        attachmentImagePath: String? = null,
        attachmentMimeType: String? = null,
        additionalAttachments: List<MessageAttachment> = emptyList()
    ): Message
    suspend fun updateMessage(
        id: String,
        content: String,
        status: MessageStatus,
        reasoningContent: String = "",
        reasoningDurationMillis: Long? = null,
        replyPhase: com.flowchat.app.domain.model.ReplyPhase? = null
    )
    suspend fun updateMessageBlocks(id: String, blocks: List<MessageBlock>) {}
    suspend fun updateMessageWithBlocks(
        id: String,
        content: String,
        status: MessageStatus,
        reasoningContent: String = "",
        reasoningDurationMillis: Long? = null,
        replyPhase: com.flowchat.app.domain.model.ReplyPhase? = null,
        blocks: List<MessageBlock>? = null
    ) {
        updateMessage(id, content, status, reasoningContent, reasoningDurationMillis, replyPhase)
        if (blocks != null) updateMessageBlocks(id, blocks)
    }
    suspend fun markMessageFailed(id: String, error: String)
    suspend fun deleteConversation(id: String)
    suspend fun deleteConversation(id: String, reviewedOutputs: Set<String>) = deleteConversation(id)
}
