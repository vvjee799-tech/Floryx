package com.flowchat.app.presentation.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

/** One editor, one current copy. All transitions run on the UI thread, outside the IO block. */
internal class AvatarLoadState(initialPath: String?) {
    class Request(val fromPicker: Boolean)

    val path = mutableStateOf(initialPath)
    var editedSincePreset by mutableStateOf(false)
    var failed by mutableStateOf(false)
        private set
    private var pending by mutableStateOf<Request?>(null)
    val loading get() = pending != null
    private var awaitingPicker = false

    fun openPicker() {
        awaitingPicker = true
    }

    fun pickerResult(hasContent: Boolean): Request? {
        if (!awaitingPicker) return null
        awaitingPicker = false
        if (!hasContent) return null
        failed = false
        return Request(fromPicker = true).also { pending = it }
    }

    fun selectPreset(hasAvatar: Boolean): Request? {
        awaitingPicker = false
        editedSincePreset = false
        failed = false
        if (!hasAvatar) path.value = null
        pending = if (hasAvatar) Request(fromPicker = false) else null
        return pending
    }

    fun finish(request: Request, copiedPath: String?) {
        if (pending !== request) return
        pending = null
        if (request.fromPicker && copiedPath == null) {
            failed = true
            return
        }
        path.value = copiedPath
        editedSincePreset = request.fromPicker
    }

    companion object {
        // A picker may return after recreation, but its predecessor's IO job cannot resume.
        val Saver = listSaver<AvatarLoadState, Any?>(
            save = { listOf(it.path.value, it.editedSincePreset, it.awaitingPicker) },
            restore = { saved ->
                AvatarLoadState(saved[0] as String?).apply {
                    editedSincePreset = saved[1] as Boolean
                    awaitingPicker = saved[2] as Boolean
                }
            }
        )
    }
}
