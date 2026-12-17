package com.flowchat.app.presentation.chat

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flowchat.app.presentation.common.GuidedFeature
import com.flowchat.app.presentation.common.GuidedPermissionAction
import com.flowchat.app.presentation.common.PermissionGuideDialog
import com.flowchat.app.presentation.common.PermissionGuideSnapshot
import com.flowchat.app.presentation.common.PermissionSettingsNavigator
import com.flowchat.app.presentation.common.buildPermissionGuideState
import com.flowchat.app.presentation.overlay.FloatingAssistantPermission
import com.flowchat.app.ui.theme.AppAppearance

@Composable
internal fun AppSettingsRoute(
    viewModel: ChatViewModel,
    appAppearance: AppAppearance,
    onAppAppearanceChange: (AppAppearance) -> Unit,
    onBack: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenWorkspace: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val workspace by viewModel.workspaceState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val profile = rememberUserProfile()
    var overlayGranted by remember { mutableStateOf(FloatingAssistantPermission.isGranted(context)) }
    var activeGuide by rememberSaveable { mutableStateOf<GuidedFeature?>(null) }
    var guideSession by rememberSaveable { mutableIntStateOf(0) }
    var completedSession by remember { mutableIntStateOf(-1) }
    var guideLaunchError by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        overlayGranted = FloatingAssistantPermission.isGranted(context)
        viewModel.refreshDeviceAssistantConnections()
        onPauseOrDispose {}
    }

    fun currentSnapshot(): PermissionGuideSnapshot = PermissionGuideSnapshot(
        overlayGranted = overlayGranted,
        accessibilityState = state.accessibilityState,
        shizukuState = state.shizukuState,
        powerConnectionMode = state.appSettings.powerConnectionMode,
        floatingBallEnabled = state.appSettings.floatingBallEnabled,
        sdkInt = Build.VERSION.SDK_INT
    )

    fun enableFeature(feature: GuidedFeature) {
        when (feature) {
            GuidedFeature.FloatingBall -> viewModel.setFloatingBallEnabled(true)
            GuidedFeature.PhotoAnswer -> {
                if (!state.appSettings.floatingBallEnabled) viewModel.setFloatingBallEnabled(true)
                viewModel.setPhotoAnswerEnabled(true)
            }
            GuidedFeature.PowerMode -> viewModel.setPowerModeEnabled(true)
            GuidedFeature.BackgroundExecution -> viewModel.setBackgroundExecutionEnabled(true)
            GuidedFeature.Schedule -> Unit
        }
    }

    fun requestGuidedEnable(feature: GuidedFeature) {
        overlayGranted = FloatingAssistantPermission.isGranted(context)
        val guide = buildPermissionGuideState(feature, currentSnapshot())
        if (!guide.shouldPrompt) {
            enableFeature(feature)
        } else {
            guideSession += 1
            guideLaunchError = false
            activeGuide = feature
        }
    }

    val currentGuideState = activeGuide?.let { feature ->
        buildPermissionGuideState(feature, currentSnapshot())
    }

    LaunchedEffect(activeGuide, guideSession, currentGuideState?.allItemsGranted) {
        val feature = activeGuide ?: return@LaunchedEffect
        if (currentGuideState?.allItemsGranted == true && completedSession != guideSession) {
            completedSession = guideSession
            enableFeature(feature)
            activeGuide = null
            guideLaunchError = false
        }
    }

    AppSettingsScreen(
        appSettings = state.appSettings,
        memories = state.memories,
        shizukuState = state.shizukuState,
        accessibilityState = state.accessibilityState,
        deviceSafetyState = state.deviceSafetyState,
        modelSupportsImages = state.currentConversation?.let { chat ->
            state.providers.firstOrNull { it.id == chat.providerId }?.let { provider ->
                if (chat.modelName.isNotBlank() && com.flowchat.app.domain.provider.ScreenVisionSupport.knownTextOnly(provider, chat.modelName)) false else null
            }
        },
        onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
        appAppearance = appAppearance,
        onAppAppearanceChange = onAppAppearanceChange,
        onOpenProviders = onOpenProviders,
        onOpenTerminal = onOpenTerminal,
        onOpenWorkspace = onOpenWorkspace,
        workspaceName = workspace.location?.name,
        onMemoryEnabledChange = viewModel::setMemoryEnabled,
        onBehaviorPolicyChange = viewModel::setBehaviorPolicyEnabled,
        onUsageTrackingChange = viewModel::setUsageTrackingEnabled,
        onFloatingBallChange = { enabled ->
            if (enabled) requestGuidedEnable(GuidedFeature.FloatingBall)
            else viewModel.setFloatingBallEnabled(false)
        },
        onPhotoAnswerChange = { enabled ->
            if (enabled) requestGuidedEnable(GuidedFeature.PhotoAnswer)
            else viewModel.setPhotoAnswerEnabled(false)
        },
        onPowerModeEnabledChange = { enabled ->
            if (enabled) requestGuidedEnable(GuidedFeature.PowerMode)
            else viewModel.setPowerModeEnabled(false)
        },
        onPowerConnectionModeChange = viewModel::setPowerConnectionMode,
        onBackgroundExecutionChange = { enabled ->
            if (enabled) requestGuidedEnable(GuidedFeature.BackgroundExecution)
            else viewModel.setBackgroundExecutionEnabled(false)
        },
        onRequestShizukuPermission = viewModel::requestShizukuPermission,
        onRefreshShizuku = viewModel::refreshDeviceAssistantConnections,
        onDeleteMemory = viewModel::deleteMemory,
        onUpdateMemory = viewModel::updateMemory,
        onClearMemories = viewModel::clearMemories,
        onDismiss = onBack,
        userName = profile.name,
        userAvatarPath = profile.avatarPath,
        providerName = state.providers.firstOrNull { it.id == state.currentConversation?.providerId }?.displayName,
        onProfileNameChange = {
            context.getSharedPreferences("user_profile", android.content.Context.MODE_PRIVATE)
                .edit().putString("name", it.trim()).apply()
        },
        onProfileAvatarChange = {
            context.getSharedPreferences("user_profile", android.content.Context.MODE_PRIVATE)
                .edit().putString("avatar_path", it).apply()
        }
    )

    if (currentGuideState != null) {
        PermissionGuideDialog(
            state = currentGuideState,
            launchError = guideLaunchError,
            onAction = { item ->
                val launched = when (item.action) {
                    GuidedPermissionAction.OpenOverlaySettings ->
                        PermissionSettingsNavigator.openOverlayPermission(context)
                    GuidedPermissionAction.OpenAccessibilitySettings ->
                        PermissionSettingsNavigator.openAccessibilitySettings(context)
                    GuidedPermissionAction.RequestShizukuOrRoot -> {
                        viewModel.requestShizukuPermission()
                        true
                    }
                    GuidedPermissionAction.OpenShizukuApp ->
                        PermissionSettingsNavigator.openShizukuOrDownload(context)
                    GuidedPermissionAction.OpenExactAlarmSettings,
                    GuidedPermissionAction.RequestOrOpenNotifications,
                    GuidedPermissionAction.None -> false
                }
                guideLaunchError = !launched
            },
            onConfirmEnable = if (currentGuideState.feature == GuidedFeature.PowerMode) {
                {
                    completedSession = guideSession
                    enableFeature(GuidedFeature.PowerMode)
                    activeGuide = null
                    guideLaunchError = false
                }
            } else null,
            onDismiss = {
                activeGuide = null
                guideLaunchError = false
            }
        )
    }
}

@Composable
internal fun TerminalSettingsRoute(viewModel: ChatViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val terminal by viewModel.terminalState.collectAsStateWithLifecycle()
    TerminalSettingsScreen(
        state = terminal,
        aiEnabled = state.appSettings.commandExecutionEnabled,
        androidAvailable = state.appSettings.powerModeEnabled && state.shizukuState.isConnected,
        onAiEnabledChange = viewModel::setCommandExecutionEnabled,
        onPrepare = viewModel::prepareTerminal,
        onInstallTools = viewModel::installDeveloperTools,
        onStop = viewModel::stopTerminalCommand,
        onRecheckCleanup = viewModel::recheckTerminalCleanup,
        onDismiss = onBack
    )
}

@Composable
internal fun WorkspaceSettingsRoute(viewModel: ChatViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val workspace by viewModel.workspaceState.collectAsStateWithLifecycle()
    val terminal by viewModel.terminalState.collectAsStateWithLifecycle()
    var pickerOwner by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.let { data ->
            data.data?.let { uri -> viewModel.selectWorkspace(uri.toString(), data.flags, pickerOwner) }
        }
    }
    WorkspaceSettingsScreen(
        state = workspace,
        isDefault = workspace.location != null && workspace.location == state.appSettings.defaultWorkspace,
        taskRunning = state.isStreaming || terminal.commands.any { it.isRunning },
        onChoose = {
            pickerOwner = state.currentConversation?.id
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            workspace.location?.let { intent.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(it.treeUri)) }
            runCatching { picker.launch(intent) }.onFailure { viewModel.workspacePickerFailed(it.localizedMessage) }
        },
        onDefaultChange = viewModel::setWorkspaceDefault,
        onClear = viewModel::clearWorkspace,
        onRefresh = viewModel::refreshWorkspace,
        onRetrySave = viewModel::retryWorkspaceSave,
        onDismiss = onBack
    )
}
