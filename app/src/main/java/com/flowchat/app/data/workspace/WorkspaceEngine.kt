package com.flowchat.app.data.workspace

import com.flowchat.app.domain.workspace.*
import java.io.File
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Explicit, bounded transfers. Nothing recursively mirrors a user's entire folder. */
class WorkspaceEngine(private val files: WorkspaceFileAccess, private val commandRoot: File, private val journalRoot: File) {
    private val reader = WorkspaceReader(files)
    @Serializable private data class Tracked(val transfer: WorkspacePending, val pending: Boolean = false,
        val destination: String? = null, val outputRevision: String? = null, val stagingId: String? = null)
    @Serializable private data class Journal(val entries: List<Tracked> = emptyList(),
        val locations: List<WorkspaceLocation> = emptyList())
    private val json = Json { ignoreUnknownKeys = true }

    fun status(location: WorkspaceLocation) = files.status(location)
    fun list(location: WorkspaceLocation, path: String = "", offset: Int = 0, limit: Int = 50): WorkspacePage {
        readable(location)
        return files.list(location, WorkspacePaths.relative(path, true), offset, limit)
    }
    fun read(location: WorkspaceLocation, path: String): WorkspaceText {
        readable(location)
        val bytes = files.read(location, WorkspacePaths.relative(path), TextLimit)
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
        require('\u0000' !in text) { "This is a binary file. Use workspace_read byte_offset/max_bytes to inspect its bytes." }
        return WorkspaceText(text, WorkspacePaths.digest(bytes), bytes.size)
    }

    fun metadata(location: WorkspaceLocation, path: String): WorkspaceSource {
        readable(location)
        return reader.source(location, path)
    }
    fun readRange(location: WorkspaceLocation, path: String, byteOffset: Long = 0, maxBytes: Int = 4096,
        expectedVersion: String? = null, checkCancelled: () -> Unit = {}): WorkspaceRange {
        readable(location)
        return reader.range(location, path, byteOffset, maxBytes, expectedVersion, checkCancelled)
    }
    fun search(location: WorkspaceLocation, path: String, query: String, byteOffset: Long = 0,
        maxScanBytes: Int = 1024 * 1024, maxResults: Int = 8, expectedVersion: String? = null,
        checkCancelled: () -> Unit = {}): WorkspaceSearch {
        readable(location)
        return reader.search(location, path, query, byteOffset, maxScanBytes, maxResults, expectedVersion, checkCancelled)
    }
    fun inspectionHints(location: WorkspaceLocation, path: String, expectedVersion: String?, checkCancelled: () -> Unit): WorkspaceInspectionHints {
        readable(location)
        return reader.inspectionHints(location, path, expected = expectedVersion, checkCancelled = checkCancelled)
    }

    fun importedFiles(owner: String, location: WorkspaceLocation, paths: List<String>): List<Pair<String, Long>> = paths.map {
        val normalized = WorkspacePaths.relative(it)
        normalized to WorkspacePaths.within(ownerRoot(owner), stagedPath(location, normalized)).length()
    }

    @Synchronized fun executionDirectory(owner: String, location: WorkspaceLocation): String {
        val folder = WorkspacePaths.within(ownerRoot(owner), "phone/${location.key}")
        check(folder.isDirectory || folder.mkdirs()) { "Could not prepare the command workspace." }
        val journal = load(owner)
        if (journal.locations.none { it.key == location.key }) store(owner, journal.entries, journal.locations + location)
        return "/workspace/phone/${location.key}"
    }

    /** Does not create/import/publish files, including when the directory is absent. */
    internal fun executionAccess(owner: String, location: WorkspaceLocation): WorkspaceFileAccess =
        ExecutionWorkspaceFileAccess(File(File(commandRoot.canonicalFile, WorkspacePaths.owner(owner)), "phone/${location.key}"), commandRoot.canonicalFile)

    @Synchronized fun importFiles(owner: String, location: WorkspaceLocation, paths: List<String>): List<String> {
        readable(location)
        require(paths.size in 1..32) { "Choose between 1 and 32 files per transfer." }
        executionDirectory(owner, location)
        var total = 0L
        val imported = mutableListOf<String>()
        for (path in paths.distinct()) {
            val normalized = WorkspacePaths.relative(path)
            val bytes = files.read(location, normalized, FileLimit)
            total += bytes.size
            require(total <= BatchLimit) { "The transfer exceeds 64 MiB. Import fewer files." }
            val localPath = stagedPath(location, normalized)
            val target = WorkspacePaths.within(ownerRoot(owner), localPath)
            val entries = load(owner).entries.toMutableList()
            val previous = entries.firstOrNull { it.transfer.localPath == localPath }
            if (target.exists()) {
                val digest = localDigest(target)
                val saved = previous != null && !previous.pending &&
                    digest == (previous.outputRevision ?: previous.transfer.baseline)
                check(digest == WorkspacePaths.digest(bytes) || saved) {
                    "Unsaved command changes exist for $normalized. Save them before importing again."
                }
            }
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
            entries.removeAll { it.transfer.localPath == localPath }
            entries += Tracked(WorkspacePending(location, normalized, WorkspacePaths.digest(bytes), localPath))
            store(owner, entries)
            imported += normalized
        }
        return imported
    }

    /** Register destinations before a command starts, so cancellation/restart cannot lose their identity. */
    @Synchronized fun prepareOutputs(owner: String, location: WorkspaceLocation, paths: List<String>) {
        require(paths.size <= 32) { "Choose at most 32 output files." }
        if (paths.isNotEmpty()) writable(location)
        executionDirectory(owner, location)
        val entries = load(owner).entries.toMutableList()
        for (path in paths.distinct()) {
            val normalized = WorkspacePaths.relative(path)
            val localPath = stagedPath(location, normalized)
            val previous = entries.firstOrNull { it.transfer.localPath == localPath }
            val baseline = if (previous != null) previous.transfer.baseline else remoteDigest(location, normalized)
            entries.removeAll { it.transfer.localPath == localPath }
            entries += previous?.copy(pending = true) ?: Tracked(WorkspacePending(location, normalized, baseline, localPath), pending = true)
            WorkspacePaths.within(ownerRoot(owner), localPath).parentFile?.mkdirs()
        }
        store(owner, entries)
    }

    @Synchronized fun write(owner: String, location: WorkspaceLocation, path: String, text: String, expectedRevision: String?): WorkspaceSave {
        writable(location)
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= TextLimit) { "Text is limited to 256 KiB; use a command for larger files." }
        val normalized = WorkspacePaths.relative(path)
        val localPath = "pending/${UUID.randomUUID()}"
        val target = WorkspacePaths.within(ownerRoot(owner), localPath)
        target.parentFile?.mkdirs()
        target.outputStream().use { output -> output.write(bytes); output.fd.sync() }
        val transfer = WorkspacePending(location, normalized, expectedRevision, localPath)
        store(owner, load(owner).entries + Tracked(transfer, true))
        return publishPending(owner, localPath)
    }

    @Synchronized fun publishFiles(owner: String, location: WorkspaceLocation, paths: List<String>): List<WorkspaceSave> {
        validatePublishBatch(owner, location, paths)
        val results = mutableListOf<WorkspaceSave>()
        var total = 0L
        for (path in paths.distinct()) {
            val normalized = WorkspacePaths.relative(path)
            val localPath = stagedPath(location, normalized)
            val local = WorkspacePaths.within(ownerRoot(owner), localPath)
            check(local.isFile) { "Output file does not exist: $normalized" }
            total += local.length()
            require(total <= BatchLimit) { "The transfer exceeds 64 MiB. Save fewer files." }
            val entries = load(owner).entries.toMutableList()
            val old = entries.firstOrNull { it.transfer.localPath == localPath }
            entries.removeAll { it.transfer.localPath == localPath }
            entries += old?.copy(pending = true) ?: Tracked(WorkspacePending(location, normalized, null, localPath), true)
            store(owner, entries)
            results += publishPending(owner, localPath)
        }
        return results
    }

    @Synchronized fun validatePublishBatch(owner: String, location: WorkspaceLocation, paths: List<String>) {
        require(paths.size in 1..32) { "Choose between 1 and 32 output files." }
        var total = 0L
        for (path in paths.distinct()) {
            val local = WorkspacePaths.within(ownerRoot(owner), stagedPath(location, path))
            check(local.isFile) { "Output file does not exist: $path" }
            require(local.length() <= FileLimit) { "The file exceeds the transfer size limit: $path" }
            total += local.length()
            require(total <= BatchLimit) { "The transfer exceeds 64 MiB. Save fewer files." }
        }
    }

    @Synchronized fun publishPending(owner: String, localPath: String): WorkspaceSave {
        val entries = load(owner).entries.toMutableList()
        val index = entries.indexOfFirst { it.transfer.localPath == localPath }
        check(index >= 0) { "No pending output was found." }
        val entry = entries[index]
        val transfer = entry.transfer
        if (!hasUnsavedOutput(owner, entry)) {
            val destination = checkNotNull(entry.destination) { "No pending output was found." }
            val revision = checkNotNull(entry.outputRevision) { "No saved output was found." }
            check(remoteDigest(transfer.location, destination) == revision) { "The saved copy has changed." }
            return WorkspaceSave(destination, revision, destination != transfer.path, transfer.location.name)
        }
        try {
            writable(transfer.location)
            val local = WorkspacePaths.within(ownerRoot(owner), transfer.localPath)
            check(local.isFile) { "The command has not created this output file." }
            val bytes = local.inputStream().use { BoundedWorkspaceIo.read(it, FileLimit) }
            val digest = WorkspacePaths.digest(bytes)
            var destination = entries[index].destination?.takeIf { entries[index].outputRevision == digest }
            var current = remoteDigest(transfer.location, destination ?: transfer.path)
            fun plan(path: String): String {
                val stagingId = entries[index].stagingId?.takeIf { entries[index].outputRevision == digest }
                    ?: UUID.randomUUID().toString()
                entries[index] = entries[index].copy(destination = path, outputRevision = digest, stagingId = stagingId, pending = true)
                store(owner, entries)
                return stagingId
            }
            // Record the intended path before publishing, so a lost confirmation can be retried without creating another copy.
            if (destination == null || destination == transfer.path) {
                destination = transfer.path
                if (current != digest) {
                    val stagingId = plan(transfer.path)
                    if (current == null && transfer.baseline == null) {
                        files.publishNew(transfer.location, transfer.path, bytes, stagingId)
                    } else if (current == null || current != transfer.baseline ||
                        !files.replaceIfUnchanged(transfer.location, transfer.path, current, bytes)) {
                        destination = conflictPath(transfer.path)
                        current = remoteDigest(transfer.location, destination)
                    } else current = digest
                }
            }
            if (destination != transfer.path && current != digest) {
                check(current == null) { "The reserved copy name is occupied. The local result was retained." }
                val stagingId = plan(destination)
                files.publishNew(transfer.location, destination, bytes, stagingId)
            }
            val conflict = destination != transfer.path
            check(remoteDigest(transfer.location, destination) == digest) { "The saved file could not be verified. The local result was retained." }
            entries[index] = entries[index].copy(pending = false, destination = destination, outputRevision = digest,
                transfer = transfer.copy(baseline = if (conflict) transfer.baseline else digest, error = null))
            store(owner, entries)
            return WorkspaceSave(destination, digest, conflict, transfer.location.name)
        } catch (error: Exception) {
            entries[index] = entries[index].copy(pending = true, transfer = transfer.copy(error = error.message))
            runCatching { store(owner, entries) }.exceptionOrNull()?.let(error::addSuppressed)
            throw error
        }
    }

    @Synchronized fun pending(owner: String): List<WorkspacePending> = load(owner).entries.filter {
        it.pending && runCatching { WorkspacePaths.within(ownerRoot(owner), it.transfer.localPath).isFile }.getOrDefault(false)
    }.map { it.transfer }

    @Synchronized fun unsavedOutputs(owner: String, currentLocation: WorkspaceLocation? = null): List<WorkspacePending> {
        val journal = load(owner)
        val tracked = journal.entries.map { it.transfer.localPath }.toSet()
        val results = journal.entries.filter { hasUnsavedOutput(owner, it) }.map { it.transfer }.toMutableList()
        val locations = (journal.locations + journal.entries.map { it.transfer.location } + listOfNotNull(currentLocation))
            .distinctBy { it.key }
        val root = commandRoot.canonicalFile.toPath().resolve(WorkspacePaths.owner(owner))
        for (location in locations) {
            val directory = root.resolve("phone").resolve(location.key)
            if (!Files.isDirectory(directory, NOFOLLOW_LINKS) || directory.toRealPath() != directory) continue
            Files.walk(directory).use { paths ->
                paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.forEach { file ->
                    val relative = directory.relativize(file).joinToString("/")
                    val localPath = runCatching { stagedPath(location, relative) }.getOrNull()
                    if (localPath != null && localPath !in tracked) results += WorkspacePending(location, relative, null, localPath)
                }
            }
        }
        return results
    }

    @Synchronized fun saveOutput(owner: String, output: WorkspacePending): WorkspaceSave {
        val entries = load(owner).entries
        if (entries.none { it.transfer.localPath == output.localPath }) {
            check(output.localPath == stagedPath(output.location, output.path)) { "Invalid command output path." }
            store(owner, entries + Tracked(output, pending = true))
        }
        return publishPending(owner, output.localPath)
    }

    private fun hasUnsavedOutput(owner: String, entry: Tracked): Boolean {
        val path = runCatching { WorkspacePaths.within(ownerRoot(owner), entry.transfer.localPath) }.getOrNull() ?: return false
        return path.isFile && (entry.pending || entry.transfer.localPath.startsWith("phone/") &&
            (path.length() > FileLimit || localDigest(path) != (entry.outputRevision ?: entry.transfer.baseline)))
    }

    @Synchronized fun markOwnerForDeletion(owner: String) {
        check(journalRoot.isDirectory || journalRoot.mkdirs()) { "Could not save workspace deletion state." }
        deletionMarker(owner).outputStream().use { it.fd.sync() }
    }

    @Synchronized fun ownersMarkedForDeletion(): List<String> = journalRoot.listFiles().orEmpty()
        .filter { it.name.endsWith(".deleting") }.map { it.name.removeSuffix(".deleting") }
        .filter { runCatching { WorkspacePaths.owner(it) }.isSuccess }

    @Synchronized fun finishOwnerDeletion(owner: String, conversationExists: Boolean) {
        if (!conversationExists) {
            val id = WorkspacePaths.owner(owner)
            val directory = File(commandRoot, id).toPath()
            if (Files.exists(directory, NOFOLLOW_LINKS)) {
                Files.walk(directory).use { paths ->
                    paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
            Files.deleteIfExists(File(journalRoot, "$id.json").toPath())
            Files.deleteIfExists(File(journalRoot, "$id.tmp").toPath())
        }
        Files.deleteIfExists(deletionMarker(owner).toPath())
    }

    private fun deletionMarker(owner: String) = File(journalRoot, "${WorkspacePaths.owner(owner)}.deleting")

    @Synchronized fun rename(location: WorkspaceLocation, path: String, newName: String, expectedRevision: String): String {
        writable(location)
        check(remoteDigest(location, WorkspacePaths.relative(path)) == expectedRevision) { "The file changed. Read it again before renaming." }
        return files.rename(location, path, newName)
    }

    private fun ownerRoot(owner: String): File = File(commandRoot, WorkspacePaths.owner(owner)).apply { mkdirs() }
    private fun stagedPath(location: WorkspaceLocation, path: String) = "phone/${location.key}/${WorkspacePaths.relative(path)}"
    private fun readable(location: WorkspaceLocation) {
        check(files.status(location).access in setOf(WorkspaceAccess.ReadOnly, WorkspaceAccess.ReadWrite)) {
            "The workspace is unavailable. Select the folder again in Settings > Workspace."
        }
    }
    private fun writable(location: WorkspaceLocation) {
        check(files.status(location).access == WorkspaceAccess.ReadWrite) { "The workspace is not writable. Select the folder again in Settings > Workspace." }
    }
    private fun remoteDigest(location: WorkspaceLocation, path: String): String? =
        if (files.exists(location, path)) WorkspacePaths.digest(files.read(location, path, FileLimit)) else null
    private fun localDigest(file: File) = WorkspacePaths.digest(file.inputStream().use { BoundedWorkspaceIo.read(it, FileLimit) })
    private fun conflictPath(path: String): String {
        val name = path.substringAfterLast('/')
        val suffix = " (Floryx ${UUID.randomUUID().toString().take(8)})"
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val changed = name.take(dot) + suffix + name.substring(dot)
        return path.substringBeforeLast('/', "").let { if (it.isEmpty()) changed else "$it/$changed" }
    }
    private fun load(owner: String): Journal {
        val file = File(journalRoot, "${WorkspacePaths.owner(owner)}.json")
        return if (!file.exists()) Journal() else json.decodeFromString<Journal>(file.readText())
    }
    private fun store(owner: String, entries: List<Tracked>, locations: List<WorkspaceLocation> = load(owner).locations) {
        check(journalRoot.isDirectory || journalRoot.mkdirs()) { "Could not save workspace transfer state." }
        val target = File(journalRoot, "${WorkspacePaths.owner(owner)}.json")
        val temporary = File(journalRoot, "${WorkspacePaths.owner(owner)}.tmp")
        temporary.outputStream().use { output -> output.write(json.encodeToString(Journal(entries, locations)).toByteArray()); output.fd.sync() }
        try {
            java.nio.file.Files.move(temporary.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(temporary.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val TextLimit = 256 * 1024
        const val FileLimit = 20 * 1024 * 1024
        const val BatchLimit = 64L * 1024 * 1024
    }
}

internal object BoundedWorkspaceIo {
    fun read(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            require(output.size().toLong() + size <= limit) { "The file exceeds the transfer size limit." }
            output.write(buffer, 0, size)
        }
        return output.toByteArray()
    }
}
