package com.flowchat.app.data.workspace

import com.flowchat.app.domain.workspace.*

/** Document access is separate from transfer state so both can be verified without a device. */
interface WorkspaceFileAccess {
    fun status(location: WorkspaceLocation): WorkspaceStatus
    fun list(location: WorkspaceLocation, path: String, offset: Int, limit: Int): WorkspacePage
    fun read(location: WorkspaceLocation, path: String, maxBytes: Int): ByteArray
    fun stat(location: WorkspaceLocation, path: String): WorkspaceSource
    /** The caller closes the source. Implementations report seek versus bounded streaming skip honestly. */
    fun openRead(location: WorkspaceLocation, path: String, byteOffset: Long, checkCancelled: () -> Unit): WorkspaceInput
    fun exists(location: WorkspaceLocation, path: String): Boolean
    /** Creates a new file. An existing destination must never be opened for writing. */
    fun write(location: WorkspaceLocation, path: String, bytes: ByteArray)
    fun publishNew(location: WorkspaceLocation, path: String, bytes: ByteArray, stagingId: String) = write(location, path, bytes)
    /** Only sources with atomic conditional replacement may implement this. False leaves the source untouched. */
    fun replaceIfUnchanged(location: WorkspaceLocation, path: String, expectedRevision: String, bytes: ByteArray): Boolean = false
    fun rename(location: WorkspaceLocation, path: String, newName: String): String
}
