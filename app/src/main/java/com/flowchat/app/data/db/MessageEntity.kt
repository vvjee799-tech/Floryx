package com.flowchat.app.data.db

import androidx.room.ColumnInfo
import com.flowchat.app.domain.model.ReplyPhase
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageAttachment
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.flowchat.app.domain.model.MessageBlocksCodec
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId"), Index(value = ["conversationId", "createdAt"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val attachmentName: String?,
    val attachmentText: String?,
    val reasoningContent: String,
    val reasoningDurationMillis: Long,
    val status: String,
    val modelName: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val attachmentImagePath: String? = null,
    val attachmentMimeType: String? = null,
    @ColumnInfo(defaultValue = "'Answer'") val replyPhase: String = ReplyPhase.Answer.name,
    val executionContext: String? = null,
    val blocksJson: String? = null
)

// A multipart message uses the existing searchable attachment payload. Single attachments
// retain their original representation, including legacy image paths and shared text.
private const val MultipartMime = "application/vnd.floryx.attachments+json"
private val attachmentJson = Json { ignoreUnknownKeys = true }

fun MessageEntity.toDomain(): Message {
    val parts = attachmentText?.takeIf { attachmentMimeType == MultipartMime && it.isNotBlank() }?.let { raw ->
        runCatching { attachmentJson.decodeFromString<List<MessageAttachment>>(raw) }.getOrDefault(emptyList())
    }.orEmpty()
    val first = parts.firstOrNull()
    return Message(
        id = id,
        conversationId = conversationId,
        role = MessageRole.valueOf(role),
        content = content,
        attachmentName = first?.name ?: attachmentName,
        attachmentText = if (first != null) first.text else attachmentText,
        reasoningContent = reasoningContent,
        reasoningDurationMillis = reasoningDurationMillis,
        status = MessageStatus.valueOf(status),
        modelName = modelName,
        createdAt = createdAt,
        updatedAt = updatedAt,
        attachmentImagePath = if (first != null) first.imagePath else attachmentImagePath,
        attachmentMimeType = if (first != null) first.mimeType else attachmentMimeType,
        additionalAttachments = parts.drop(1),
        replyPhase = runCatching { ReplyPhase.valueOf(replyPhase) }.getOrDefault(ReplyPhase.Answer),
        executionContext = executionContext,
        blocks = MessageBlocksCodec.decode(blocksJson)
    )
}

fun Message.toEntity(): MessageEntity {
    val normalizedSingle = additionalAttachments.singleOrNull()
        ?.takeIf { attachmentName == null && attachmentText == null && attachmentImagePath == null }
    return MessageEntity(
        id = id,
        conversationId = conversationId,
        role = role.name,
        content = content,
        attachmentName = if (attachments.size > 1) attachmentName ?: attachments.first().name else normalizedSingle?.name ?: attachmentName,
        attachmentText = if (attachments.size > 1) attachmentJson.encodeToString(attachments) else normalizedSingle?.text ?: attachmentText,
        reasoningContent = reasoningContent,
        reasoningDurationMillis = reasoningDurationMillis,
        status = status.name,
        modelName = modelName,
        createdAt = createdAt,
        updatedAt = updatedAt,
        attachmentImagePath = if (attachments.size > 1) null else normalizedSingle?.imagePath ?: attachmentImagePath,
        attachmentMimeType = if (attachments.size > 1) MultipartMime else normalizedSingle?.mimeType ?: attachmentMimeType,
        replyPhase = replyPhase.name,
        executionContext = executionContext,
        blocksJson = MessageBlocksCodec.encode(blocks)
    )
}
