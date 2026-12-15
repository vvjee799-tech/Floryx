package com.flowchat.app.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.flowchat.app.data.db.FlowChatDatabase
import com.flowchat.app.data.db.MIGRATION_17_18
import com.flowchat.app.data.db.MIGRATION_18_19
import com.flowchat.app.data.db.MIGRATION_19_20
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConversationPresetMigrationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val legacyTables = listOf("providers", "conversations", "messages", "usage_records", "task_runs")

    @Test
    fun version17MigratesTo19PreservingExistingRowsAndCreatingPresetTable() = runTest {
        val dbName = "preset-v17.db"
        val before = createVersion17(dbName)
        val database = open(dbName)
        try {
            val sqlite = database.openHelper.writableDatabase
            assertEquals(20, sqlite.version)
            assertEquals(before, snapshot(sqlite, excludePresetId = true))
            assertEquals(
                setOf(
                    "id",
                    "name",
                    "assistantName",
                    "assistantAvatarPath",
                    "showAvatars",
                    "systemPrompt",
                    "maxTokens",
                    "createdAt",
                    "updatedAt",
                    "sortOrder",
                    "isDefault"
                ),
                columns(sqlite, "conversation_presets")
            )
            assertTrue(columns(sqlite, "conversations").contains("presetId"))
            sqlite.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            assertTrue(database.conversationPresetDao().observePresets().first().isEmpty())
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun version18MigratesTo19PreservingExistingPresetsAndConversations() = runTest {
        val dbName = "preset-v18.db"
        createVersion18(dbName)
        val database = openFrom18(dbName)
        try {
            val sqlite = database.openHelper.writableDatabase
            assertEquals(20, sqlite.version)
            val chatRepo = RoomChatRepository(database.conversationDao(), database.messageDao())
            val presetRepo = RoomConversationPresetRepository(database.conversationPresetDao(), null)
            val migratedChat = requireNotNull(chatRepo.getConversation("c1"))
            assertNull(migratedChat.presetId)
            val migratedPreset = requireNotNull(presetRepo.getPreset("p1-preset"))
            assertEquals("Existing Preset", migratedPreset.name)
            assertEquals(0, migratedPreset.sortOrder)
            assertFalse(migratedPreset.isDefault)
            sqlite.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun presetRepositoryCrudDefaultFusionReorderAndConversationPresetPersistence() = runTest {
        val dbName = "preset-crud.db"
        val tempRoot = File(context.cacheDir, "preset-avatar-test-${System.nanoTime()}").apply { mkdirs() }
        val sourceDir = File(tempRoot, "assistant_avatars").apply { mkdirs() }
        val presetDir = File(tempRoot, "preset_avatars")
        var database = open(dbName)
        try {
            val repository = RoomConversationPresetRepository(database.conversationPresetDao(), presetDir)
            val chatRepo = RoomChatRepository(database.conversationDao(), database.messageDao())
            val sourceAvatar = File(sourceDir, "chat-avatar.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val replacementAvatar = File(sourceDir, "chat-avatar-2.jpg").apply { writeBytes(byteArrayOf(5, 6, 7, 8)) }

            val first = repository.savePreset(
                name = "  代码审查搭档  ",
                assistantName = "Code Reviewer",
                assistantAvatarPath = sourceAvatar.absolutePath,
                showAvatars = true,
                systemPrompt = "Review edge cases first.",
                maxTokens = 4096
            )
            assertEquals("代码审查搭档", first.name)
            assertNotNull(first.assistantAvatarPath)
            assertNotEquals(sourceAvatar.absolutePath, first.assistantAvatarPath)
            val firstPresetAvatar = File(requireNotNull(first.assistantAvatarPath))
            assertTrue(firstPresetAvatar.isFile)
            assertEquals(presetDir.canonicalFile, firstPresetAvatar.canonicalFile.parentFile)

            // Deleting the original conversation avatar must not break the preset copy.
            assertTrue(sourceAvatar.delete())
            assertTrue(firstPresetAvatar.isFile)

            val second = repository.savePreset(
                name = "英文邮件润色",
                assistantName = "Email Helper",
                assistantAvatarPath = null,
                showAvatars = false,
                systemPrompt = "Polish emails.",
                maxTokens = 2048
            )

            // Reorder regular presets
            repository.reorderPresets(listOf(second.id, first.id))
            assertEquals(listOf(second.id, first.id), repository.observePresets().first().map { it.id })

            // Fuse first into default; second remains in regular list
            repository.setDefaultPreset(first.id)
            assertEquals(first.id, repository.getDefaultPreset()?.id)
            assertEquals(listOf(first.id, second.id), repository.observePresets().first().map { it.id })

            // Fuse second into default; old default (first) pops back to front of regular list
            repository.setDefaultPreset(second.id)
            assertEquals(second.id, repository.getDefaultPreset()?.id)
            assertEquals(listOf(second.id, first.id), repository.observePresets().first().map { it.id })

            // Unset default (double-tap pop out); second stays at index 0 of regular presets
            repository.setDefaultPreset(null)
            assertNull(repository.getDefaultPreset())
            assertEquals(listOf(second.id, first.id), repository.observePresets().first().map { it.id })

            // Bind presetId to a conversation and persist across reopen
            val conv = chatRepo.createConversation("p1", "deepseek-chat")
            chatRepo.updateConversationPresetId(conv.id, first.id)
            assertEquals(first.id, chatRepo.getConversation(conv.id)?.presetId)

            // Reopen database to verify persistence across process restarts.
            database.close()
            database = open(dbName)
            val reopenedRepo = RoomConversationPresetRepository(database.conversationPresetDao(), presetDir)
            val reopenedChatRepo = RoomChatRepository(database.conversationDao(), database.messageDao())
            assertEquals(first.id, reopenedChatRepo.getConversation(conv.id)?.presetId)

            // Updating with a new avatar replaces and deletes the old managed copy.
            val updated = reopenedRepo.savePreset(
                name = "代码审查 Pro",
                assistantName = "Code Reviewer",
                assistantAvatarPath = replacementAvatar.absolutePath,
                showAvatars = false,
                systemPrompt = "Updated prompt",
                maxTokens = null,
                updatePresetId = first.id
            )
            assertEquals(first.id, updated.id)
            assertEquals("代码审查 Pro", updated.name)
            assertFalse(firstPresetAvatar.exists())
            val secondPresetAvatar = File(requireNotNull(updated.assistantAvatarPath))
            assertTrue(secondPresetAvatar.isFile)

            reopenedRepo.deletePreset(updated.id)
            reopenedChatRepo.clearPresetReferences(updated.id)
            assertNull(reopenedRepo.getPreset(updated.id))
            assertNull(reopenedChatRepo.getConversation(conv.id)?.presetId)
            assertFalse(secondPresetAvatar.exists())
            assertTrue(replacementAvatar.isFile)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun failedDefaultSwitchClearAndReorderRollBackEveryPreset() = runTest {
        val database = Room.inMemoryDatabaseBuilder(context, FlowChatDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = database.conversationPresetDao()
            val repository = RoomConversationPresetRepository(dao)
            for (id in listOf("a", "b", "c")) {
                repository.savePreset(id, "Assistant", null, false, "", null, idOverride = id)
            }
            repository.setDefaultPreset("a")
            val before = dao.getPresetsOnce()
            repository.setDefaultPreset("missing")
            assertEquals(before, dao.getPresetsOnce())

            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL(
                "CREATE TRIGGER fail_sort BEFORE UPDATE OF sortOrder ON conversation_presets " +
                    "WHEN NEW.sortOrder = 1 BEGIN SELECT RAISE(ABORT, 'sort failed'); END"
            )
            assertNotNull(runCatching { repository.setDefaultPreset("c") }.exceptionOrNull())
            assertEquals(before, dao.getPresetsOnce())
            assertNotNull(runCatching { repository.setDefaultPreset(null) }.exceptionOrNull())
            assertEquals(before, dao.getPresetsOnce())
            assertNotNull(runCatching { repository.reorderPresets(listOf("c", "b")) }.exceptionOrNull())
            assertEquals(before, dao.getPresetsOnce())

            sqlite.execSQL("DROP TRIGGER fail_sort")
            repository.setDefaultPreset("c")
            assertEquals("c", repository.getDefaultPreset()?.id)
            repository.setDefaultPreset(null)
            assertNull(repository.getDefaultPreset())
            assertEquals(listOf("c", "a", "b"), dao.getPresetsOnce().map { it.id })
        } finally {
            database.close()
        }
    }

    @Test
    fun interruptedMigration17To19RollsBackAndRetriesCleanly() = runTest {
        val dbName = "preset-tx.db"
        val before = createVersion17(dbName)
        var reached = false
        val failingMigration = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_17_18.migrate(db)
                reached = true
                throw IllegalStateException("Simulated failure during 17->18 migration")
            }
        }
        val failedDb = open(dbName, failingMigration)
        try {
            val failure = runCatching { failedDb.openHelper.writableDatabase }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue(reached)
        } finally {
            failedDb.close()
        }
        try {
            version17Helper(dbName).use { helper ->
                val sqlite = helper.writableDatabase
                assertEquals(17, sqlite.version)
                assertEquals(before, snapshot(sqlite, excludePresetId = true))
            }
            val retried = open(dbName)
            try {
                assertEquals(20, retried.openHelper.writableDatabase.version)
                assertEquals(before, snapshot(retried.openHelper.writableDatabase, excludePresetId = true))
            } finally {
                retried.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    private fun open(name: String, migration17To18: Migration = MIGRATION_17_18): FlowChatDatabase =
        Room.databaseBuilder(context, FlowChatDatabase::class.java, name)
            .addMigrations(migration17To18, MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()

    private fun openFrom18(name: String): FlowChatDatabase =
        Room.databaseBuilder(context, FlowChatDatabase::class.java, name)
            .addMigrations(MIGRATION_18_19, MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()

    private fun version17Helper(name: String): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(17) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE providers (id TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, baseUrl TEXT NOT NULL, defaultModel TEXT NOT NULL, customHeadersJson TEXT NOT NULL, apiKeyAlias TEXT, isEnabled INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, conversationModelsJson TEXT DEFAULT NULL)")
                        db.execSQL("CREATE TABLE conversations (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, providerId TEXT NOT NULL, modelName TEXT NOT NULL, assistantName TEXT NOT NULL, assistantAvatarPath TEXT, showAvatars INTEGER NOT NULL, enableThinking INTEGER NOT NULL, systemPrompt TEXT NOT NULL, temperature REAL NOT NULL, topP REAL NOT NULL, maxTokens INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, thinkingEffort TEXT NOT NULL DEFAULT 'auto', contextCheckpoint TEXT, workspaceJson TEXT, isPinned INTEGER NOT NULL DEFAULT 0, isArchived INTEGER NOT NULL DEFAULT 0)")
                        db.execSQL("CREATE INDEX index_conversations_providerId ON conversations(providerId)")
                        db.execSQL("CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, attachmentName TEXT, attachmentText TEXT, reasoningContent TEXT NOT NULL, reasoningDurationMillis INTEGER NOT NULL, status TEXT NOT NULL, modelName TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, attachmentImagePath TEXT, attachmentMimeType TEXT, replyPhase TEXT NOT NULL DEFAULT 'Answer', executionContext TEXT, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_messages_conversationId ON messages(conversationId)")
                        db.execSQL("CREATE INDEX index_messages_conversationId_createdAt ON messages(conversationId, createdAt)")
                        db.execSQL("CREATE TABLE usage_records (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, model TEXT NOT NULL, createdAt INTEGER NOT NULL, inputTokens INTEGER, outputTokens INTEGER, cacheHitTokens INTEGER, costLowNanos INTEGER, costHighNanos INTEGER, pricingVersion TEXT NOT NULL, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_usage_records_conversationId ON usage_records(conversationId)")
                        db.execSQL("CREATE TABLE task_runs (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, instruction TEXT NOT NULL, modelName TEXT NOT NULL, state TEXT NOT NULL, startedAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, assistantMessageId TEXT, metadataJson TEXT, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_task_runs_conversationId ON task_runs(conversationId)")
                        db.execSQL("CREATE INDEX index_task_runs_state ON task_runs(state)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        error("Version-17 fixture must not run onUpgrade: $oldVersion -> $newVersion")
                    }
                })
                .build()
        )

    private fun createVersion17(name: String): Map<String, List<Map<String, String?>>> =
        version17Helper(name).use { helper ->
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO providers VALUES ('p1', 'DeepSeek', 'https://example.test', 'deepseek-chat', '{}', 'alias-1', 1, 10, 10, NULL)")
            db.execSQL("INSERT INTO conversations VALUES ('c1', 'Chat', 'p1', 'deepseek-chat', 'Assistant', NULL, 0, 1, 'Prompt', 0.7, 1.0, 2048, 20, 20, 'auto', NULL, NULL, 0, 0)")
            db.execSQL("INSERT INTO messages VALUES ('m1', 'c1', 'User', 'Hello', NULL, NULL, '', 0, 'Sent', NULL, 30, 30, NULL, NULL, 'Answer', NULL)")
            db.execSQL("INSERT INTO usage_records VALUES ('u1', 'c1', 'deepseek-chat', 40, 10, 20, 0, 1, 2, 'v1')")
            db.execSQL("INSERT INTO task_runs VALUES ('t1', 'c1', 'Run', 'deepseek-chat', 'Completed', 50, 50, 'm1', NULL)")
            snapshot(db, excludePresetId = true)
        }

    private fun createVersion18(name: String) {
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(18) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE providers (id TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, baseUrl TEXT NOT NULL, defaultModel TEXT NOT NULL, customHeadersJson TEXT NOT NULL, apiKeyAlias TEXT, isEnabled INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, conversationModelsJson TEXT DEFAULT NULL)")
                        db.execSQL("CREATE TABLE conversations (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, providerId TEXT NOT NULL, modelName TEXT NOT NULL, assistantName TEXT NOT NULL, assistantAvatarPath TEXT, showAvatars INTEGER NOT NULL, enableThinking INTEGER NOT NULL, systemPrompt TEXT NOT NULL, temperature REAL NOT NULL, topP REAL NOT NULL, maxTokens INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, thinkingEffort TEXT NOT NULL DEFAULT 'auto', contextCheckpoint TEXT, workspaceJson TEXT, isPinned INTEGER NOT NULL DEFAULT 0, isArchived INTEGER NOT NULL DEFAULT 0)")
                        db.execSQL("CREATE INDEX index_conversations_providerId ON conversations(providerId)")
                        db.execSQL("CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, attachmentName TEXT, attachmentText TEXT, reasoningContent TEXT NOT NULL, reasoningDurationMillis INTEGER NOT NULL, status TEXT NOT NULL, modelName TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, attachmentImagePath TEXT, attachmentMimeType TEXT, replyPhase TEXT NOT NULL DEFAULT 'Answer', executionContext TEXT, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_messages_conversationId ON messages(conversationId)")
                        db.execSQL("CREATE INDEX index_messages_conversationId_createdAt ON messages(conversationId, createdAt)")
                        db.execSQL("CREATE TABLE usage_records (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, model TEXT NOT NULL, createdAt INTEGER NOT NULL, inputTokens INTEGER, outputTokens INTEGER, cacheHitTokens INTEGER, costLowNanos INTEGER, costHighNanos INTEGER, pricingVersion TEXT NOT NULL, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_usage_records_conversationId ON usage_records(conversationId)")
                        db.execSQL("CREATE TABLE task_runs (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, instruction TEXT NOT NULL, modelName TEXT NOT NULL, state TEXT NOT NULL, startedAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, assistantMessageId TEXT, metadataJson TEXT, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_task_runs_conversationId ON task_runs(conversationId)")
                        db.execSQL("CREATE INDEX index_task_runs_state ON task_runs(state)")
                        db.execSQL("CREATE TABLE conversation_presets (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, assistantName TEXT NOT NULL, assistantAvatarPath TEXT, showAvatars INTEGER NOT NULL, systemPrompt TEXT NOT NULL, maxTokens INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        ).use { helper ->
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO providers VALUES ('p1', 'DeepSeek', 'https://example.test', 'deepseek-chat', '{}', 'alias-1', 1, 10, 10, NULL)")
            db.execSQL("INSERT INTO conversations VALUES ('c1', 'Chat', 'p1', 'deepseek-chat', 'Assistant', NULL, 0, 1, 'Prompt', 0.7, 1.0, 2048, 20, 20, 'auto', NULL, NULL, 0, 0)")
            db.execSQL("INSERT INTO conversation_presets VALUES ('p1-preset', 'Existing Preset', 'Helper', NULL, 1, 'Be concise.', 1024, 15, 15)")
        }
    }

    private fun columns(db: SupportSQLiteDatabase, table: String): Set<String> =
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
        }

    private fun snapshot(db: SupportSQLiteDatabase, excludePresetId: Boolean = false): Map<String, List<Map<String, String?>>> =
        legacyTables.associateWith { table ->
            db.query("SELECT * FROM `$table` ORDER BY id").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(cursor.columnNames.withIndex()
                            .filter { !(excludePresetId && ((table == "conversations" && it.value == "presetId") || (table == "messages" && it.value == "blocksJson"))) }
                            .associate { (index, column) ->
                                column to if (cursor.isNull(index)) null else cursor.getString(index)
                            })
                    }
                }
            }
        }
}
