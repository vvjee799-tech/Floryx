package com.flowchat.app.device

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.flowchat.app.R
import com.flowchat.app.domain.terminal.LinuxEnvironmentState
import com.flowchat.app.domain.terminal.TerminalUiState
import com.flowchat.app.presentation.chat.TerminalSettingsScreen
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TerminalSettingsLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun narrowInstallRowShowsTheActionAndOnlyOneLinuxLabel() {
        var linux by mutableStateOf(LinuxEnvironmentState(ready = true))
        var installRequests = 0
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale = 1.5f)
            CompositionLocalProvider(LocalDensity provides density) {
                FlowChatTheme(AppAppearance.Light) {
                    Box(Modifier.width(320.dp)) {
                        TerminalSettingsScreen(
                            state = TerminalUiState(linux = linux),
                            aiEnabled = false,
                            androidAvailable = false,
                            onAiEnabledChange = {},
                            onPrepare = {},
                            onInstallTools = { installRequests++ },
                            onStop = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }

        compose.onAllNodesWithText(compose.activity.getString(R.string.terminal_linux)).assertCountEquals(1)
        compose.onNodeWithTag("terminal-env-android").assertIsDisplayed()
        val installTools = compose.onNodeWithText(compose.activity.getString(R.string.terminal_install_tools))
        installTools.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, installRequests)
            linux = linux.copy(developerToolsReady = true)
        }
        installTools.assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.terminal_tools_ready)).assertIsDisplayed()
    }
}
