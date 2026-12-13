package com.flowchat.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.flowchat.app.domain.device.ExecutionPermissionMode
import com.flowchat.app.domain.device.PowerConnectionMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.flowchat.app.domain.assistant.AssistantModelSelection
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class AppSettings(
    val memoryEnabled: Boolean = false,
    val powerModeEnabled: Boolean = false,
    val powerConnectionMode: PowerConnectionMode = PowerConnectionMode.Shizuku,
    val backgroundExecutionEnabled: Boolean = false,
    val webSearchDisclosureAccepted: Boolean = false,
    val installId: String = "",
    val usageTrackingEnabled: Boolean = false,
    val commandExecutionEnabled: Boolean = false,
    val photoAnswerEnabled: Boolean = false,
    val floatingBallEnabled: Boolean = false,
    val defaultWorkspace: com.flowchat.app.domain.workspace.WorkspaceLocation? = null,
    /** Process-local: even switching away and back invalidates an older phone plan. */
    val deviceConfigurationVersion: Long = 0L,
    val assistantModelSelection: AssistantModelSelection? = null,
    val executionPermissionMode: ExecutionPermissionMode = ExecutionPermissionMode.RequestReview,
    val behaviorPolicyEnabled: Boolean = true
)

@Singleton
class AppSettingsStore private constructor(
    private val preferences: SharedPreferences?,
    initial: AppSettings
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        preferences = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE),
        initial = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE).loadSettings()
    )

    internal constructor(initial: AppSettings) : this(null, initial)

    private val mutableState = MutableStateFlow(initial)
    val state: StateFlow<AppSettings> = mutableState.asStateFlow()

    @Synchronized fun setAssistantModelSelection(selection: AssistantModelSelection?) {
        mutableState.value = mutableState.value.copy(assistantModelSelection = selection)
        preferences?.edit()?.apply {
            if (selection == null) remove("assistant_model_selection")
            else putString("assistant_model_selection", Json.encodeToString(selection))
        }?.apply()
    }

    fun setUsageTrackingEnabled(enabled: Boolean) = update(UsageTrackingEnabledKey, enabled) { copy(usageTrackingEnabled = enabled) }

    @Synchronized fun setDefaultWorkspace(location: com.flowchat.app.domain.workspace.WorkspaceLocation?) {
        mutableState.value = mutableState.value.copy(defaultWorkspace = location)
        preferences?.edit()?.putString("default_workspace", com.flowchat.app.domain.workspace.WorkspaceCodec.encode(location))?.apply()
    }

    fun setCommandExecutionEnabled(enabled: Boolean) = update(CommandExecutionKey, enabled) { copy(commandExecutionEnabled = enabled) }

    fun setPhotoAnswerEnabled(enabled: Boolean) = update(PhotoAnswerEnabledKey, enabled) { copy(photoAnswerEnabled = enabled) }

    fun setFloatingBallEnabled(enabled: Boolean) = update(FloatingBallEnabledKey, enabled) { copy(floatingBallEnabled = enabled) }


    fun setMemoryEnabled(enabled: Boolean) = update(MemoryEnabledKey, enabled) { copy(memoryEnabled = enabled) }

    fun setBehaviorPolicyEnabled(enabled: Boolean) = update(BehaviorPolicyEnabledKey, enabled) { copy(behaviorPolicyEnabled = enabled) }

    fun setPowerModeEnabled(enabled: Boolean) =
        update(PowerModeEnabledKey, enabled) { copy(powerModeEnabled = enabled) }

    fun setBackgroundExecutionEnabled(enabled: Boolean) =
        update(BackgroundExecutionEnabledKey, enabled) { copy(backgroundExecutionEnabled = enabled) }

    @Synchronized fun setPowerConnectionMode(mode: PowerConnectionMode) {
        val previous = mutableStateOfOrCurrent()
        mutableState.value = previous.copy(powerConnectionMode = mode,
            deviceConfigurationVersion = previous.deviceConfigurationVersion + if (mode != previous.powerConnectionMode) 1 else 0)
        preferences?.edit()?.putString(PowerConnectionModeKey, mode.name)?.apply()
    }

    @Synchronized fun setExecutionPermissionMode(mode: ExecutionPermissionMode) {
        mutableState.value = mutableState.value.copy(executionPermissionMode = mode)
        preferences?.edit()?.putString(ExecutionPermissionModeKey, mode.name)?.apply()
    }

    private fun mutableStateOfOrCurrent(): AppSettings = mutableState.value

    fun acceptWebSearchDisclosure() =
        update(WebSearchDisclosureKey, true) { copy(webSearchDisclosureAccepted = true) }

    @Synchronized private fun update(key: String, value: Boolean, transform: AppSettings.() -> AppSettings) {
        val previous = mutableState.value
        val next = previous.transform()
        val targetChanged = previous.powerModeEnabled != next.powerModeEnabled ||
            previous.backgroundExecutionEnabled != next.backgroundExecutionEnabled
        mutableState.value = next.copy(deviceConfigurationVersion = previous.deviceConfigurationVersion + if (targetChanged) 1 else 0)
        preferences?.edit()?.putBoolean(key, value)?.apply()
    }

    internal companion object {
        internal const val PreferencesName = "app_controls"
        internal const val DefaultsSchemaVersionKey = "defaults_schema_version"
        internal const val CurrentDefaultsSchemaVersion = 2
        internal const val MigratedFromLegacyDefaultsKey = "migrated_from_legacy_defaults"
        const val CommandExecutionKey = "command_execution_enabled"
        const val BehaviorPolicyEnabledKey = "behavior_policy_enabled"
        const val MemoryEnabledKey = "memory_enabled"
        const val PhotoAnswerEnabledKey = "photo_answer_enabled"
        const val UsageTrackingEnabledKey = "usage_tracking_enabled"
        const val BackgroundExecutionEnabledKey = "background_execution_enabled"
        const val PowerModeEnabledKey = "power_mode_enabled"
        const val PowerConnectionModeKey = "power_connection_mode"
        const val ExecutionPermissionModeKey = "execution_permission_mode"
        const val AppUsageEnabledKey = "app_usage_tool_enabled"
        const val RecentActivityEnabledKey = "recent_activity_tool_enabled"
        const val OpenAppEnabledKey = "open_app_tool_enabled"
        const val DeviceAssistantEnabledKey = "device_assistant_enabled"
        const val FloatingAssistantEnabledKey = "floating_assistant_enabled"
        const val FloatingBallEnabledKey = "floating_ball_enabled"
        const val ForceStopEnabledKey = "force_stop_tool_enabled"
        const val WebSearchDisclosureKey = "web_search_disclosure_accepted"
        const val InstallIdKey = "install_id"

        fun SharedPreferences.loadSettings(): AppSettings {
            val existingSchemaVersion = getInt(DefaultsSchemaVersionKey, 0)
            val isLegacyUpgrade = existingSchemaVersion < CurrentDefaultsSchemaVersion && all.isNotEmpty()
            val editor = edit()
            var dirty = false

            val installId = getString(InstallIdKey, null)?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString().also {
                    editor.putString(InstallIdKey, it)
                    dirty = true
                }
            val powerModeEnabled = if (contains(PowerModeEnabledKey)) {
                getBoolean(PowerModeEnabledKey, false)
            } else if (isLegacyUpgrade) {
                val migrated = getBoolean(AppUsageEnabledKey, false) ||
                    getBoolean(RecentActivityEnabledKey, false) ||
                    getBoolean(DeviceAssistantEnabledKey, false) ||
                    getBoolean(FloatingAssistantEnabledKey, false) ||
                    getBoolean(ForceStopEnabledKey, false)
                editor.putBoolean(PowerModeEnabledKey, migrated)
                dirty = true
                migrated
            } else {
                false
            }
            val photoAnswerEnabled = if (contains(PhotoAnswerEnabledKey)) {
                getBoolean(PhotoAnswerEnabledKey, false)
            } else if (isLegacyUpgrade) {
                editor.putBoolean(PhotoAnswerEnabledKey, true)
                dirty = true
                true
            } else {
                false
            }
            val floatingBallEnabled = if (contains(FloatingBallEnabledKey)) {
                getBoolean(FloatingBallEnabledKey, false)
            } else if (isLegacyUpgrade) {
                (powerModeEnabled || photoAnswerEnabled).also { migrated ->
                    editor.putBoolean(FloatingBallEnabledKey, migrated)
                    dirty = true
                }
            } else {
                false
            }
            val memoryEnabled = if (contains(MemoryEnabledKey)) {
                getBoolean(MemoryEnabledKey, false)
            } else if (isLegacyUpgrade) {
                editor.putBoolean(MemoryEnabledKey, true)
                dirty = true
                true
            } else {
                false
            }
            val behaviorPolicyEnabled = if (contains(BehaviorPolicyEnabledKey)) {
                getBoolean(BehaviorPolicyEnabledKey, true)
            } else if (isLegacyUpgrade) {
                editor.putBoolean(BehaviorPolicyEnabledKey, false)
                dirty = true
                false
            } else {
                true
            }
            if (existingSchemaVersion < CurrentDefaultsSchemaVersion) {
                editor.putInt(DefaultsSchemaVersionKey, CurrentDefaultsSchemaVersion)
                if (isLegacyUpgrade) editor.putBoolean(MigratedFromLegacyDefaultsKey, true)
                dirty = true
            }
            if (dirty) editor.apply()

            return AppSettings(
                memoryEnabled = memoryEnabled,
                usageTrackingEnabled = getBoolean(UsageTrackingEnabledKey, false),
                powerModeEnabled = powerModeEnabled,
                backgroundExecutionEnabled = getBoolean(BackgroundExecutionEnabledKey, false),
                powerConnectionMode = PowerConnectionMode.entries.firstOrNull {
                    it.name == getString(PowerConnectionModeKey, null)
                } ?: PowerConnectionMode.Shizuku,
                webSearchDisclosureAccepted = getBoolean(WebSearchDisclosureKey, false),
                installId = installId,
                commandExecutionEnabled = getBoolean(CommandExecutionKey, false),
                photoAnswerEnabled = photoAnswerEnabled,
                floatingBallEnabled = floatingBallEnabled,
                defaultWorkspace = com.flowchat.app.domain.workspace.WorkspaceCodec.decode(getString("default_workspace", null)),
                assistantModelSelection = getString("assistant_model_selection", null)?.let { encoded ->
                    runCatching { Json.decodeFromString<AssistantModelSelection>(encoded) }.getOrNull()
                },
                executionPermissionMode = ExecutionPermissionMode.entries.firstOrNull {
                    it.name == getString(ExecutionPermissionModeKey, null)
                } ?: ExecutionPermissionMode.RequestReview,
                behaviorPolicyEnabled = behaviorPolicyEnabled
            )
        }
    }
}
