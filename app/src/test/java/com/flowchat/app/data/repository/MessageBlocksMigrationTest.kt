package com.flowchat.app.data.repository

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.flowchat.app.data.db.FlowChatDatabase
import com.flowchat.app.data.db.MIGRATION_19_20
import com.flowchat.app.domain.chat.CheckpointCodec
import com.flowchat.app.domain.chat.ContextNote
import com.flowchat.app.domain.chat.TaskCheckpoint
import com.flowchat.app.domain.chat.TaskRecovery
import com.flowchat.app.domain.chat.TaskSummary
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.model.ReplyPhase
import com.flowchat.app.domain.model.ToolStepStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MessageBlocksMigrationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun migratesVersion19To20PreservesCheckpointsAndProvidesReadTimeBlockFallback() = runTest {
        val dbName = "message-blocks-v19.db"
        context.deleteDatabase(dbName)
        createVersion19(dbName)

        var database = Room.databaseBuilder(context, FlowChatDatabase::class.java, dbName)
            .addMigrations(MIGRATION_19_20)
            .allowMainThreadQueries()
            .build()
        try {
            val sqlite = database.openHelper.writableDatabase
            assertEquals(20, sqlite.version)
            val cols = sqlite.query("PRAGMA table_info(`messages`)").use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            assertTrue("blocksJson" in cols)

            val repo = RoomChatRepository(database.conversationDao(), database.messageDao())
            val history = repo.getMessages("c1")
            assertEquals(3, history.size)
            val legacyAssistant = history.first { it.id == "m2" }
            assertTrue(legacyAssistant.blocks.isEmpty())
            val resolvedAssistant = legacyAssistant.resolvedBlocks()
            assertEquals(2, resolvedAssistant.size)
            assertEquals("旧思考", (resolvedAssistant[0] as MessageBlock.Thinking).text)
            assertEquals(1800L, resolvedAssistant[0].let { (it as MessageBlock.Thinking).durationMillis })
            assertTrue((resolvedAssistant[0] as MessageBlock.Thinking).isClosed)
            assertEquals("旧回复", (resolvedAssistant[1] as MessageBlock.Text).text)

            val legacyTool = history.first { it.id == "m3" }
            val resolvedTool = legacyTool.resolvedBlocks()
            assertEquals(1, resolvedTool.size)
            assertEquals("open_app:原子笔记", (resolvedTool[0] as MessageBlock.ToolStep).toolName)
            assertEquals(ToolStepStatus.Success, (resolvedTool[0] as MessageBlock.ToolStep).status)

            val checkpoint = requireNotNull(repo.getContextCheckpoint("c1"))
            assertTrue(checkpoint.matches(history))

            // Write new message with interleaved blocks and verify round-trip across reopen
            val created = repo.appendMessage("c1", MessageRole.Assistant, "", MessageStatus.Streaming, "deepseek-v4")
            val interleaved = listOf(
                MessageBlock.Thinking("${created.id}:think:0", "第一轮思考", 900L, isClosed = true),
                MessageBlock.ToolStep("${created.id}:tool:1", "call-1", "open_app", "未能打开「不存在」", "No match", ToolStepStatus.Failed, 100L, 200L),
                MessageBlock.Thinking("${created.id}:think:2", "第二轮思考", 600L, isClosed = true),
                MessageBlock.Text("${created.id}:text:3", "已改用原子笔记。", ReplyPhase.Answer)
            )
            repo.updateMessageWithBlocks(created.id, "已改用原子笔记。", MessageStatus.Complete, "第一轮思考\n\n第二轮思考", 1500L, ReplyPhase.Answer, interleaved)

            // Also persist an interrupted Running step in a new user turn to verify TaskRecovery closes it on recovery
            repo.appendMessage("c1", MessageRole.User, "继续执行", MessageStatus.Sent, null)
            val interrupted = repo.appendMessage("c1", MessageRole.Assistant, "", MessageStatus.Streaming, "deepseek-v4")
            repo.updateMessageBlocks(
                interrupted.id,
                listOf(MessageBlock.ToolStep("${interrupted.id}:tool:0", "call-2", "tap_ui_element", "正在点击「保存」…", status = ToolStepStatus.Running))
            )

            database.close()
            database = Room.databaseBuilder(context, FlowChatDatabase::class.java, dbName)
                .addMigrations(MIGRATION_19_20)
                .allowMainThreadQueries()
                .build()
            val reopenedRepo = RoomChatRepository(database.conversationDao(), database.messageDao())
            val loadedInterleaved = reopenedRepo.getMessages("c1").first { it.id == created.id }
            assertEquals(interleaved, loadedInterleaved.blocks)
            assertEquals(interleaved, loadedInterleaved.resolvedBlocks())

            reopenedRepo.recoverInterruptedTasks()
            val recovered = reopenedRepo.getMessages("c1").first { it.id == interrupted.id }
            assertEquals(MessageStatus.Stopped, recovered.status)
            assertEquals(ToolStepStatus.Cancelled, recovered.blocks.filterIsInstance<MessageBlock.ToolStep>().single().status)
            assertTrue(TaskRecovery.canResume(reopenedRepo.getMessages("c1")))
            assertNull(reopenedRepo.getMessages("c1").first { it.id == "m1" }.blocks.firstOrNull())
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    private fun createVersion19(name: String) {
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(19) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE providers (id TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, baseUrl TEXT NOT NULL, defaultModel TEXT NOT NULL, customHeadersJson TEXT NOT NULL, apiKeyAlias TEXT, isEnabled INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, conversationModelsJson TEXT DEFAULT NULL)")
                        db.execSQL("CREATE TABLE conversations (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, providerId TEXT NOT NULL, modelName TEXT NOT NULL, assistantName TEXT NOT NULL, assistantAvatarPath TEXT, showAvatars INTEGER NOT NULL, enableThinking INTEGER NOT NULL, systemPrompt TEXT NOT NULL, temperature REAL NOT NULL, topP REAL NOT NULL, maxTokens INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, thinkingEffort TEXT NOT NULL DEFAULT 'auto', contextCheckpoint TEXT, workspaceJson TEXT, isPinned INTEGER NOT NULL DEFAULT 0, isArchived INTEGER NOT NULL DEFAULT 0, presetId TEXT DEFAULT NULL)")
                        db.execSQL("CREATE INDEX index_conversations_providerId ON conversations(providerId)")
                        db.execSQL("CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, attachmentName TEXT, attachmentText TEXT, reasoningContent TEXT NOT NULL, reasoningDurationMillis INTEGER NOT NULL, status TEXT NOT NULL, modelName TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, attachmentImagePath TEXT, attachmentMimeType TEXT, replyPhase TEXT NOT NULL DEFAULT 'Answer', executionContext TEXT, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_messages_conversationId ON messages(conversationId)")
                        db.execSQL("CREATE INDEX index_messages_conversationId_createdAt ON messages(conversationId, createdAt)")
                        db.execSQL("CREATE TABLE usage_records (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, model TEXT NOT NULL, createdAt INTEGER NOT NULL, inputTokens INTEGER, outputTokens INTEGER, cacheHitTokens INTEGER, costLowNanos INTEGER, costHighNanos INTEGER, pricingVersion TEXT NOT NULL, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_usage_records_conversationId ON usage_records(conversationId)")
                        db.execSQL("CREATE TABLE task_runs (id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, instruction TEXT NOT NULL, modelName TEXT NOT NULL, state TEXT NOT NULL, startedAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, assistantMessageId TEXT, metadataJson TEXT, FOREIGN KEY(conversationId) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX index_task_runs_conversationId ON task_runs(conversationId)")
                        db.execSQL("CREATE INDEX index_task_runs_state ON task_runs(state)")
                        db.execSQL("CREATE TABLE conversation_presets (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, assistantName TEXT NOT NULL, assistantAvatarPath TEXT, showAvatars INTEGER NOT NULL, systemPrompt TEXT NOT NULL, maxTokens INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, sortOrder INTEGER NOT NULL DEFAULT 0, isDefault INTEGER NOT NULL DEFAULT 0)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        ).use { helper ->
            val db = helper.writableDatabase
            val u1 = com.flowchat.app.domain.model.Message("m1", "c1", MessageRole.User, "帮我记待办", status = MessageStatus.Sent, createdAt = 10, updatedAt = 10)
            val a1 = com.flowchat.app.domain.model.Message("m2", "c1", MessageRole.Assistant, "旧回复", reasoningContent = "旧思考", reasoningDurationMillis = 1800L, status = MessageStatus.Complete, createdAt = 20, updatedAt = 20)
            val t1 = com.flowchat.app.domain.model.Message("m3", "c1", MessageRole.Tool, "open_app:原子笔记\nOpened", status = MessageStatus.Complete, createdAt = 30, updatedAt = 30)
            val checkpoint = TaskCheckpoint(
                conversationId = "c1",
                throughMessageId = "m3",
                sourceHash = CheckpointCodec.fingerprint(listOf(u1, a1, t1)),
                summary = TaskSummary(ContextNote("记待办", listOf("m1"))),
                originalRequest = ContextNote("记待办", listOf("m1")),
                recentUserDirections = listOf(ContextNote("记待办", listOf("m1"))),
                interruptions = emptyList()
            )
            db.execSQL("INSERT INTO providers VALUES ('p1', 'DeepSeek', 'https://example.test', 'deepseek-chat', '{}', 'alias-1', 1, 10, 10, NULL)")
            db.execSQL("INSERT INTO conversations VALUES ('c1', 'Chat', 'p1', 'deepseek-chat', 'Assistant', NULL, 0, 1, 'Prompt', 0.7, 1.0, 2048, 20, 20, 'auto', ?, NULL, 0, 0, NULL)", arrayOf(CheckpointCodec.encode(checkpoint)))
            db.execSQL("INSERT INTO messages VALUES ('m1', 'c1', 'User', '帮我记待办', NULL, NULL, '', 0, 'Sent', NULL, 10, 10, NULL, NULL, 'Answer', NULL)")
            db.execSQL("INSERT INTO messages VALUES ('m2', 'c1', 'Assistant', '旧回复', NULL, NULL, '旧思考', 1800, 'Complete', NULL, 20, 20, NULL, NULL, 'Answer', NULL)")
            db.execSQL("INSERT INTO messages VALUES ('m3', 'c1', 'Tool', 'open_app:原子笔记\nOpened', NULL, NULL, '', 0, 'Complete', NULL, 30, 30, NULL, NULL, 'Answer', NULL)")
        }
    }
}
