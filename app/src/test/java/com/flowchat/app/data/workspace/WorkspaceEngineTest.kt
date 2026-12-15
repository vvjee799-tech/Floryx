package com.flowchat.app.data.workspace

import com.flowchat.app.domain.workspace.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkspaceEngineTest {
    @get:Rule val temporary = TemporaryFolder()
    private val phone by lazy { temporary.newFolder("phone") }
    private val commands by lazy { temporary.newFolder("commands") }
    private val journals by lazy { temporary.newFolder("journals") }
    private val access by lazy { FakeFiles(phone) }
    private val location = WorkspaceLocation("content://test/tree/project", "测试项目", "Documents/测试项目")
    private fun engine() = WorkspaceEngine(access, commands, journals)
    private fun source(path: String, text: String) = File(phone, path).apply { parentFile?.mkdirs(); writeText(text) }
    private fun staged(owner: String, path: String) = File(commands, "$owner/phone/${location.key}/$path")
    private fun fails(block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertNotNull("Expected rejection", error)
        assertFalse(error is AssertionError)
    }

    @Test fun textEditsVerifyRevisionsAndPreserveConcurrentChanges() {
        val original = source("中文/资料 空格.txt", "原始资料")
        val engine = engine()
        val read = engine.read(location, "中文/资料 空格.txt")
        assertEquals("原始资料", read.text)
        assertEquals(64, read.revision.length)
        original.writeText("其他应用的新内容")
        val result = engine.write("chat1", location, "中文/资料 空格.txt", "Floryx 修改", read.revision)
        assertTrue(result.conflict)
        assertEquals("其他应用的新内容", original.readText())
        assertEquals("Floryx 修改", File(phone, result.path).readText())
        assertTrue(engine.pending("chat1").isEmpty())
    }

    @Test fun successfulEditUsesOriginalPathAndMissingRevisionCreatesCopy() {
        val file = source("file.txt", "old")
        val engine = engine()
        val result = engine.write("chat1", location, "file.txt", "new", engine.read(location, "file.txt").revision)
        assertEquals("file.txt", result.path)
        assertFalse(result.conflict)
        assertEquals("new", file.readText())
        val copy = engine.write("chat1", location, "file.txt", "without revision", null)
        assertTrue(copy.conflict)
        assertEquals("new", file.readText())
    }

    @Test fun commandImportsAndDeclaredOutputsSurviveEngineRecreation() {
        source("inputs/中文.txt", "input")
        var engine = engine()
        engine.importFiles("chat1", location, listOf("inputs/中文.txt"))
        assertEquals("input", staged("chat1", "inputs/中文.txt").readText())
        engine.prepareOutputs("chat1", location, listOf("results/输出.txt"))
        staged("chat1", "results/输出.txt").writeText("result")
        engine = engine()
        assertEquals("results/输出.txt", engine.pending("chat1").single().path)
        val saved = engine.publishFiles("chat1", location, listOf("results/输出.txt")).single()
        assertFalse(saved.conflict)
        assertEquals("result", File(phone, saved.path).readText())
        assertTrue(engine.pending("chat1").isEmpty())
    }

    @Test fun failedSaveRetainsActualBytesAndRetriesToOriginalBindingAfterRestart() {
        val engine = engine()
        access.failWrites = true
        fails { engine.write("chat1", location, "result.txt", "retained result", null) }
        val restored = engine()
        val pending = restored.pending("chat1").single()
        assertEquals(location, pending.location)
        assertNotNull(pending.error)
        assertTrue(restored.pending("chat2").isEmpty())
        fails { restored.publishPending("chat2", pending.localPath) }
        access.failWrites = false
        restored.publishPending("chat1", pending.localPath)
        assertEquals("retained result", File(phone, "result.txt").readText())
    }

    @Test fun partialReplacementLeavesOriginalAndLocalResultIntactAcrossRestart() {
        val original = source("original.txt", "complete original")
        val first = engine()
        access.failHalfway = true
        fails { first.write("chat1", location, "original.txt", "complete result", first.read(location, "original.txt").revision) }
        assertEquals("complete original", original.readText())
        val restarted = engine()
        val pending = restarted.pending("chat1").single()
        assertEquals("complete result", File(commands, "chat1/${pending.localPath}").readText())
        access.failHalfway = false
        assertEquals("original.txt", restarted.publishPending("chat1", pending.localPath).path)
        assertEquals("complete result", original.readText())
    }

    @Test fun createOnlyProviderKeepsOriginalAndReusesConflictCopyAfterLostConfirmation() {
        val original = source("original.txt", "complete original")
        val first = engine()
        access.canReplace = false
        access.loseConfirmation = true
        fails { first.write("chat1", location, "original.txt", "complete result", first.read(location, "original.txt").revision) }
        val copy = phone.listFiles()!!.single { it != original }
        assertEquals("complete result", copy.readText())
        original.writeText("external edit")
        access.loseConfirmation = false
        val restarted = engine()
        val pendingPath = restarted.pending("chat1").single().localPath
        val saved = restarted.publishPending("chat1", pendingPath)
        assertTrue(saved.conflict)
        assertEquals(copy.name, saved.path)
        assertEquals(saved, engine().publishPending("chat1", pendingPath))
        assertEquals("external edit", original.readText())
        assertEquals(2, phone.listFiles()!!.size)
    }

    @Test fun editBetweenInitialReadAndAtomicCommitIsSavedAsConflict() {
        val original = source("original.txt", "original")
        val first = engine()
        access.beforeReplace = { original.writeText("external edit") }
        val saved = first.write("chat1", location, original.name, "result", first.read(location, original.name).revision)
        assertTrue(saved.conflict)
        assertEquals("external edit", original.readText())
        assertEquals("result", File(phone, saved.path).readText())
    }

    @Test fun cancellationLeavesRegisteredOutputsAvailableWithoutPublishingPartialFiles() {
        val engine = engine()
        engine.prepareOutputs("chat1", location, listOf("partial.txt"))
        staged("chat1", "partial.txt").writeText("partial")
        assertFalse(File(phone, "partial.txt").exists())
        assertEquals(1, engine().pending("chat1").size)
        staged("chat1", "partial.txt").appendText(" complete")
        engine().publishFiles("chat1", location, listOf("partial.txt"))
        assertEquals("partial complete", File(phone, "partial.txt").readText())
    }

    @Test fun differentConversationsNeverShareExecutionCopiesAndDetectPublishConflict() {
        source("input.txt", "same original")
        val engine = engine()
        for (owner in listOf("a", "b")) {
            engine.importFiles(owner, location, listOf("input.txt"))
            engine.prepareOutputs(owner, location, listOf("input.txt"))
            staged(owner, "input.txt").writeText(owner)
        }
        engine.publishFiles("a", location, listOf("input.txt"))
        val result = engine.publishFiles("b", location, listOf("input.txt")).single()
        assertTrue(result.conflict)
        assertEquals("a", File(phone, "input.txt").readText())
        assertEquals("b", File(phone, result.path).readText())
    }

    @Test fun unimportedOutputsNeverOverwriteExistingPhoneFiles() {
        source("existing.txt", "phone")
        val engine = engine()
        engine.executionDirectory("a", location)
        staged("a", "existing.txt").writeText("local")
        val result = engine.publishFiles("a", location, listOf("existing.txt")).single()
        assertTrue(result.conflict)
        assertEquals("phone", File(phone, "existing.txt").readText())
    }

    @Test fun reimportDoesNotDiscardUnsavedCommandChanges() {
        source("file.txt", "phone")
        val engine = engine()
        engine.importFiles("a", location, listOf("file.txt"))
        staged("a", "file.txt").writeText("unsaved")
        fails { engine.importFiles("a", location, listOf("file.txt")) }
        assertEquals("unsaved", staged("a", "file.txt").readText())
    }

    private fun saveConflictingImport(): File {
        val original = source("file.txt", "original")
        val engine = engine()
        engine.importFiles("a", location, listOf("file.txt"))
        staged("a", "file.txt").writeText("command edit")
        original.writeText("phone edit")
        val saved = engine.publishFiles("a", location, listOf("file.txt")).single()
        assertTrue(saved.conflict)
        return File(phone, saved.path)
    }

    @Test fun reimportAfterRestartAcceptsUnchangedConflictCopy() {
        val copy = saveConflictingImport()
        val restarted = engine()
        assertTrue(restarted.unsavedOutputs("a").isEmpty())
        restarted.importFiles("a", location, listOf("file.txt"))
        assertEquals("phone edit", staged("a", "file.txt").readText())
        assertEquals("command edit", copy.readText())
        assertTrue(engine().unsavedOutputs("a").isEmpty())
    }

    @Test fun reimportAfterRestartProtectsEditsBackToPreConflictBaseline() {
        val copy = saveConflictingImport()
        staged("a", "file.txt").writeText("original")
        val restarted = engine()
        assertEquals("file.txt", restarted.unsavedOutputs("a").single().path)
        assertThrows(IllegalStateException::class.java) { restarted.importFiles("a", location, listOf("file.txt")) }
        assertEquals("original", staged("a", "file.txt").readText())
        assertEquals("phone edit", File(phone, "file.txt").readText())
        assertEquals("command edit", copy.readText())
    }

    @Test fun reimportWhileConflictCopyIsPendingRequiresIdenticalBytes() {
        saveConflictingImport()
        engine().prepareOutputs("a", location, listOf("file.txt"))
        assertThrows(IllegalStateException::class.java) { engine().importFiles("a", location, listOf("file.txt")) }
        assertEquals("command edit", staged("a", "file.txt").readText())
        source("file.txt", "command edit")
        engine().importFiles("a", location, listOf("file.txt"))
        assertTrue(engine().pending("a").isEmpty())
    }

    @Test fun deletionReviewIncludesModifiedImportsAndUndeclaredWorkspaceOutputs() {
        val first = engine()
        source("input.txt", "phone original")
        first.importFiles("a", location, listOf("input.txt"))
        staged("a", "input.txt").writeText("edited import")
        staged("a", "undeclared.txt").writeText("generated result")
        first.executionDirectory("b", location)
        staged("b", "other.txt").writeText("other chat")

        val restarted = engine()
        val outputs = restarted.unsavedOutputs("a")
        assertEquals(setOf("input.txt", "undeclared.txt"), outputs.map { it.path }.toSet())
        restarted.saveOutput("a", outputs.single { it.path == "undeclared.txt" })
        assertEquals("generated result", File(phone, "undeclared.txt").readText())
        assertEquals(listOf("input.txt"), restarted.unsavedOutputs("a").map { it.path })
        assertEquals("phone original", File(phone, "input.txt").readText())
        assertEquals("other chat", staged("b", "other.txt").readText())
    }

    @Test fun revokedAndReadOnlyAccessAreReportedWithoutFallback() {
        source("file.txt", "readable")
        val engine = engine()
        access.permission = WorkspaceAccess.ReadOnly
        assertEquals("readable", engine.read(location, "file.txt").text)
        fails { engine.write("a", location, "new.txt", "denied", null) }
        access.permission = WorkspaceAccess.Unavailable
        fails { engine.read(location, "file.txt") }
        assertFalse(File(phone, "new.txt").exists())
    }

    @Test fun traversalInvalidOwnersAndBinaryTextAreRejected() {
        for (path in listOf("../outside", "/sdcard/file", "a/../file", "a//file", "a\\file", "content:uri", "a/./file", "a/\u0000")) {
            fails { WorkspacePaths.relative(path) }
        }
        fails { engine().executionDirectory("../a", location) }
        source("binary", "a\u0000b")
        fails { engine().read(location, "binary") }
        source("large", "x".repeat(WorkspaceEngine.TextLimit + 1))
        fails { engine().read(location, "large") }
    }

    @Test fun listingPaginatesAndRenamingChecksOriginalRevision() {
        repeat(55) { source("file$it.txt", "$it") }
        val engine = engine()
        val first = engine.list(location)
        assertEquals(50, first.files.size)
        assertEquals(50, first.nextOffset)
        val second = engine.list(location, offset = first.nextOffset!!)
        assertEquals(5, second.files.size)
        assertNull(second.nextOffset)
        val revision = engine.read(location, "file0.txt").revision
        engine.rename(location, "file0.txt", "改名.txt", revision)
        assertEquals("0", File(phone, "改名.txt").readText())
        fails { engine.rename(location, "file1.txt", "改名.txt", revision) }
    }

    @Test fun deletedDestinationIsTreatedAsConcurrentChange() {
        val source = source("file.txt", "old")
        val engine = engine()
        val read = engine.read(location, "file.txt")
        source.delete()
        val result = engine.write("a", location, "file.txt", "new", read.revision)
        assertTrue(result.conflict)
        assertFalse(source.exists())
    }

    private class FakeFiles(private val root: File) : WorkspaceFileAccess {
        var permission = WorkspaceAccess.ReadWrite
        var failWrites = false
        var failHalfway = false
        var canReplace = true
        var loseConfirmation = false
        var beforeReplace: (() -> Unit)? = null
        override fun status(location: WorkspaceLocation) = WorkspaceStatus(permission)
        override fun list(location: WorkspaceLocation, path: String, offset: Int, limit: Int): WorkspacePage {
            val all = (if (path.isEmpty()) root else File(root, path)).listFiles()!!.sortedBy { it.name }
            return WorkspacePage(all.drop(offset).take(limit).map { WorkspaceFile(it.name, it.name, it.isDirectory, it.length(), it.lastModified()) },
                (offset + limit).takeIf { it < all.size })
        }
        override fun read(location: WorkspaceLocation, path: String, maxBytes: Int) = File(root, path).inputStream().use { BoundedWorkspaceIo.read(it, maxBytes) }
        override fun stat(location: WorkspaceLocation, path: String): WorkspaceSource {
            val file = File(root, path)
            check(file.isFile)
            return WorkspaceSource(path, file.length(), file.lastModified(), "text/plain", "${file.length()}:${file.lastModified()}", "size_mtime_weak")
        }
        override fun openRead(location: WorkspaceLocation, path: String, byteOffset: Long, checkCancelled: () -> Unit): WorkspaceInput {
            checkCancelled()
            return WorkspaceInput(File(root, path).inputStream().apply { channel.position(byteOffset) }, "seek")
        }
        override fun exists(location: WorkspaceLocation, path: String) = File(root, path).exists()
        override fun write(location: WorkspaceLocation, path: String, bytes: ByteArray) {
            check(!failWrites) { "Simulated save failure" }
            val target = File(root, path)
            target.parentFile?.mkdirs()
            java.nio.file.Files.write(target.toPath(), bytes, java.nio.file.StandardOpenOption.CREATE_NEW)
            check(!loseConfirmation) { "Simulated lost save confirmation" }
        }
        override fun replaceIfUnchanged(location: WorkspaceLocation, path: String, expectedRevision: String, bytes: ByteArray): Boolean {
            if (!canReplace) return false
            val target = File(root, path)
            beforeReplace?.invoke()
            if (WorkspacePaths.digest(target.readBytes()) != expectedRevision) return false
            val temporary = File.createTempFile("staging", null, target.parentFile)
            try {
                temporary.writeBytes(if (failHalfway) bytes.copyOf(bytes.size / 2) else bytes)
                check(!failHalfway && !failWrites) { "Simulated interrupted staging write" }
                java.nio.file.Files.move(temporary.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } finally { temporary.delete() }
            return true
        }
        override fun rename(location: WorkspaceLocation, path: String, newName: String): String {
            val source = File(root, path)
            val destination = File(source.parentFile, newName)
            check(!destination.exists() && source.renameTo(destination))
            return destination.relativeTo(root).invariantSeparatorsPath
        }
    }
}
