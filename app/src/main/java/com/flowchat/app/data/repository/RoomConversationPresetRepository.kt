package com.flowchat.app.data.repository

import android.content.Context
import com.flowchat.app.data.db.ConversationPresetDao
import com.flowchat.app.data.db.ConversationPresetEntity
import com.flowchat.app.data.db.toDomain
import com.flowchat.app.domain.model.ConversationPreset
import com.flowchat.app.domain.repository.ConversationPresetRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class RoomConversationPresetRepository internal constructor(
    private val presetDao: ConversationPresetDao,
    private val avatarDirectory: File? = null
) : ConversationPresetRepository {
    private val mutationMutex = Mutex()

    @Inject
    constructor(
        presetDao: ConversationPresetDao,
        @ApplicationContext context: Context
    ) : this(presetDao, File(context.filesDir, PresetAvatarsDir))

    override fun observePresets(): Flow<List<ConversationPreset>> =
        presetDao.observePresets().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getPreset(id: String): ConversationPreset? =
        presetDao.getPreset(id)?.toDomain()

    override suspend fun getDefaultPreset(): ConversationPreset? =
        presetDao.getDefaultPreset()?.toDomain()

    override suspend fun savePreset(
        name: String,
        assistantName: String,
        assistantAvatarPath: String?,
        showAvatars: Boolean,
        systemPrompt: String,
        maxTokens: Int?,
        updatePresetId: String?,
        idOverride: String?
    ): ConversationPreset = withContext(Dispatchers.IO) {
        mutationMutex.withLock {
            val cleanName = name.trim()
            require(cleanName.isNotEmpty()) { "Preset name cannot be blank" }
            val existing = updatePresetId?.let { presetDao.getPreset(it) }
            val id = existing?.id ?: idOverride?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val resolvedAvatarPath = resolveAvatarPath(
                requestedPath = assistantAvatarPath,
                existingPath = existing?.assistantAvatarPath
            )
            val sortOrder = existing?.sortOrder ?: ((presetDao.maxSortOrder() ?: -1) + 1)
            val entity = ConversationPresetEntity(
                id = id,
                name = cleanName,
                assistantName = assistantName,
                assistantAvatarPath = resolvedAvatarPath,
                showAvatars = showAvatars,
                systemPrompt = systemPrompt,
                maxTokens = maxTokens,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                sortOrder = sortOrder,
                isDefault = existing?.isDefault ?: false
            )
            presetDao.upsert(entity)
            val previousAvatar = existing?.assistantAvatarPath
            if (previousAvatar != null && previousAvatar != resolvedAvatarPath) {
                deleteManagedAvatarIfUnreferenced(previousAvatar, id)
            }
            entity.toDomain()
        }
    }

    override suspend fun setDefaultPreset(id: String?): Unit = withContext(Dispatchers.IO) {
        mutationMutex.withLock {
            val all = presetDao.getPresetsOnce()
            val previousDefault = all.firstOrNull { it.isDefault }
            val now = System.currentTimeMillis()

            if (id == null) {
                presetDao.clearAllDefaults()
                if (previousDefault != null) {
                    val ordered = listOf(previousDefault) + all.filter { it.id != previousDefault.id }
                    ordered.forEachIndexed { index, preset ->
                        presetDao.updateSortOrder(preset.id, index)
                    }
                }
                return@withLock
            }

            all.firstOrNull { it.id == id } ?: return@withLock
            presetDao.clearAllDefaults()
            presetDao.setDefault(id, true, now)

            val remaining = if (previousDefault != null && previousDefault.id != id) {
                listOf(previousDefault) + all.filter { it.id != id && it.id != previousDefault.id }
            } else {
                all.filter { it.id != id }
            }
            remaining.forEachIndexed { index, preset ->
                presetDao.updateSortOrder(preset.id, index)
            }
        }
    }

    override suspend fun reorderPresets(orderedIds: List<String>): Unit = withContext(Dispatchers.IO) {
        mutationMutex.withLock {
            orderedIds.forEachIndexed { index, id ->
                presetDao.updateSortOrder(id, index)
            }
        }
    }

    override suspend fun copyPresetAvatarForConversation(
        conversationId: String,
        sourcePath: String?
    ): String? = withContext(Dispatchers.IO) {
        val cleanPath = sourcePath?.takeIf { it.isNotBlank() } ?: return@withContext null
        val source = File(cleanPath)
        if (!source.isFile) return@withContext null
        val rootDir = avatarDirectory?.parentFile ?: return@withContext null
        runCatching {
            val targetDir = File(rootDir, AssistantAvatarsDir).apply { mkdirs() }
            val extension = source.extension.takeIf { it.isNotBlank() } ?: "jpg"
            val destination = File(targetDir, "$conversationId-${UUID.randomUUID()}.$extension")
            source.copyTo(destination, overwrite = false)
            destination.absolutePath
        }.getOrNull()
    }

    override suspend fun renamePreset(id: String, name: String) {
        val cleanName = name.trim()
        if (cleanName.isNotEmpty()) {
            presetDao.rename(id, cleanName, System.currentTimeMillis())
        }
    }

    override suspend fun deletePreset(id: String): Unit = withContext(Dispatchers.IO) {
        mutationMutex.withLock {
            val existing = presetDao.getPreset(id) ?: return@withLock
            presetDao.delete(id)
            existing.assistantAvatarPath?.let { deleteManagedAvatarIfUnreferenced(it, id) }
        }
    }

    private fun resolveAvatarPath(requestedPath: String?, existingPath: String?): String? {
        val cleanPath = requestedPath?.takeIf { it.isNotBlank() } ?: return null
        val dir = avatarDirectory ?: return cleanPath
        if (existingPath != null && cleanPath == existingPath && isManagedAvatarFile(cleanPath, dir)) {
            return if (File(cleanPath).isFile) cleanPath else null
        }
        val source = File(cleanPath)
        if (!source.isFile) return null
        return runCatching {
            dir.mkdirs()
            val extension = source.extension.takeIf { it.isNotBlank() } ?: "jpg"
            val destination = File(dir, "preset-${UUID.randomUUID()}.$extension")
            source.copyTo(destination, overwrite = false)
            destination.absolutePath
        }.getOrNull()
    }

    private suspend fun deleteManagedAvatarIfUnreferenced(path: String, excludeId: String) {
        val dir = avatarDirectory ?: return
        val file = File(path)
        if (isManagedAvatarFile(path, dir) && presetDao.countAvatarReferences(path, excludeId) == 0) {
            runCatching { file.delete() }
        }
    }

    private fun isManagedAvatarFile(path: String, dir: File): Boolean =
        runCatching { File(path).canonicalFile.parentFile == dir.canonicalFile }.getOrDefault(false)

    private companion object {
        const val PresetAvatarsDir = "preset_avatars"
        const val AssistantAvatarsDir = "assistant_avatars"
    }
}
