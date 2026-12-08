package com.flowchat.app.domain.model

import java.util.UUID

/**
 * Reusable conversation settings preset applied inside ConversationSettingsScreen.
 */
data class ConversationPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val assistantName: String = "",
    val assistantAvatarPath: String? = null,
    val showAvatars: Boolean = false,
    val systemPrompt: String = "",
    val maxTokens: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val sortOrder: Int = 0,
    val isDefault: Boolean = false
)
