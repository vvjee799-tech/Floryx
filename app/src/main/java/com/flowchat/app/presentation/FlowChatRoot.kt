package com.flowchat.app.presentation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import com.flowchat.app.presentation.chat.ChatViewModel
import com.flowchat.app.presentation.chat.AppSettingsRoute
import com.flowchat.app.presentation.chat.ConversationSettingsScreen
import com.flowchat.app.presentation.chat.TerminalSettingsRoute
import com.flowchat.app.presentation.chat.WorkspaceSettingsRoute
import com.flowchat.app.presentation.chat.ChatScreen
import com.flowchat.app.presentation.provider.ProviderSettingsScreen
import com.flowchat.app.presentation.schedule.ScheduleScreen
import com.flowchat.app.presentation.schedule.ScheduleViewModel
import com.flowchat.app.presentation.schedule.ScheduleCards
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.flowchat.app.ui.theme.AppAppearance

@Composable
fun FlowChatRoot(
    appAppearance: AppAppearance,
    onAppAppearanceChange: (AppAppearance) -> Unit,
    answerConversationId: String? = null,
    onAnswerNotificationHandled: () -> Unit = {},
    showScheduleHistory: Boolean = false,
    onScheduleHistoryHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    // Keep active replies and the composer alive across settings destinations.
    val chatViewModel: ChatViewModel = hiltViewModel()
    val schedules: ScheduleViewModel = hiltViewModel()
    LifecycleResumeEffect(schedules) {
        schedules.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(showScheduleHistory) {
        if (showScheduleHistory) {
            navController.navigate(Route.ScheduleHistory) { launchSingleTop = true }
            onScheduleHistoryHandled()
        }
    }
    LaunchedEffect(answerConversationId) {
        answerConversationId?.let { owner ->
            if (chatViewModel.openAnswerConversation(owner)) navController.navigate(Route.Chat) {
                popUpTo(Route.Chat) { inclusive = false }
                launchSingleTop = true
            }
            onAnswerNotificationHandled()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavHost(
            navController = navController,
            startDestination = Route.Chat,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
        ) {
            composable(Route.Chat) {
                val next by schedules.nextTime.collectAsStateWithLifecycle()
                ChatScreen(
                    onOpenSchedules = { navController.navigate(Route.Schedules) },
                    nextSchedule = next,
                    scheduleCards = { evidence ->
                        ScheduleCards(evidence, schedules, chatViewModel) { id, action ->
                            navController.navigate(Route.Schedules)
                            navController.currentBackStackEntry?.savedStateHandle?.apply {
                                set("scheduleAction", action)
                                set("scheduleId", id)
                            }
                        }
                    },
                    onOpenProviders = { navController.navigate(Route.Providers) },
                    onOpenAppSettings = { navController.navigate(Route.Settings) },
                    onOpenConversationSettings = { navController.navigate(Route.ConversationSettings) },
                    appAppearance = appAppearance,
                    onAppAppearanceChange = onAppAppearanceChange,
                    viewModel = chatViewModel,
                    onOpenWorkspace = { navController.navigate(Route.Workspace) },
                    onOpenTerminal = { navController.navigate(Route.Terminal) }
                )
            }
            listOf(Route.Schedules, Route.ScheduleHistory).forEach { route ->
                composable(route) { entry ->
                    ScheduleScreen(schedules, chatViewModel, route == Route.ScheduleHistory,
                        initialPlan = entry.savedStateHandle["scheduleId"],
                        initialAction = entry.savedStateHandle["scheduleAction"],
                        onBack = { navController.popBackStack() },
                        onOpenModels = { navController.navigate(Route.Providers) },
                        onOpenChat = { navController.popBackStack(Route.Chat, false) })
                }
            }
            composable(Route.Settings) {
                AppSettingsRoute(
                    viewModel = chatViewModel,
                    appAppearance = appAppearance,
                    onAppAppearanceChange = onAppAppearanceChange,
                    onBack = { navController.popBackStack() },
                    onOpenProviders = { navController.navigate(Route.Providers) },
                    onOpenTerminal = { navController.navigate(Route.Terminal) },
                    onOpenWorkspace = { navController.navigate(Route.Workspace) }
                )
            }
            composable(Route.ConversationSettings) {
                val state by chatViewModel.uiState.collectAsStateWithLifecycle()
                val presets by chatViewModel.conversationPresets.collectAsStateWithLifecycle()
                state.currentConversation?.let { conversation ->
                    ConversationSettingsScreen(
                        conversation = conversation,
                        onDismiss = { navController.popBackStack() },
                        onSave = { name, avatar, showAvatars, prompt, temperature, topP, maxTokens ->
                            chatViewModel.updateConversationSettings(name, avatar, showAvatars, prompt, temperature, topP, maxTokens)
                            navController.popBackStack()
                        },
                        presets = presets,
                        onPersistPresetId = chatViewModel::updateConversationPresetId,
                        onSavePreset = chatViewModel::saveConversationPreset,
                        onSetDefaultPreset = chatViewModel::setDefaultConversationPreset,
                        onReorderPresets = chatViewModel::reorderConversationPresets,
                        onDeletePreset = chatViewModel::deleteConversationPreset
                    )
                }
            }
            composable(Route.Terminal) {
                TerminalSettingsRoute(chatViewModel, onBack = { navController.popBackStack() })
            }
            composable(Route.Workspace) {
                WorkspaceSettingsRoute(chatViewModel, onBack = { navController.popBackStack() })
            }
            composable(Route.Providers) {
                ProviderSettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

private object Route {
    const val Schedules = "schedules"
    const val ScheduleHistory = "schedule-history"
    const val Chat = "chat"
    const val Providers = "providers"
    const val Settings = "settings"
    const val ConversationSettings = "conversation-settings"
    const val Terminal = "settings/terminal"
    const val Workspace = "settings/workspace"
}
