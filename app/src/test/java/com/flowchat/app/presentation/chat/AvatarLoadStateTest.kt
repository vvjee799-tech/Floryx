package com.flowchat.app.presentation.chat

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarLoadStateTest {
    private fun AvatarLoadState.pick(): AvatarLoadState.Request {
        openPicker()
        return requireNotNull(pickerResult(hasContent = true))
    }

    private fun AvatarLoadState.checkState(
        expectedPath: String?,
        loading: Boolean = false,
        failed: Boolean = false,
        edited: Boolean = false
    ) {
        assertEquals(expectedPath, path.value)
        assertEquals(loading, this.loading)
        assertEquals(failed, this.failed)
        assertEquals(edited, editedSincePreset)
    }

    @Test fun defaultOrAvatarlessPresetDiscardsLateSuccessAndFailure() {
        for (latePath in listOf("old", null)) {
            val editor = AvatarLoadState("initial")
            val old = editor.pick()
            assertNull(editor.selectPreset(hasAvatar = false))
            editor.finish(old, latePath)
            editor.checkState(null)
        }
    }

    @Test fun pickerCannotOverwriteOrUnlockNewerPresetInEitherCompletionOrder() {
        for (latePath in listOf("old", null)) {
            for (pickerFirst in listOf(true, false)) {
                val editor = AvatarLoadState("initial")
                val old = editor.pick()
                val preset = requireNotNull(editor.selectPreset(hasAvatar = true))
                if (pickerFirst) editor.finish(old, latePath)
                editor.checkState("initial", loading = true)
                editor.finish(preset, "preset")
                if (!pickerFirst) editor.finish(old, latePath)
                editor.checkState("preset")
            }
        }
    }

    @Test fun rapidSelectionsAndFailedCopiesKeepPickerAndPresetSemantics() {
        val editor = AvatarLoadState(null)
        val first = requireNotNull(editor.selectPreset(hasAvatar = true))
        val second = requireNotNull(editor.selectPreset(hasAvatar = true))
        editor.finish(first, "outdated")
        editor.checkState(null, loading = true)
        editor.finish(second, "new")
        editor.finish(editor.pick(), "custom")
        editor.checkState("custom", edited = true)
        editor.finish(editor.pick(), null)
        editor.checkState("custom", failed = true, edited = true)
        editor.finish(requireNotNull(editor.selectPreset(hasAvatar = true)), null)
        editor.checkState(null)
    }

    @Test fun stalePickerAndPreviousConversationCannotConsumeNewRequest() {
        val old = AvatarLoadState("before")
        val editor = AvatarLoadState("after")
        editor.openPicker()
        val preset = requireNotNull(editor.selectPreset(hasAvatar = true))
        assertNull(editor.pickerResult(hasContent = true))
        editor.finish(old.pick(), "wrong")
        editor.checkState("after", loading = true)
        editor.finish(preset, "right")
        editor.checkState("right")
    }

    @Test fun pickerCanReturnAfterRecreationButCancelledAndDuplicateResultsAreIgnored() {
        val editor = AvatarLoadState(null)
        editor.finish(editor.pick(), "custom")
        editor.openPicker()
        val scope = object : SaverScope { override fun canBeSaved(value: Any) = true }
        val saved = with(AvatarLoadState.Saver) { requireNotNull(scope.save(editor)) }
        val restored = requireNotNull(AvatarLoadState.Saver.restore(saved))
        restored.checkState("custom", edited = true)
        val request = requireNotNull(restored.pickerResult(hasContent = true))
        assertNull(restored.pickerResult(hasContent = true))
        restored.finish(request, "restored")
        restored.openPicker()
        assertNull(restored.pickerResult(hasContent = false))
        assertNull(restored.pickerResult(hasContent = true))
        restored.checkState("restored", edited = true)
    }
}
