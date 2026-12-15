package com.flowchat.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import com.flowchat.app.domain.model.ConversationPreset
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversation_presets")
data class ConversationPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val assistantName: String,
    val assistantAvatarPath: String?,
    val showAvatars: Boolean,
    val systemPrompt: String,
    val maxTokens: Int?,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    @ColumnInfo(defaultValue = "0") val isDefault: Boolean = false
)

@Dao
interface ConversationPresetDao {
    @Query("SELECT * FROM conversation_presets ORDER BY isDefault DESC, sortOrder ASC, updatedAt DESC, id ASC")
    fun observePresets(): Flow<List<ConversationPresetEntity>>

    @Query("SELECT * FROM conversation_presets ORDER BY isDefault DESC, sortOrder ASC, updatedAt DESC, id ASC")
    suspend fun getPresetsOnce(): List<ConversationPresetEntity>

    @Query("SELECT * FROM conversation_presets WHERE id = :id LIMIT 1")
    suspend fun getPreset(id: String): ConversationPresetEntity?

    @Query("SELECT * FROM conversation_presets WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultPreset(): ConversationPresetEntity?

    @Query("SELECT MAX(sortOrder) FROM conversation_presets")
    suspend fun maxSortOrder(): Int?

    @Query("SELECT COUNT(*) FROM conversation_presets WHERE assistantAvatarPath = :path AND id != :excludeId")
    suspend fun countAvatarReferences(path: String, excludeId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConversationPresetEntity)

    @Query("UPDATE conversation_presets SET isDefault = 0")
    suspend fun clearAllDefaults()

    @Query("UPDATE conversation_presets SET isDefault = :isDefault, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setDefault(id: String, isDefault: Boolean, updatedAt: Long)

    @Query("UPDATE conversation_presets SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Int)

    @Transaction
    suspend fun setDefaultAndReorder(id: String?, updatedAt: Long) {
        // The current default is first, so unpinning it puts it ahead of the other regular presets.
        val all = getPresetsOnce()
        if (id != null && all.none { it.id == id }) return
        clearAllDefaults()
        if (id != null) {
            setDefault(id, true, updatedAt)
        } else if (all.none { it.isDefault }) {
            return
        }
        var index = 0
        for (preset in all) {
            if (preset.id != id) updateSortOrder(preset.id, index++)
        }
    }

    @Transaction
    suspend fun reorderPresets(orderedIds: List<String>) {
        orderedIds.forEachIndexed { index, id -> updateSortOrder(id, index) }
    }

    @Query("UPDATE conversation_presets SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, name: String, updatedAt: Long)

    @Query("DELETE FROM conversation_presets WHERE id = :id")
    suspend fun delete(id: String)
}

fun ConversationPresetEntity.toDomain(): ConversationPreset = ConversationPreset(
    id = id,
    name = name,
    assistantName = assistantName,
    assistantAvatarPath = assistantAvatarPath,
    showAvatars = showAvatars,
    systemPrompt = systemPrompt,
    maxTokens = maxTokens,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sortOrder = sortOrder,
    isDefault = isDefault
)

fun ConversationPreset.toEntity(): ConversationPresetEntity = ConversationPresetEntity(
    id = id,
    name = name,
    assistantName = assistantName,
    assistantAvatarPath = assistantAvatarPath,
    showAvatars = showAvatars,
    systemPrompt = systemPrompt,
    maxTokens = maxTokens,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sortOrder = sortOrder,
    isDefault = isDefault
)
