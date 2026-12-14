package com.flowchat.app.domain.chat

import com.flowchat.app.domain.model.ChatToolCall
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.device.DeviceScreenSnapshot
import com.flowchat.app.domain.device.DeviceUiTargetRequest
import com.flowchat.app.domain.tools.AgentToolDefinitions as Tools
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Goal evidence is separate from the existing response execution state. */
@Serializable
enum class TaskGoalStatus { Unverified, PartiallyVerified, Verified, Failed }

@Serializable
data class TaskRecoveryConcern(
    val stepId: String,
    val messageId: String,
    val tool: String,
    val argumentsSha256: String,
    val reason: String = "result_unconfirmed",
    val replayFingerprintSha256: String? = null,
    val uiTarget: RecoveryUiTarget? = null
)

@Serializable
data class RecoveryUiTarget(val app: String, val resource: String? = null, val label: String? = null) {
    fun differsFrom(other: RecoveryUiTarget): Boolean = app != other.app ||
        resource != null && other.resource != null && resource != other.resource &&
        (label == null || other.label == null || label != other.label) ||
        resource == null && other.resource == null && label != null && other.label != null && label != other.label
}

@Serializable
data class TaskRunMetadata(
    val version: Int = 1,
    val logicalTaskId: String,
    val continuedFromRunId: String? = null,
    val goalStatus: TaskGoalStatus = TaskGoalStatus.Unverified,
    val stopReason: String? = null,
    val pendingEffects: List<TaskRecoveryConcern> = emptyList(),
    // A person's decision permits remaining work; it is not independent verification of an effect.
    val acknowledgedEffects: List<TaskRecoveryConcern> = emptyList(),
    val recoveryObservationMessageId: String? = null,
    val endedByUser: Boolean = false,
    val verifiedStepCount: Int = 0,
    val toolCallCount: Int = 0,
    val budget: TaskExecutionBudgetSnapshot? = null,
    val recoveryBudget: TaskExecutionBudgetSnapshot? = null,
    val lastBudgetEvidenceRef: String? = null,
    val progressEvidenceSha256: List<String> = emptyList(),
    val progressScopeSha256: String? = null,
    val informationProgress: TaskInformationProgress = TaskInformationProgress(),
    val postconditionEvidence: List<TaskPostconditionEvidence> = emptyList(),
    val effects: List<TaskEffectRecord> = emptyList(),
    val authorization: TaskAuthorization = TaskAuthorization(),
    val pendingInput: Clarification? = null,
    val answeredInput: Clarification? = null,
    val completedEffects: List<TaskRecoveryConcern> = emptyList()
) {
    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun decode(value: String?): TaskRunMetadata? = value?.let {
            runCatching { json.decodeFromString<TaskRunMetadata>(it) }.getOrNull()?.takeIf { data -> data.version == 1 }
        }
    }
}

/** Conservative, program-enforced recovery. Unknown tools never acquire read-only status. */
object TaskRecoveryGate {
    private val json = Json { ignoreUnknownKeys = true }
    private val readOnlyTools = setOf(
        com.flowchat.app.domain.schedule.ScheduleTools.ListTasks,
        ClarificationTool.Name,
        "observe_screen", "wait_for_screen", "get_device_status", "get_device_time",
        "get_foreground_app", "get_app_usage_summary", "get_recent_app_activity", "web_search",
        "read_attachment", "read_task_history", "workspace_status", "workspace_list", "workspace_read", "workspace_stat", "workspace_search",
        "workspace_inspect_execution", "terminal_status", "read_command_output", TaskEffectRegistry.VerifyToolName,
        com.flowchat.app.domain.workspace.WorkspaceToolDefinitions.AnswerCompatibility
    )

    const val Guidance = "Check unconfirmed actions using read-only evidence before deciding what remains. " +
        "Do not repeat or replace a previous action unless its source reliably confirms it was not applied. " +
        "Use workspace_list/stat/read/search for phone originals, workspace_inspect_execution for this conversation's Linux copies, " +
        "and terminal_status/read_command_output for command identity, existing output and cleanup. Observations never rerun commands or clear unknown effects. " +
        "Continue clearly independent work and report supported findings even while prior changes remain uncertain. " +
        "Ordinary screen conditions do not establish authoritative absence or clear uncertain effects."

    fun isReadOnly(tool: String): Boolean = tool in readOnlyTools

    fun concern(stepId: String, messageId: String, call: ChatToolCall, reason: String = "result_unconfirmed") =
        TaskRecoveryConcern(stepId, messageId, call.name, fingerprint(call.arguments), reason, replayFingerprint(call.arguments))

    private val activationTools = setOf(Tools.TapUiElementToolName, Tools.TapUiTargetToolName,
        Tools.TapVisualTargetToolName, Tools.DoubleTapUiElementToolName, Tools.PerformEditorActionToolName)

    fun uiTarget(call: ChatToolCall, screen: DeviceScreenSnapshot?): RecoveryUiTarget? {
        if (call.name !in activationTools || screen == null || screen.sensitive || screen.observationErrorCode != null) return null
        val fields = runCatching { json.parseToJsonElement(call.arguments) as? JsonObject }.getOrNull() ?: return null
        if ((fields["screen_id"] as? JsonPrimitive)?.contentOrNull != screen.screenId) return null
        val node = when (call.name) {
            Tools.TapUiElementToolName, Tools.DoubleTapUiElementToolName ->
                screen.elements.singleOrNull { it.index == (fields["index"] as? JsonPrimitive)?.intOrNull }
            Tools.TapUiTargetToolName -> runCatching { DeviceUiTargetRequest.fromToolArguments(call.arguments) }.getOrNull()
                ?.let { request -> screen.elements.singleOrNull(request.target::matches) }
            else -> null
        }?.takeUnless { it.password }
        return RecoveryUiTarget(fingerprint(screen.packageName), node?.resourceId?.takeIf(String::isNotBlank)?.let(::fingerprint),
            node?.displayText?.takeIf(String::isNotBlank)?.let(::fingerprint))
    }

    fun isAcknowledgedReplay(call: ChatToolCall, effects: List<TaskRecoveryConcern>, target: RecoveryUiTarget? = null): Boolean {
        if (isReadOnly(call.name)) return false
        val matchingTools = effects.filter { it.tool == call.name || it.tool in activationTools && call.name in activationTools }
        return matchingTools.any { previous ->
            if (previous.tool in activationTools && call.name in activationTools) {
                target == null || previous.uiTarget?.differsFrom(target) != true
            } else previous.argumentsSha256 == fingerprint(call.arguments) ||
                previous.replayFingerprintSha256 == replayFingerprint(call.arguments)
        }
    }

    fun explicitlyRepeat(instruction: String): Boolean = instruction.trim().trimEnd('。', '！', '.', '!', '？', '?')
        .lowercase() in setOf("再做一次", "请再做一次", "重新做一次", "请重新做一次", "再帮我打开一次", "do it again", "please do it again",
            "repeat the task", "repeat the operation", "repeat it")

    /** Read the old turn before appending a new User, including legacy evidence. */
    fun legacyConcerns(messages: List<Message>): List<TaskRecoveryConcern> {
        val start = messages.indexOfLast { it.role == MessageRole.User }
        if (start < 0) return emptyList()
        return messages.drop(start + 1).flatMap { message ->
            val context = message.executionContext ?: return@flatMap emptyList()
            val steps = runCatching { json.decodeFromString<List<ExecutionStep>>(context) }.getOrNull()
                ?: return@flatMap listOf(TaskRecoveryConcern("${message.id}:unreadable", message.id,
                    "unknown", fingerprint(context), "evidence_unreadable"))
            steps.mapIndexedNotNull { index, step ->
                val legacyUnverified = step.effectState == null && (
                    step.result.lineSequence().any { it.trim() == "action_outcome=Unverified" } ||
                        step.outcome == "returned" && (step.result.startsWith("Tool call failed:") || step.result.startsWith("failed:")) &&
                        step.result.lineSequence().none { it.trim() == "action_outcome=NotDispatched" })
                if (isReadOnly(step.tool) || step.outcome !in setOf("unconfirmed", "interrupted_unconfirmed") &&
                    step.effectState != "Unverified" && !legacyUnverified) null
                else TaskRecoveryConcern(step.stepId ?: "${message.id}:$index", message.id, step.tool,
                    step.argumentsSha256 ?: fingerprint(step.arguments),
                    replayFingerprintSha256 = step.replayFingerprintSha256 ?: replayFingerprint(step.arguments), uiTarget = step.uiTarget)
            }
        }
    }

    fun merge(vararg concerns: List<TaskRecoveryConcern>): List<TaskRecoveryConcern> =
        concerns.flatMap { it }.distinctBy { it.stepId }

    private fun executionSteps(messages: List<Message>) = messages.flatMap { message ->
        runCatching { json.decodeFromString<List<ExecutionStep>>(message.executionContext ?: "[]") }.getOrDefault(emptyList())
            .mapIndexed { index, step -> Triple(message.id, index, step) }
    }

    /** Reconcile a crash after the result was saved and before the journal was updated. */
    fun reconcileResults(concerns: List<TaskRecoveryConcern>, messages: List<Message>): List<TaskRecoveryConcern> {
        if (concerns.isEmpty()) return emptyList()
        val settled = executionSteps(messages).mapNotNull { (_, _, step) -> step.stepId?.takeIf {
            step.effectState in setOf("NotDispatched", "TargetVerified") ||
                step.tool in setOf(Tools.SwipeScreenToolName, Tools.ScrollContainerToolName) &&
                step.outcome == "returned" && step.effectState in setOf("StateObserved", "ProgressObserved")
        } }.toSet()
        return concerns.filterNot { it.stepId in settled }
    }

    fun completedBeforeResume(messages: List<Message>): List<TaskRecoveryConcern> =
        executionSteps(messages.drop(messages.indexOfLast { it.role == MessageRole.User } + 1)).mapNotNull { (message, index, step) ->
            val completed = step.effectState == "TargetVerified" || step.tool in activationTools &&
                step.effectState in setOf("Dispatched", "StateObserved", "ProgressObserved")
            if (step.outcome != "returned" || !completed || isReadOnly(step.tool) ||
                step.tool in setOf(Tools.SwipeScreenToolName, Tools.ScrollContainerToolName)) return@mapNotNull null
            concern(step.stepId ?: "$message:$index", message, ChatToolCall("", step.tool, step.arguments)).copy(
                argumentsSha256 = step.argumentsSha256 ?: fingerprint(step.arguments),
                replayFingerprintSha256 = step.replayFingerprintSha256 ?: replayFingerprint(step.arguments), uiTarget = step.uiTarget)
        }

    fun fingerprint(arguments: String): String {
        val canonical = runCatching { canonical(json.parseToJsonElement(arguments)).toString() }.getOrDefault(arguments)
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** A new observation ID cannot turn the same requested effect into remaining work. */
    fun replayFingerprint(arguments: String): String = fingerprint(runCatching {
        val fields = json.parseToJsonElement(arguments) as? JsonObject ?: return@runCatching arguments
        // A different wait allowance cannot authorize the same semantic click again.
        JsonObject(if (fields["target"] is JsonObject) fields - "screen_id" - "timeout_ms" else fields - "screen_id").toString()
    }.getOrDefault(arguments))

    private fun canonical(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.toSortedMap().mapValues { canonical(it.value) })
        is JsonArray -> JsonArray(element.map(::canonical))
        else -> element
    }
}
