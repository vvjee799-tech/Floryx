package com.flowchat.app.data.workspace

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.flowchat.app.data.db.FlowChatDatabase
import com.flowchat.app.data.preferences.AppSettings
import com.flowchat.app.data.preferences.AppSettingsStore
import com.flowchat.app.data.repository.RoomChatRepository
import com.flowchat.app.domain.repository.WorkspaceOutputsChanged
import com.flowchat.app.domain.workspace.WorkspaceLocation
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspacePersistenceTest {
    @Test fun roomDeletionRequiresReviewAndCleansOnlyThatConversationsWorkspace() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FlowChatDatabase::class.java).allowMainThreadQueries().build()
        val workspaces = WorkspaceManager(context)
        val repository = RoomChatRepository(database.conversationDao(), database.messageDao(), workspaceManager = workspaces)
        val first = repository.createConversation("test", "model")
        val other = repository.createConversation("test", "model")
        val commands = File(context.filesDir, "terminal/workspaces")
        val transfers = File(context.filesDir, "workspace-transfers").apply { mkdirs() }
        fun output(id: String) = File(commands, "$id/pending/result.txt")
        fun journal(id: String) = File(transfers, "$id.json")
        val original = File(context.cacheDir, "workspace-original-${first.id}.txt").apply { writeText("authorized original") }
        try {
            for (id in listOf(first.id, other.id)) {
                output(id).apply { parentFile?.mkdirs(); writeText("result for $id") }
                journal(id).writeText("""{"entries":[{"pending":true,"transfer":{"location":{"treeUri":"content://test/tree/original","name":"Original"},"path":"result.txt","baseline":null,"localPath":"pending/result.txt"}}]}""")
            }
            assertEquals(1, workspaces.unsavedOutputs(first.id).size)
            val rejected = runCatching { repository.deleteConversation(first.id, emptySet()) }.exceptionOrNull()
            assertTrue(rejected is WorkspaceOutputsChanged)
            assertNotNull(repository.getConversation(first.id))
            assertEquals("result for ${first.id}", output(first.id).readText())

            repository.deleteConversation(first.id, setOf("pending/result.txt"))
            assertNull(repository.getConversation(first.id))
            assertFalse(File(commands, first.id).exists())
            assertFalse(journal(first.id).exists())
            assertEquals("authorized original", original.readText())
            assertNotNull(repository.getConversation(other.id))
            assertEquals("result for ${other.id}", output(other.id).readText())
            assertTrue(journal(other.id).isFile)

            // Restart after the DB commit but before the filesystem cleanup.
            File(transfers, "${other.id}.deleting").createNewFile()
            database.conversationDao().delete(other.id)
            RoomChatRepository(database.conversationDao(), database.messageDao(), workspaceManager = WorkspaceManager(context))
                .recoverInterruptedTasks()
            assertFalse(File(commands, other.id).exists())
            assertFalse(journal(other.id).exists())
            assertFalse(File(transfers, "${other.id}.deleting").exists())
            assertEquals("authorized original", original.readText())
        } finally {
            original.delete()
            for (id in listOf(first.id, other.id)) {
                File(commands, id).deleteRecursively()
                journal(id).delete()
                File(transfers, "$id.deleting").delete()
            }
            database.close()
        }
    }

    @Test fun defaultsAreCopiedAtCreationAndExistingChatsKeepTheirBinding() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FlowChatDatabase::class.java).allowMainThreadQueries().build()
        try {
            val first = WorkspaceLocation("content://test/tree/a", "A")
            val second = WorkspaceLocation("content://test/tree/b", "B")
            val settings = AppSettingsStore(AppSettings(defaultWorkspace = first))
            val repository = RoomChatRepository(database.conversationDao(), database.messageDao(), appSettingsStore = settings)
            val chatA = repository.createConversation("p", "model")
            settings.setDefaultWorkspace(second)
            val chatB = repository.createConversation("p", "model")
            assertEquals(first, repository.getConversation(chatA.id)!!.workspace)
            assertEquals(second, repository.getConversation(chatB.id)!!.workspace)
            repository.updateConversationWorkspace(chatA.id, null)
            assertNull(repository.getConversation(chatA.id)!!.workspace)
            assertEquals(second, repository.getConversation(chatB.id)!!.workspace)
            assertEquals(second, settings.state.value.defaultWorkspace)
        } finally { database.close() }
    }

    @Test fun defaultWorkspaceSurvivesSettingsStoreRecreation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = context.getSharedPreferences("app_controls", Context.MODE_PRIVATE)
        val original = preferences.getString("default_workspace", null)
        try {
            val selected = WorkspaceLocation("content://test/tree/中文", "中文项目", "Documents/中文项目")
            AppSettingsStore(context).setDefaultWorkspace(selected)
            assertEquals(selected, AppSettingsStore(context).state.value.defaultWorkspace)
            AppSettingsStore(context).setDefaultWorkspace(null)
            assertNull(AppSettingsStore(context).state.value.defaultWorkspace)
        } finally { preferences.edit().putString("default_workspace", original).commit() }
    }
}
