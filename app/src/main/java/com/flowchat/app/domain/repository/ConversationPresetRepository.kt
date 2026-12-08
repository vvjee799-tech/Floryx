package com.flowchat.app.domain.repository

import com.flowchat.app.domain.model.ConversationPreset
import kotlinx.coroutines.flow.Flow

interface ConversationPresetRepository {
    fun observePresets(): Flow<List<ConversationPreset>>
    suspend fun getPreset(id: String): ConversationPreset?
    suspend fun getDefaultPreset(): ConversationPreset?
    suspend fun savePreset(
        name: String,
        assistantName: String,
        assistantAvatarPath: String?,
        showAvatars: Boolean,
        systemPrompt: String,
        maxTokens: Int?,
        updatePresetId: String? = null,
        idOverride: String? = null
    ): ConversationPreset

    suspend fun setDefaultPreset(id: String?)
    suspend fun reorderPresets(orderedIds: List<String>)
    suspend fun copyPresetAvatarForConversation(conversationId: String, sourcePath: String?): String? = null
    suspend fun renamePreset(id: String, name: String)
    suspend fun deletePreset(id: String)
}
