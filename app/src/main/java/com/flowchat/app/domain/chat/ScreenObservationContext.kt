package com.flowchat.app.domain.chat

import com.flowchat.app.domain.device.DeviceActionOutcome
import com.flowchat.app.domain.device.DeviceToolResult
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ScreenControlContext

/** Reference exact repeated passive rows within an active native tool chain, without editing evidence. */
object ScreenObservationContext {
    fun capture(result: DeviceToolResult?, content: String, sourceMessageId: String): ScreenControlContext? {
        val screen = result?.screen ?: return null
        // Failures/unknown effects retain their entire original content. Images are managed separately.
        if (!result.success || result.errorCode != null || result.imageErrorCode != null ||
            result.actionOutcome in setOf(DeviceActionOutcome.Unverified, DeviceActionOutcome.NotDispatched) ||
            screen.sensitive || screen.observationErrorCode != null || screen.geometry == null) return null
        val elements = screen.elements.take(160)
        if (elements.isEmpty()) return null
        val rows = elements.map { it.asModelLine() }
        val block = rows.joinToString("\n")
        val screenText = screen.asToolContent()
        val start = content.indexOf(screenText)
        val rowStart = screenText.indexOf("\n$block")
        if (start < 0 || start != content.lastIndexOf(screenText) || rowStart < 0) return null
        val offset = start + rowStart + 1
        return ScreenControlContext(sourceMessageId, screen.screenId,
            listOf(screen.packageName, screen.activityName, screen.windowId, screen.geometry,
                screen.elementQuery, screen.observationScope, screen.observationRootPath).toString(),
            content.substring(0, offset), rows, elements.map { it.index },
            elements.indices.filter { index -> elements[index].let {
                !it.clickable && !it.editable && !it.scrollable && !it.focused && !it.selected &&
                    it.checked == null && it.range == null && it.collection == null && it.collectionItem == null &&
                    it.textSelectionStart == null && it.textSelectionEnd == null &&
                    // OriginOS TextViews expose set_selection even when they are not editable.
                    it.supportedActions.all { action -> action == "show_on_screen" || action == "set_selection" }
            } }.toSet(), content.substring(offset + block.length), result.screenImage != null)
    }

    // Keep the first pair's full reference stable. Subsequent historical screens can
    // point back to it instead of rewriting the whole chain on every new observation.
    // Recompute from retained sources so compaction cannot leave dangling references.
    fun referenceRepeatedControls(request: ChatRequest): ChatRequest {
        val scopes = request.messages.indices.filter { i ->
            val message = request.messages[i]
            message.role == "tool" && message.screenControls != null
        }.groupBy { request.messages[it].screenControls!!.scopeKey }
        if (scopes.isEmpty()) return request
        val projected = request.messages.toMutableList()
        for (indices in scopes.values) {
            var anchor = indices.getOrElse(1) { indices.first() }
            for (index in indices) {
                val message = request.messages[index]
                val source = message.screenControls!!
                val original = source.originalContent
                val preview = if (index == anchor || index == indices.last()) original else {
                    val reference = request.messages[anchor].screenControls!!
                    compact(source, reference, original) ?: original.also {
                        // An unrelated full preview is a better candidate for subsequent rows.
                        if (index > anchor) anchor = index
                    }
                }
                val content = if (source.hasScreenImage && message.images.isEmpty() && message.screenImageId == null)
                    preview + ScreenVisionContext.OmittedImageNotice else preview
                if (message.content != content) projected[index] = message.copy(content = content)
            }
        }
        return request.copy(messages = projected)
    }

    private fun compact(source: ScreenControlContext, reference: ScreenControlContext, original: String): String? {
        val referenceRows = reference.passiveRows.map { reference.rows[it] }.toSet()
        val omitted = source.passiveRows.filter { source.rows[it] in referenceRows }.toSet()
        if (omitted.isEmpty()) return null
        val marker = "[Historical observation: ${omitted.size} identical passive control rows are shown verbatim " +
            "in observation screen_id=${reference.screenId}, source_message_id=${reference.sourceMessageId}. " +
            "Referenced control_indices=${indexRanges(omitted.map { source.controlIndices[it] })}. " +
            "Only repeated rows are referenced; this does not prove unchanged pages, missing controls, or action effects. " +
            "Use read_task_history with message_ids=[\"${source.sourceMessageId}\"] for original stored evidence, " +
            "or observe_screen for current targets. Never act using historical indices.]"
        val firstOmitted = omitted.min()
        val rows = source.rows.mapIndexedNotNull { row, value ->
            if (row == firstOmitted) marker else value.takeIf { row !in omitted }
        }
        val compact = source.prefix + rows.joinToString("\n") + source.suffix
        return compact.takeIf { it.length + 256 < original.length }
    }

    private fun indexRanges(indices: List<Int>): String {
        val ranges = mutableListOf<IntRange>()
        for (index in indices.sorted()) {
            val last = ranges.lastOrNull()
            if (last != null && last.last + 1 == index) ranges[ranges.lastIndex] = last.first..index
            else ranges += index..index
        }
        return ranges.joinToString(",") { if (it.first == it.last) "${it.first}" else "${it.first}..${it.last}" }
    }
}
