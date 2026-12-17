package com.flowchat.app.presentation.chat

import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.InflaterInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScreenContractTest {
    @Test
    fun appSettingsConsolidatesLifeToolsIntoDeviceAssistant() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val drawerStart = source.indexOf("ModalDrawerSheet")
        val scaffoldStart = source.indexOf("Scaffold(", drawerStart)
        val drawerBlock = source.substring(drawerStart, scaffoldStart)
        val settingsStart = source.indexOf("internal fun AppSettingsScreen(")
        val settingsEnd = source.indexOf("internal fun DeviceAssistantScreen(", settingsStart)
        val settingsBlock = source.substring(settingsStart, settingsEnd)
        val deviceAssistantStart = settingsEnd
        val deviceAssistantEnd = source.indexOf(
            "private fun DeviceActionConfirmationDialog(",
            deviceAssistantStart
        )
        val deviceAssistantBlock = source.substring(deviceAssistantStart, deviceAssistantEnd)

        assertFalse(drawerBlock.contains("R.string.providers"))
        assertTrue(drawerBlock.contains("onOpenProviders()"))
        assertTrue(drawerBlock.contains("onOpenWorkspace()"))
        assertTrue(drawerBlock.contains("onOpenTerminal()"))
        assertTrue(settingsBlock.contains("R.string.model_provider_configuration"))
        assertTrue(settingsBlock.contains("R.string.device_assistant"))
        assertFalse(settingsBlock.contains("R.string.life_tools_permissions"))
        assertTrue(settingsBlock.contains("R.string.memory"))
        assertTrue(settingsBlock.contains("R.string.language"))
        assertTrue(settingsBlock.contains("R.string.appearance"))
        assertFalse(source.contains("showLifeToolsDialog"))
        assertFalse(source.contains("private fun LifeToolsDialog("))
        assertTrue(deviceAssistantBlock.contains("onPowerModeEnabledChange: (Boolean) -> Unit"))
        assertTrue(deviceAssistantBlock.contains("appSettings.powerModeEnabled"))
        assertFalse(deviceAssistantBlock.contains("onAppUsageToolEnabledChange: (Boolean) -> Unit"))
        assertFalse(deviceAssistantBlock.contains("onRecentAppActivityToolEnabledChange: (Boolean) -> Unit"))
        assertFalse(deviceAssistantBlock.contains("onOpenAppToolEnabledChange: (Boolean) -> Unit"))
        assertFalse(deviceAssistantBlock.contains("R.string.life_tools_privacy_note"))
        assertTrue(source.contains("MemorySettingsScreen("))
    }

    @Test
    fun conversationSettingsShowsOutputLimitWithoutSamplingControls() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val start = source.indexOf("internal fun ConversationSettingsScreen(")
        val end = source.indexOf("private fun EditableAvatar(", start)
        val sheet = source.substring(start, end)

        assertFalse(sheet.contains("showAdvancedParameters"))
        assertFalse(sheet.contains("R.string.advanced_parameters"))
        assertFalse(sheet.contains("SettingsLabeledSlider("))
        assertFalse(sheet.contains("R.string.reply_style"))
        assertFalse(sheet.contains("R.string.creativity"))
        assertTrue(sheet.contains("R.string.max_tokens"))
    }

    @Test
    fun composerProvidesFileAttachmentAndRemovalActions() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val composerStart = source.indexOf("internal fun MessageComposer(")
        val composerEnd = source.indexOf("private fun ModelSwitchButton(", composerStart)
        val composer = source.substring(composerStart, composerEnd)

        assertTrue(composer.contains("Icons.Default.Add"))
        assertTrue(composer.contains("R.string.upload_file"))
        assertTrue(composer.contains("pendingAttachment"))
        assertTrue(composer.contains("onPickAttachment(AttachmentSource.Image)"))
        assertTrue(composer.contains("onPickAttachment(AttachmentSource.File)"))
        assertTrue(composer.contains("AttachmentStrip(pendingAttachments, onRemoveAttachment)"))
    }

    @Test
    fun topBarDoesNotExposeOverflowModelMenu() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val topBarStart = source.indexOf("topBar = {")
        val bottomBarStart = source.indexOf("bottomBar =", topBarStart)
        val topBarBlock = source.substring(topBarStart, bottomBarStart)

        assertFalse(topBarBlock.contains("MoreVert"))
        assertFalse(topBarBlock.contains("DropdownMenu"))
        assertFalse(topBarBlock.contains("DropdownMenuItem"))
        assertFalse(topBarBlock.contains("showModelMenu"))
    }

    @Test
    fun topBarKeepsConversationSettingsActionAndOffersNewChatInDrawer() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val drawerStart = source.indexOf("ModalDrawerSheet")
        val scaffoldStart = source.indexOf("Scaffold(", drawerStart)
        val drawerBlock = source.substring(drawerStart, scaffoldStart)
        val topBarStart = source.indexOf("TopAppBar(")
        val topBarEnd = source.indexOf("bottomBar =", topBarStart)
        val topBarBlock = source.substring(topBarStart, topBarEnd)
        val titleStart = topBarBlock.indexOf("title = {")
        val navigationStart = topBarBlock.indexOf("navigationIcon =", titleStart)
        val titleBlock = topBarBlock.substring(titleStart, navigationStart)
        val actionsStart = topBarBlock.indexOf("actions = {", navigationStart)
        val actionsBlock = topBarBlock.substring(actionsStart)

        assertTrue(titleBlock.contains("ConversationHeaderTitle("))
        assertTrue(titleBlock.contains("assistantAvatarPath = state.currentConversation?.assistantAvatarPath"))
        assertTrue(titleBlock.contains("assistantName?.takeIf"))
        assertFalse(titleBlock.contains("R.string.app_name"))
        assertTrue(actionsStart >= 0)
        assertTrue(actionsBlock.contains("IconButton("))
        assertTrue(actionsBlock.contains("onClick = onOpenConversationSettings"))
        assertTrue(actionsBlock.contains("enabled = state.currentConversation != null"))
        assertTrue(actionsBlock.contains("Icons.Outlined.MoreHoriz"))
        assertTrue(actionsBlock.contains("R.string.conversation_settings"))
        assertFalse(topBarBlock.contains("viewModel::newConversation"))
        assertTrue(drawerBlock.contains("viewModel.newConversation()"))
        assertFalse(topBarBlock.contains("painterResource(R.drawable.reference_gear)"))
        assertFalse(source.contains("private fun ReferenceGearIcon("))
        assertTrue(source.contains("internal fun ConversationHeaderTitle("))
        assertFalse(source.contains("val rows = listOf("))
    }

    @Test
    fun referenceGearPngUsesTransparentBackground() {
        val image = decodeRgbaPng(File("src/main/res/drawable/reference_gear.png"))
        val corners = listOf(
            image.alphaAt(0, 0),
            image.alphaAt(image.width - 1, 0),
            image.alphaAt(0, image.height - 1),
            image.alphaAt(image.width - 1, image.height - 1)
        )

        corners.forEach { alpha ->
            assertEquals(0, alpha)
        }
        assertTrue(
            (0 until image.width).any { x ->
                (0 until image.height).any { y ->
                    image.alphaAt(x, y) > 240
                }
            }
        )
    }

    @Test
    fun launcherIconKeepsPaperAndGreenMarkWithoutAdaptiveOverride() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val expectedSizes = mapOf(
            "mipmap-mdpi" to 48,
            "mipmap-hdpi" to 72,
            "mipmap-xhdpi" to 96,
            "mipmap-xxhdpi" to 144,
            "mipmap-xxxhdpi" to 192
        )

        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertFalse(File("src/main/res/mipmap-anydpi-v26/ic_launcher.xml").exists())

        expectedSizes.forEach { (directory, expectedSize) ->
            val icon = File("src/main/res/$directory/ic_launcher.png")
            assertTrue("Missing launcher icon at ${icon.path}", icon.exists())
            val (width, height) = readPngDimensions(icon)
            assertEquals(expectedSize, width)
            assertEquals(expectedSize, height)
        }

        val xhdpiIcon = decodeRgbaPng(File("src/main/res/mipmap-xhdpi/ic_launcher.png"))
        val lightBackgroundPixels = xhdpiIcon.countPixels { _, _, r, g, b, alpha ->
            alpha > 220 && r > 210 && g > 210 && b > 210
        }
        fun greenInk(r: Int, g: Int, b: Int, alpha: Int) =
            alpha > 220 && g > r + 10 && g > b + 5 && g < 185
        fun regionInk(left: Double, right: Double, top: Double, bottom: Double) =
            xhdpiIcon.countPixels { x, y, r, g, b, alpha ->
                x > xhdpiIcon.width * left && x < xhdpiIcon.width * right &&
                    y > xhdpiIcon.height * top && y < xhdpiIcon.height * bottom && greenInk(r, g, b, alpha)
            }
        assertTrue("The accepted icon keeps its paper background", lightBackgroundPixels > 8_000)
        assertTrue("The horizontal stroke extends left of the curve", regionInk(.16, .40, .43, .52) > 15)
        assertTrue("The horizontal stroke extends right of the curve", regionInk(.60, .84, .43, .52) > 15)
        assertTrue("The curve rises above the horizontal stroke", regionInk(.43, .58, .35, .43) > 15)
        assertTrue("The curve continues below the horizontal stroke", regionInk(.43, .58, .52, .68) > 15)
        val clippedInk = xhdpiIcon.countPixels { x, y, r, g, b, alpha ->
            greenInk(r, g, b, alpha) && kotlin.math.hypot(
                x - (xhdpiIcon.width - 1) / 2.0, y - (xhdpiIcon.height - 1) / 2.0
            ) > xhdpiIcon.width * .475
        }
        assertEquals("The fine terminals must fit inside circular icon masks", 0, clippedInk)
    }

    @Test
    fun conversationRowsOpenOnClickAndDeleteOnLongPress() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val history = File("src/main/java/com/flowchat/app/presentation/chat/ConversationHistory.kt").readText()
        val row = history.substringAfter("private fun HistoryRow(").substringBefore("private fun ConversationActionsSheet(")

        assertFalse(source.contains("stringResource(R.string.open)"))
        assertTrue(row.contains("combinedClickable("))
        assertTrue(row.contains("onClick = onSelect"))
        assertTrue(row.contains("onLongClick = onOpenActions"))
        assertTrue(source.contains("AlertDialog("))
        assertTrue(source.contains("deleteConversation("))
    }

    @Test
    fun drawerKeepsProfileAndSettingsAccessibleBelowConversationHistory() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val drawerStart = source.indexOf("ModalDrawerSheet")
        val scaffoldStart = source.indexOf("Scaffold(", drawerStart)
        val drawerBlock = source.substring(drawerStart, scaffoldStart)
        val profileEntryStart = drawerBlock.indexOf("UserProfileEntry(")
        val conversationsLabelStart = drawerBlock.indexOf("ConversationHistory(")

        assertTrue(profileEntryStart > 0)
        assertFalse(drawerBlock.contains("showUserSettings"))
        val drawerHeaderBlock = drawerBlock.substring(drawerBlock.indexOf("FlowWordmark("), profileEntryStart)
        assertTrue(drawerHeaderBlock.contains("history-search-toggle"))
        assertTrue(drawerHeaderBlock.contains("history-search"))
        assertFalse(drawerHeaderBlock.contains("Icons.Default.Settings"))
        assertTrue(drawerBlock.contains("Icons.Outlined.Settings"))
        assertFalse(drawerBlock.contains("R.string.providers"))
        assertTrue(drawerBlock.contains("onOpenProviders()"))
        assertTrue(drawerBlock.contains("onOpenWorkspace()"))
        assertTrue(drawerBlock.contains("onOpenTerminal()"))
        assertTrue(drawerBlock.contains("drawer-new-chat"))
        assertTrue(drawerBlock.contains("R.string.settings"))
        assertTrue(drawerBlock.contains("onOpenAppSettings()"))
        assertTrue(drawerBlock.contains("ConversationHistory("))
        assertFalse(drawerBlock.contains("R.string.edit"))
        assertTrue(conversationsLabelStart < profileEntryStart)
        assertFalse(drawerBlock.contains("TextButton(onClick = onOpenProviders"))
        assertFalse(drawerBlock.contains("LanguageSelector(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))"))
        assertFalse(source.contains("internal fun UserProfileSheet("))
        assertTrue(source.contains("internal fun AppSettingsScreen("))
        assertFalse(source.contains("private fun UserProfileSettingsSheet("))
        assertFalse(source.contains("onOpenWebSearch"))
        assertTrue(source.contains("R.string.appearance_and_language"))
        assertFalse(source.contains("private fun LanguageSelector("))
        assertTrue(source.contains("onOpenProviders: () -> Unit"))
        assertTrue(strings.contains("<string name=\"user_display_name\">User</string>"))
        assertTrue(strings.contains("<string name=\"conversation_list\">Conversation list</string>"))
        assertTrue(strings.contains("<string name=\"conversation_history\">Conversations</string>"))
        assertTrue(strings.contains("<string name=\"model_provider_configuration\">Model provider configuration</string>"))
        assertTrue(zhStrings.contains("name=\"user_display_name\""))
        assertTrue(zhStrings.contains("name=\"conversation_list\""))
        assertTrue(zhStrings.contains("name=\"conversation_history\""))
        assertTrue(zhStrings.contains("name=\"model_provider_configuration\""))
    }

    @Test
    fun appSettingsProvidesAppearanceAndLanguagePage() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val settings = source.substring(source.indexOf("internal fun AppSettingsScreen("), source.indexOf("internal fun DeviceAssistantScreen("))
        assertTrue(settings.contains("R.string.appearance_and_language"))
        assertTrue(settings.contains("AppAppearance.entries.forEach"))
        assertTrue(settings.contains("AppLanguage.entries.forEach"))
        assertTrue(settings.contains("onAppAppearanceChange(option)"))
        assertTrue(settings.contains("AppLocale.setLanguage(context, option)"))
    }

    @Test
    fun appSettingsDoesNotExposeProviderProfileBackgroundOrUsageAccessEntries() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val sheetStart = source.indexOf("internal fun AppSettingsScreen(")
        val sheetEnd = source.indexOf("private fun SettingsRow", sheetStart)
        val sheetBlock = source.substring(sheetStart, sheetEnd)

        assertTrue(manifest.contains("android.permission.PACKAGE_USAGE_STATS"))
        assertTrue(manifest.contains("xmlns:tools=\"http://schemas.android.com/tools\""))
        assertTrue(manifest.contains("tools:ignore=\"ProtectedPermissions\""))
        assertFalse(sheetBlock.contains("usageAccessGranted: Boolean"))
        assertFalse(sheetBlock.contains("onOpenUsageAccessSettings: () -> Unit"))
        assertTrue(sheetBlock.contains("R.string.model_provider_configuration"))
        assertTrue(sheetBlock.contains("R.string.profile_name"))
        assertFalse(sheetBlock.contains("R.string.background_settings"))
        assertTrue(sheetBlock.contains("R.string.device_assistant"))
        assertFalse(sheetBlock.contains("R.string.life_tools_permissions"))
        assertFalse(sheetBlock.contains("R.string.app_usage_access"))
        assertFalse(sheetBlock.contains("R.string.permission_enabled"))
        assertFalse(sheetBlock.contains("R.string.permission_open"))
        assertFalse(strings.contains("name=\"life_tools_permissions\""))
        assertTrue(strings.contains("<string name=\"app_usage_access\">App usage access</string>"))
        assertTrue(strings.contains("<string name=\"permission_enabled\">Enabled</string>"))
        assertTrue(strings.contains("<string name=\"permission_open\">Open</string>"))
        assertFalse(zhStrings.contains("name=\"life_tools_permissions\""))
        assertTrue(zhStrings.contains("name=\"app_usage_access\""))
    }

    @Test
    fun usageAccessPermissionIsRequestedOnlyWhenToolNeedsIt() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val uiStateSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatUiState.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val sheetStart = source.indexOf("internal fun AppSettingsScreen(")
        val sheetEnd = source.indexOf("private fun SettingsRow", sheetStart)
        val sheetBlock = source.substring(sheetStart, sheetEnd)

        assertTrue(uiStateSource.contains("val usageAccessPermissionRequest: UsageAccessPermissionRequestUi? = null"))
        assertTrue(source.contains("state.usageAccessPermissionRequest?.let"))
        assertTrue(source.contains("UsageAccessPermissionDialog("))
        assertTrue(source.contains("viewModel.dismissUsageAccessPermissionRequest()"))
        assertTrue(source.contains("Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)"))
        assertTrue(source.contains("private fun UsageAccessPermissionDialog("))
        assertFalse(sheetBlock.contains("Settings.ACTION_USAGE_ACCESS_SETTINGS"))
        assertFalse(sheetBlock.contains("usageAccessPermissionRequest"))
        assertTrue(strings.contains("<string name=\"usage_access_permission_title\">Allow app usage access?</string>"))
        assertTrue(strings.contains("<string name=\"usage_access_permission_message\">"))
        assertTrue(strings.contains("<string name=\"open_system_settings\">Open system settings</string>"))
        assertTrue(zhStrings.contains("name=\"usage_access_permission_title\""))
        assertTrue(zhStrings.contains("name=\"usage_access_permission_message\""))
        assertTrue(zhStrings.contains("name=\"open_system_settings\""))
    }

    @Test
    fun drawerProfileIsReadOnlyAndSettingsExposeIndependentAvatarAndNameEdits() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val entryStart = source.indexOf("internal fun UserProfileEntry(")
        val settingsStart = source.indexOf("internal fun AppSettingsScreen(")
        val entry = source.substring(entryStart, settingsStart)
        val settings = source.substring(settingsStart, source.indexOf("internal fun DeviceAssistantScreen("))
        assertFalse(entry.contains(".clickable("))
        assertFalse(entry.contains(".combinedClickable("))
        assertFalse(source.contains("internal fun UserProfileSheet("))
        assertTrue(settings.contains("EditableAvatar(userAvatarPath"))
        assertTrue(settings.contains("NameEditorDialog("))
        assertTrue(settings.contains("onProfileNameChange"))
        assertTrue(settings.contains("onProfileAvatarChange"))
    }

    @Test
    fun appDisplayNameUsesFloryxEverywhere() {
        val componentsSource = File("src/main/java/com/flowchat/app/presentation/common/FlowComponents.kt").readText()
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()

        assertTrue(strings.contains("<string name=\"app_name\">Floryx</string>"))
        assertTrue(zhStrings.contains("<string name=\"app_name\">Floryx</string>"))
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))
        assertTrue(componentsSource.contains("stringResource(R.string.app_name)"))
        assertTrue(componentsSource.contains("Color.Black"))
        assertTrue(componentsSource.contains("Color.White"))
        assertFalse(componentsSource.contains("FlowWordmarkBrush"))
        assertFalse(componentsSource.contains("\"Flow Chat\""))
        assertFalse(strings.contains(">Flow Chat<"))
        assertFalse(zhStrings.contains(">Flow Chat<"))
    }

    @Test
    fun chatViewModelDoesNotCreateDefaultConversationOnStartup() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatTaskRuntime.kt").readText()
        val initStart = source.indexOf("init {")
        val initEnd = source.indexOf("\n    fun", initStart)
        val initBlock = source.substring(initStart, initEnd)

        assertTrue(initStart >= 0)
        assertFalse(initBlock.contains("ensureInitialConversation"))
        assertFalse(initBlock.contains("createConversation"))
        assertFalse(initBlock.contains("deleteEmptyDefaultConversations"))
    }

    @Test
    fun blankAssistantCompletionIsMarkedFailedInsteadOfDisplayedAsDots() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatTaskRuntime.kt").readText()
        val screenSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()

        assertTrue(source.contains("ReplyPolicy.incompleteResult"))
        assertTrue(source.contains("content.isBlank()"))
        assertTrue(source.contains("finishAnswer(finalContent, complete = content.isNotBlank())"))
        assertTrue(source.contains("if (complete) MessageStatus.Complete else MessageStatus.Failed"))
        assertTrue(screenSource.contains("isWaitingForAssistant"))
        assertTrue(screenSource.contains("StreamingJumpingDots("))
        assertFalse(screenSource.contains("MessageStatus.Streaming -> \"...\""))
        assertTrue(screenSource.contains("R.string.empty_response_message"))
    }

    @Test
    fun assistantWaitingPlaceholderUsesBloomWaitingFlowerAndBloomMotionPrimitives() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val motionSource = File("src/main/java/com/flowchat/app/presentation/common/BloomMotion.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val jumpingStart = source.indexOf("private fun StreamingJumpingDots(")
        assertTrue(jumpingStart >= 0)
        val composerStart = source.indexOf("@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)", jumpingStart)
        val jumpingBlock = source.substring(jumpingStart, composerStart)

        assertTrue(jumpingBlock.contains("BloomWaitingFlower("))
        assertTrue(motionSource.contains("internal fun BloomWaitingFlower("))
        assertTrue(motionSource.contains("internal fun BloomSpinnerFlower("))
        assertTrue(motionSource.contains("internal fun BloomSettledMark("))
        assertTrue(motionSource.contains("internal fun BloomToolStatusIndicator("))
        assertTrue(motionSource.contains("internal fun BloomSendStreamingRing("))
        assertTrue(motionSource.contains("BloomPetalCount = 6"))
        assertTrue(motionSource.contains("rememberInfiniteTransition"))
        assertTrue(source.contains("BloomSpinnerFlower("))
        assertTrue(source.contains("BloomSettledMark("))
        assertTrue(source.contains("BloomToolStatusIndicator("))
        assertTrue(source.contains("BloomSendStreamingRing("))
        assertTrue(strings.contains("<string name=\"copied_message\">Copied</string>"))
        assertTrue(zhStrings.contains("<string name=\"copied_message\">已复制</string>"))
    }

    @Test
    fun composerRequestsFocusAndShowsKeyboardWhenInputIsUsed() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val activitySource = File("src/main/java/com/flowchat/app/MainActivity.kt").readText()
        val composerModifierStart = source.indexOf(".focusRequester(focusRequester)")
        val focusChangedStart = source.indexOf(".onFocusChanged", composerModifierStart)
        val pointerInputStart = source.indexOf(".pointerInput", focusChangedStart)
        val focusChangedBlock = source.substring(focusChangedStart, pointerInputStart)

        assertTrue(source.contains("FocusRequester"))
        assertTrue(source.contains("LocalSoftwareKeyboardController"))
        assertTrue(source.contains("InputMethodManager"))
        assertTrue(source.contains("focusRequester(focusRequester)"))
        assertTrue(composerModifierStart >= 0)
        assertTrue(focusChangedStart >= 0)
        assertTrue(pointerInputStart > focusChangedStart)
        assertTrue(source.contains("keyboardController?.show()"))
        assertTrue(source.contains("showSoftInput(view, InputMethodManager.SHOW_FORCED)"))
        assertTrue(source.contains("requestFocusAndShowKeyboard()"))
        assertFalse(focusChangedBlock.contains("showKeyboard()"))
        assertFalse(focusChangedBlock.contains("requestFocus()"))
        assertTrue(manifest.contains("android:windowSoftInputMode=\"adjustResize\""))
        assertTrue(activitySource.contains("SOFT_INPUT_ADJUST_RESIZE"))
    }

    @Test
    fun conversationSettingsKeepsSaveInTheFixedAppBarAndEditsLongPromptsOnTheirOwnPage() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val page = File("src/main/java/com/flowchat/app/presentation/common/FlowSettingsPage.kt").readText()
        val editors = File("src/main/java/com/flowchat/app/presentation/chat/SettingsEditors.kt").readText()
        val start = source.indexOf("internal fun ConversationSettingsScreen(")
        val settings = source.substring(start, source.indexOf("private fun EditableAvatar(", start))
        assertTrue(settings.contains("actions = {"))
        assertTrue(settings.contains("onClick = save"))
        assertTrue(settings.contains("SystemPromptEditor("))
        assertFalse(settings.contains("ModalBottomSheet("))
        assertTrue(page.contains("topBar = {"))
        assertTrue(page.contains("BackHandler(onBack = onBack)"))
        assertTrue(page.contains(".imePadding()"))
        assertTrue(editors.contains("fun SystemPromptEditor("))
    }

    @Test
    fun conversationModelAndEntityStoreAssistantProfile() {
        val modelSource = File("src/main/java/com/flowchat/app/domain/model/Conversation.kt").readText()
        val entitySource = File("src/main/java/com/flowchat/app/data/db/ConversationEntity.kt").readText()

        assertTrue(modelSource.contains("val assistantName: String = \"\""))
        assertTrue(modelSource.contains("val assistantAvatarPath: String? = null"))
        assertTrue(entitySource.contains("val assistantName: String"))
        assertTrue(entitySource.contains("val assistantAvatarPath: String?"))
        assertTrue(entitySource.contains("assistantName = assistantName"))
        assertTrue(entitySource.contains("assistantAvatarPath = assistantAvatarPath"))
    }

    @Test
    fun databaseMigratesAssistantProfileColumnsWithoutDestructiveMigration() {
        val databaseSource = File("src/main/java/com/flowchat/app/data/db/FlowChatDatabase.kt").readText()
        val appModuleSource = File("src/main/java/com/flowchat/app/di/AppModule.kt").readText()

        assertTrue(databaseSource.contains("version = 20"))
        assertTrue(databaseSource.contains("MIGRATION_19_20"))
        assertTrue(databaseSource.contains("MIGRATION_1_2"))
        assertTrue(databaseSource.contains("ALTER TABLE conversations ADD COLUMN assistantName TEXT NOT NULL DEFAULT ''"))
        assertTrue(databaseSource.contains("ALTER TABLE conversations ADD COLUMN assistantAvatarPath TEXT"))
        assertTrue(databaseSource.contains("MIGRATION_2_3"))
        assertTrue(appModuleSource.contains(".addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)"))
        assertFalse(appModuleSource.contains("fallbackToDestructiveMigration"))
    }

    @Test
    fun conversationSettingsIncludesAssistantAvatarPickerAndNickname() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val start = source.indexOf("internal fun ConversationSettingsScreen(")
        val settings = source.substring(start, source.indexOf("private fun AvatarEditButton(", start))
        assertTrue(settings.contains("copyAssistantAvatarToPrivateFile(context, conversation.id, uri)"))
        assertTrue(settings.contains("EditableAvatar(assistantAvatarPath"))
        assertTrue(settings.contains("NameEditorDialog(stringResource(R.string.assistant_name)"))
        assertTrue(settings.contains("onSave(assistantName, assistantAvatarPath, showAvatars, prompt"))
        assertFalse(settings.contains(".horizontalScroll("))
    }

    @Test
    fun chatScreenUsesAssistantProfileForTitleAndAssistantMessages() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val titleStart = source.indexOf("TopAppBar(")
        val titleEnd = source.indexOf("navigationIcon =", titleStart)
        val titleBlock = source.substring(titleStart, titleEnd)
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)

        assertTrue(titleBlock.contains("assistantName?.takeIf"))
        assertTrue(source.contains("MessageList(messages = state.messages, assistantAvatarPath = state.currentConversation?.assistantAvatarPath"))
        assertTrue(source.contains("internal fun MessageBubble(message: Message, assistantAvatarPath: String?, userAvatarPath: String?, showAvatars: Boolean, reasoning: Message?)"))
        assertTrue(bubbleBlock.contains("AssistantAvatar("))
        assertTrue(bubbleBlock.contains("if (isUser)"))
        assertTrue(bubbleBlock.contains("Column("))
        assertTrue(source.contains("private fun Conversation.displayAssistantTitle()"))
    }

    @Test
    fun conversationSettingsControlsMessageAvatarsForBothRoles() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val modelSource = File("src/main/java/com/flowchat/app/domain/model/Conversation.kt").readText()
        val entitySource = File("src/main/java/com/flowchat/app/data/db/ConversationEntity.kt").readText()
        val databaseSource = File("src/main/java/com/flowchat/app/data/db/FlowChatDatabase.kt").readText()
        val appModuleSource = File("src/main/java/com/flowchat/app/di/AppModule.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val sheetStart = source.indexOf("internal fun ConversationSettingsScreen(")
        val sheetEnd = source.indexOf("private fun EditableAvatar", sheetStart)
        val sheetBlock = source.substring(sheetStart, sheetEnd)
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("private fun StreamingJumpingDots", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)

        assertTrue(modelSource.contains("val showAvatars: Boolean = false"))
        assertTrue(entitySource.contains("val showAvatars: Boolean"))
        assertTrue(entitySource.contains("showAvatars = showAvatars"))
        assertTrue(databaseSource.contains("version = 20"))
        assertTrue(databaseSource.contains("MIGRATION_19_20"))
        assertTrue(source.contains("internal fun AssistantTimelineBubble("))
        assertTrue(source.contains("internal fun ThinkingBlockRow("))
        assertTrue(source.contains("internal fun ToolStepBlockRow("))
        assertTrue(source.contains("key(block.id)"))
        assertTrue(strings.contains("name=\"thinking_done_precise\""))
        assertTrue(zhStrings.contains("name=\"thinking_done_precise\""))
        assertTrue(databaseSource.contains("MIGRATION_2_3"))
        assertTrue(databaseSource.contains("ALTER TABLE conversations ADD COLUMN showAvatars INTEGER NOT NULL DEFAULT 0"))
        assertTrue(appModuleSource.contains(".addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)"))
        assertTrue(sheetBlock.contains("var showAvatars by rememberSaveable(conversation.id) { mutableStateOf(conversation.showAvatars) }"))
        assertTrue(sheetBlock.contains("Switch("))
        assertTrue(sheetBlock.contains("checked = showAvatars"))
        assertTrue(sheetBlock.contains("onValueChange = { showAvatars = it }"))
        assertTrue(sheetBlock.contains("R.string.show_avatars"))
        assertTrue(sheetBlock.contains("onSave(assistantName, assistantAvatarPath, showAvatars, prompt"))
        assertTrue(source.replace(Regex("\\s+"), " ").contains("MessageList(messages = state.messages, assistantAvatarPath = state.currentConversation?.assistantAvatarPath, userAvatarPath = userAvatarPath, showAvatars = state.currentConversation?.showAvatars == true"))
        assertTrue(source.contains("internal fun MessageBubble(message: Message, assistantAvatarPath: String?, userAvatarPath: String?, showAvatars: Boolean, reasoning: Message?)"))
        assertTrue(bubbleBlock.contains("if (showAvatars)"))
        assertTrue(bubbleBlock.contains("if (isUser)"))
        assertTrue(bubbleBlock.contains("ProfileAvatar("))
        assertTrue(bubbleBlock.contains("AssistantAvatar("))
        assertTrue(strings.contains("<string name=\"show_avatars\">Show avatars</string>"))
        assertTrue(zhStrings.contains("name=\"show_avatars\""))
    }

    @Test
    fun composerHasThinkingControlAndMessagesRenderReasoningContent() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val viewModelSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatTaskRuntime.kt").readText()
        val requestFactorySource = File("src/main/java/com/flowchat/app/domain/chat/ChatRequestFactory.kt").readText()
        val modelSource = File("src/main/java/com/flowchat/app/domain/model/Conversation.kt").readText()
        val entitySource = File("src/main/java/com/flowchat/app/data/db/ConversationEntity.kt").readText()
        val messageSource = File("src/main/java/com/flowchat/app/domain/model/Message.kt").readText()
        val messageEntitySource = File("src/main/java/com/flowchat/app/data/db/MessageEntity.kt").readText()
        val databaseSource = File("src/main/java/com/flowchat/app/data/db/FlowChatDatabase.kt").readText()
        val appModuleSource = File("src/main/java/com/flowchat/app/di/AppModule.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val sheetStart = source.indexOf("internal fun ConversationSettingsScreen(")
        val sheetEnd = source.indexOf("private fun EditableAvatar", sheetStart)
        val sheetBlock = source.substring(sheetStart, sheetEnd)
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("private fun StreamingJumpingDots", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)
        val bottomBarStart = source.indexOf("bottomBar = {")
        val bottomBarEnd = source.indexOf(") { padding ->", bottomBarStart)
        val bottomBarBlock = source.substring(bottomBarStart, bottomBarEnd)
        val composerStart = source.indexOf("internal fun MessageComposer(")
        val composerEnd = source.indexOf("@OptIn(ExperimentalMaterial3Api::class)", composerStart)
        val composerBlock = source.substring(composerStart, composerEnd)

        assertTrue(modelSource.contains("val enableThinking: Boolean = true"))
        assertTrue(entitySource.contains("val enableThinking: Boolean"))
        assertTrue(entitySource.contains("enableThinking = enableThinking"))
        assertTrue(messageSource.contains("val reasoningContent: String = \"\""))
        assertTrue(messageSource.contains("val reasoningDurationMillis: Long = 0L"))
        assertTrue(messageEntitySource.contains("val reasoningContent: String"))
        assertTrue(messageEntitySource.contains("val reasoningDurationMillis: Long"))
        assertTrue(messageEntitySource.contains("reasoningContent = reasoningContent"))
        assertTrue(messageEntitySource.contains("reasoningDurationMillis = reasoningDurationMillis"))
        assertTrue(databaseSource.contains("version = 20"))
        assertTrue(databaseSource.contains("MIGRATION_19_20"))
        assertTrue(source.contains("internal fun AssistantTimelineBubble("))
        assertTrue(source.contains("internal fun ThinkingBlockRow("))
        assertTrue(source.contains("internal fun ToolStepBlockRow("))
        assertTrue(source.contains("key(block.id)"))
        assertTrue(strings.contains("name=\"thinking_done_precise\""))
        assertTrue(zhStrings.contains("name=\"thinking_done_precise\""))
        assertTrue(databaseSource.contains("MIGRATION_3_4"))
        assertTrue(databaseSource.contains("ALTER TABLE conversations ADD COLUMN enableThinking INTEGER NOT NULL DEFAULT 0"))
        assertTrue(databaseSource.contains("ALTER TABLE messages ADD COLUMN reasoningContent TEXT NOT NULL DEFAULT ''"))
        assertTrue(databaseSource.contains("MIGRATION_4_5"))
        assertTrue(databaseSource.contains("ALTER TABLE messages ADD COLUMN reasoningDurationMillis INTEGER NOT NULL DEFAULT 0"))
        assertTrue(appModuleSource.contains(".addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)"))
        assertFalse(sheetBlock.contains("var enableThinking"))
        assertFalse(sheetBlock.contains("R.string.deep_thinking"))
        assertFalse(sheetBlock.contains("checked = enableThinking"))
        assertTrue(composerBlock.contains("ThinkingModeControl("))
        assertTrue(sheetBlock.contains("onSave(assistantName, assistantAvatarPath, showAvatars, prompt"))
        assertFalse(bottomBarBlock.contains("thinkingEnabled ="))
        assertFalse(bottomBarBlock.contains("onToggleThinking"))
        assertFalse(composerBlock.contains("thinkingEnabled: Boolean"))
        assertFalse(composerBlock.contains("onToggleThinking: () -> Unit"))
        assertFalse(composerBlock.contains("R.string.deep_thinking"))
        assertFalse(composerBlock.contains("onClick = onToggleThinking"))
        assertFalse(composerBlock.contains("if (thinkingEnabled)"))
        assertFalse(composerBlock.contains("DeepThinkingIcon("))
        assertFalse(composerBlock.contains("Icons.Filled.Psychology"))
        assertFalse(source.contains("private fun DeepThinkingIcon("))
        assertFalse(viewModelSource.contains("fun toggleThinking()"))
        assertTrue(requestFactorySource.contains("enableThinking = conversation.enableThinking"))
        assertTrue(bubbleBlock.contains("message.reasoningContent"))
        assertTrue(bubbleBlock.contains("ReasoningBubble("))
        assertTrue(bubbleBlock.contains("val hasReasoning = !isUser && reasoning != null"))
        assertTrue(bubbleBlock.contains("val isWaitingForAssistant ="))
        assertTrue(bubbleBlock.contains("message.content.isBlank() && !hasReasoning"))
        assertTrue(bubbleBlock.contains("val shouldShowContentBubble ="))
        assertTrue(bubbleBlock.contains("if (shouldShowContentBubble)"))
        assertTrue(source.contains("internal fun ReasoningBubble("))
        assertTrue(source.contains("R.string.thinking_in_progress"))
        assertTrue(source.contains("R.string.thinking_done"))
        assertTrue(source.contains("R.string.thinking_stopped"))
        assertTrue(source.contains("message.status == MessageStatus.Stopped"))
        assertTrue(source.contains("R.string.thinking_expand"))
        assertTrue(source.contains("R.string.thinking_collapse"))
        assertTrue(source.contains("val elapsedSeconds ="))
        assertTrue(source.contains("message.reasoningDurationMillis"))
        assertFalse(source.contains("message.updatedAt - message.createdAt"))
        val reasoningBlock = source.substringAfter("internal fun ReasoningBubble(").substringBefore("private fun formatMessageTime(")
        assertTrue(reasoningBlock.contains("onClick = { expanded = !expanded }"))
        assertTrue(reasoningBlock.contains("indication = null"))
        assertTrue(source.contains("text = message.reasoningContent"))
        assertFalse(source.contains("R.string.thinking_block"))
        assertTrue(strings.contains("<string name=\"thinking_in_progress\">Thinking...</string>"))
        assertTrue(strings.contains("<string name=\"thinking_done\">Thought for %1${'$'}d sec</string>"))
        assertTrue(strings.contains("<string name=\"thinking_expand\">Expand</string>"))
        assertTrue(strings.contains("<string name=\"thinking_collapse\">Collapse</string>"))
        assertTrue(zhStrings.contains("name=\"thinking_in_progress\""))
        assertTrue(zhStrings.contains("name=\"thinking_done\""))
        assertTrue(zhStrings.contains("name=\"thinking_expand\""))
        assertTrue(zhStrings.contains("name=\"thinking_collapse\""))
        assertFalse(strings.contains("name=\"thinking_block\""))
        assertFalse(zhStrings.contains("name=\"thinking_block\""))
        assertFalse(strings.contains("name=\"deep_thinking\""))
        assertFalse(zhStrings.contains("name=\"deep_thinking\""))
    }

    @Test
    fun avatarEditingUsesLibraryIconsAndAnAccessibleTouchTarget() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val start = source.indexOf("private fun EditableAvatar(")
        val end = source.indexOf("private fun ProfileAvatar(", start)
        val avatar = source.substring(start, end)
        assertTrue(source.contains("EditableAvatar(userAvatarPath"))
        assertTrue(source.contains("EditableAvatar(assistantAvatarPath"))
        assertTrue(avatar.contains(".align(Alignment.BottomEnd)"))
        assertTrue(avatar.contains(".size(48.dp)"))
        assertTrue(avatar.contains(".background(MaterialTheme.colorScheme.primary, CircleShape)"))
        assertTrue(avatar.contains("Icons.Outlined.Edit"))
        assertFalse(avatar.contains("Canvas("))
    }

    @Test
    fun messageBubbleSupportsCopyAndTextSelectionActions() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("private fun StreamingJumpingDots", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)

        assertTrue(bubbleBlock.contains("detectTapGestures(onLongPress = {"))
        assertTrue(bubbleBlock.contains("onLongClick(label = messageActionsLabel)"))
        assertFalse(bubbleBlock.contains("onClick = {}"))
        assertTrue(bubbleBlock.contains("showMessageActions = true"))
        assertTrue(bubbleBlock.contains("DropdownMenu("))
        assertTrue(bubbleBlock.contains("DropdownMenuItem("))
        assertTrue(bubbleBlock.contains("clipboardManager.setText(AnnotatedString(copyText))"))
        assertTrue(bubbleBlock.contains("showTextSelection = true"))
        assertTrue(bubbleBlock.contains("SelectionContainer"))
        assertTrue(bubbleBlock.contains("R.string.copy_message"))
        assertTrue(bubbleBlock.contains("R.string.select_text"))
        assertTrue(strings.contains("<string name=\"copy_message\">Copy</string>"))
        assertTrue(strings.contains("<string name=\"select_text\">Select text</string>"))
        assertTrue(zhStrings.contains("<string name=\"copy_message\">复制</string>"))
        assertTrue(zhStrings.contains("<string name=\"select_text\">选取文字</string>"))
    }
    @Test
    fun paperMessagesUseTransparentAssistantAndTintedUserSurfaces() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("private fun StreamingJumpingDots", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)

        assertTrue(bubbleBlock.contains("if (isUser) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .65f) else Color.Transparent"))
        assertTrue(bubbleBlock.contains("if (isUser) drawLine(messageRule"))
        assertTrue(bubbleBlock.contains("MaterialTheme.colorScheme.onBackground"))
        assertFalse(bubbleBlock.contains("MaterialTheme.colorScheme.surfaceVariant\n    }"))
        assertTrue(bubbleBlock.contains("containerColor = bubbleColor"))
        assertTrue(bubbleBlock.contains("contentColor = bubbleContentColor"))
    }

    @Test
    fun messageActionsKeepCopyAndSelectionWithoutTimestamps() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val bubble = source.substring(source.indexOf("internal fun MessageBubble("), source.indexOf("private fun StreamingJumpingDots"))
        assertFalse(bubble.contains("text = messageTime"))
        assertTrue(bubble.contains("R.string.copy_message"))
        assertTrue(bubble.contains("R.string.select_text"))
        assertTrue(bubble.contains("clipboardManager.setText(AnnotatedString(copyText))"))
    }

    @Test
    fun composerUsesSingleRowPillWithFloatingModelAndThinkingSheet() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val bottomBarStart = source.indexOf("bottomBar = {")
        val bottomBarEnd = source.indexOf(") { padding ->", bottomBarStart)
        val bottomBarBlock = source.substring(bottomBarStart, bottomBarEnd)
        val composerStart = source.indexOf("internal fun MessageComposer(")
        val composerEnd = source.indexOf("@OptIn(ExperimentalMaterial3Api::class)", composerStart)
        val composerBlock = source.substring(composerStart, composerEnd)
        val modelSwitchStart = source.indexOf("private fun ModelSwitchButton(")
        val modelSwitchEnd = source.indexOf("private fun configuredModelOptions(", modelSwitchStart)
        val modelSwitchBlock = source.substring(modelSwitchStart, modelSwitchEnd)
        val optionsStart = source.indexOf("private fun configuredModelOptions(")
        val optionsEnd = source.indexOf("private data class ComposerModelOption", optionsStart)
        val optionsBlock = source.substring(optionsStart, optionsEnd)
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()

        assertTrue(bottomBarBlock.contains("providers = state.providers"))
        assertTrue(bottomBarBlock.contains("currentConversation = state.currentConversation"))
        assertTrue(bottomBarBlock.contains("onSelectModel = viewModel::updateConversationModel"))
        assertTrue(composerBlock.contains("providers: List<ProviderConfig>"))
        assertTrue(composerBlock.contains("currentConversation: Conversation?"))
        assertTrue(composerBlock.contains("onSelectModel: (ProviderConfig, String) -> Unit"))
        assertTrue(composerBlock.contains("configuredModelOptions(providers, providerModelOptions, currentConversation)"))
        assertTrue(composerBlock.contains("val currentProvider = providers.firstOrNull { provider -> provider.id == currentConversation?.providerId }"))
        assertTrue(composerBlock.contains("animateFloatAsState("))
        assertTrue(composerBlock.contains("WindowInsets.isImeVisible"))
        assertTrue(composerBlock.contains("val showInlineControls = !isCompactHeight && (isImeVisible || modelSheetOpen)"))
        assertTrue(composerBlock.contains("Layout("))
        assertTrue(composerBlock.contains("ContextWindowIndicator(contextWindow, enabled = enabled && showInlineControls)"))
        assertTrue(composerBlock.contains("ModelSwitchSheet("))
        assertTrue(composerBlock.contains("modelSwitch(false, true)"))
        assertFalse(composerBlock.contains("showFloatingControls"))
        assertFalse(composerBlock.contains("slideInVertically"))
        assertTrue(composerBlock.contains("enabled = enabled && !isStreaming && modelOptions.isNotEmpty()"))
        assertTrue(composerBlock.contains("onSelectModel = onSelectModel"))
        assertTrue(composerBlock.contains("modelSheetOpen = true; onOpenModelOptions()"))
        assertFalse(modelSwitchBlock.contains("IconButton("))
        assertTrue(modelSwitchBlock.contains("ModalBottomSheet("))
        assertTrue(modelSwitchBlock.contains("DropdownMenuItem("))
        assertTrue(modelSwitchBlock.contains("ProviderLogoImage("))
        assertTrue(modelSwitchBlock.contains("onThinkingEnabledChange"))
        assertTrue(modelSwitchBlock.contains("onThinkingEffortChange"))
        assertTrue(modelSwitchBlock.contains("ThinkingSlider("))
        assertTrue(modelSwitchBlock.contains("currentModelName?.takeIf"))
        assertTrue(modelSwitchBlock.contains("option.provider.displayName"))
        assertTrue(modelSwitchBlock.contains("option.modelName"))
        assertTrue(modelSwitchBlock.contains("onSelectModel(option.provider, option.modelName)"))
        assertTrue(modelSwitchBlock.contains("R.string.switch_model"))
        assertTrue(optionsBlock.contains("providers.asSequence()"))
        assertTrue(optionsBlock.contains("filter { provider -> provider.isEnabled }"))
        assertTrue(optionsBlock.contains("filter { provider -> provider.baseUrl.isNotBlank() }"))
        assertTrue(optionsBlock.contains("filter { provider -> provider.defaultModel.isNotBlank() }"))
        assertTrue(optionsBlock.contains("flatMap { provider ->"))
        assertTrue(optionsBlock.contains("fetched ?: recognizedProviderModelNames(provider)"))
        assertTrue(optionsBlock.contains("ComposerModelOption(provider = provider, modelName = modelName)"))
        assertTrue(source.contains("private fun recognizedProviderModelNames(provider: ProviderConfig): List<String>"))
        assertTrue(source.contains("listOf(provider.defaultModel.trim(), \"deepseek-flash\", \"deepseek-v4-pro\", \"deepseek-v4-flash\")"))
        assertTrue(source.contains("distinctBy { modelName -> modelName.lowercase() }"))
        assertTrue(source.contains("private fun providerLogoRes(providerName: String?): Int?"))
        assertTrue(source.contains("val logoRes = providerLogoRes(providerName)"))
        assertTrue(source.contains("Icons.Outlined.Hub"))
        assertTrue(source.contains("R.drawable.provider_openai"))
        assertTrue(source.contains("R.drawable.provider_claude"))
        assertTrue(source.contains("R.drawable.provider_deepseek"))
        assertTrue(source.contains("R.drawable.provider_gemini"))
        assertTrue(source.contains("else -> null"))
        assertTrue(strings.contains("<string name=\"switch_model\">Switch model</string>"))
        assertTrue(zhStrings.contains("name=\"switch_model\""))

        val contextIndicatorSource = File("src/main/java/com/flowchat/app/presentation/chat/ContextWindowIndicator.kt").readText()
        assertTrue(contextIndicatorSource.contains("focusable = false"))
        assertFalse(contextIndicatorSource.contains("R.string.context_window_model"))
        assertFalse(contextIndicatorSource.contains("R.string.context_window_output_reserve"))
    }

    @Test
    fun composerPreservesSendStopAndEmptyInputGuards() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val composer = source.substring(source.indexOf("internal fun MessageComposer("),
            source.indexOf("private fun ModelSwitchButton("))
        assertTrue(composer.contains("val hasInput = value.isNotBlank() || pendingAttachments.isNotEmpty()"))
        assertTrue(composer.contains("if (value.isBlank() && pendingAttachments.isEmpty()) return"))
        assertTrue(composer.contains("onClick = if (isStreaming) onStop else ::submitMessage"))
        assertTrue(composer.contains("enabled = (enabled && hasInput && !isAttachmentLoading) || isStreaming"))
    }

    @Test
    fun composerClearsTextFieldAfterSubmittingMessage() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val composerStart = source.indexOf("internal fun MessageComposer(")
        val composerEnd = source.indexOf("@OptIn(ExperimentalMaterial3Api::class)", composerStart)
        val composerBlock = source.substring(composerStart, composerEnd)

        assertTrue(composerBlock.contains("fun submitMessage()"))
        assertTrue(composerBlock.contains("if (!enabled) return"))
        assertTrue(composerBlock.contains("if (value.isBlank() && pendingAttachments.isEmpty()) return"))
        assertTrue(composerBlock.contains("onSend()"))
        assertTrue(composerBlock.contains("onValueChange(\"\")"))
        assertTrue(composerBlock.contains("keyboardActions = KeyboardActions(onSend = { submitMessage() })"))
        assertTrue(composerBlock.contains("onClick = if (isStreaming) onStop else ::submitMessage"))
    }

    @Test
    fun chatScreenDisplaysToolCallsAsTimelineMessagesWhenAgentUsesTools() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val uiStateSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatUiState.kt").readText()
        val messageSource = File("src/main/java/com/flowchat/app/domain/model/Message.kt").readText()
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("internal fun ReasoningBubble", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)

        assertTrue(messageSource.contains("Tool(\"tool\")"))
        assertTrue(uiStateSource.contains("toolCallStatus").not())
        assertTrue(source.contains("state.toolCallStatus").not())
        assertTrue(source.contains("ToolCallStatusCard(").not())
        assertTrue(source.contains("internal fun ToolCallBubble("))
        assertTrue(bubbleBlock.contains("if (message.role == MessageRole.Tool)"))
        assertTrue(bubbleBlock.contains("ToolCallBubble(message)"))
        assertTrue(messageSource.contains("Cancelled"))
        assertTrue(source.contains("private fun localizedToolAction("))
        assertTrue(source.contains("MessageStatus.Streaming -> R.string.tool_action_running"))
        assertTrue(source.contains("MessageStatus.Complete -> R.string.tool_action_complete"))
        assertTrue(source.contains("MessageStatus.Cancelled -> R.string.tool_action_cancelled"))
        assertTrue(source.contains("MessageStatus.Failed -> R.string.tool_action_failed"))
        assertTrue(source.contains("MessageStatus.Streaming -> MaterialTheme.colorScheme.primary"))
        assertTrue(source.contains("MessageStatus.Failed -> MaterialTheme.colorScheme.error"))
        assertTrue(strings.contains("name=\"tool_action_running\""))
        assertTrue(strings.contains("name=\"tool_action_complete\""))
        assertTrue(strings.contains("name=\"tool_action_cancelled\""))
        assertTrue(strings.contains("name=\"tool_action_device_status\""))
        assertFalse(strings.contains("Calling tool:"))
        assertFalse(strings.contains("Tool complete:"))
        assertTrue(zhStrings.contains("name=\"tool_action_running\""))
        assertTrue(zhStrings.contains("name=\"tool_action_complete\""))
        assertTrue(zhStrings.contains("name=\"tool_action_cancelled\""))
        assertTrue(source.contains("CalendarEventSave.ToolName -> stringResource(R.string.tool_action_save_calendar_event)"))
        assertTrue(source.contains("CalendarTimeEdit.ToolName -> stringResource(R.string.tool_action_edit_calendar_time)"))
        assertTrue(source.contains("TaskEffectRegistry.VerifyToolName -> stringResource(R.string.tool_action_verify_task_effect)"))
        assertTrue(source.contains("WorkspaceToolDefinitions.Read -> stringResource(R.string.tool_action_workspace_read)"))
        assertTrue(source.contains("TaskContextTools.Read -> stringResource(R.string.tool_action_read_task_history)"))
        assertTrue(strings.contains("name=\"tool_action_save_calendar_event\""))
        assertTrue(zhStrings.contains("name=\"tool_action_save_calendar_event\""))
        assertTrue(strings.contains("name=\"tool_action_edit_calendar_time\""))
        assertTrue(zhStrings.contains("name=\"tool_action_edit_calendar_time\""))
    }

    @Test
    fun assistantReplyContentExpandsNearScreenWidthInsteadOfFixedLegacyBubbleWidth() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val bubbleStart = source.indexOf("internal fun MessageBubble(")
        val bubbleEnd = source.indexOf("if (showTextSelection)", bubbleStart)
        val bubbleBlock = source.substring(bubbleStart, bubbleEnd)

        assertTrue(source.contains("import androidx.compose.ui.platform.LocalConfiguration"))
        assertTrue(bubbleBlock.contains("val screenWidth = LocalConfiguration.current.screenWidthDp.dp"))
        assertTrue(bubbleBlock.contains("val assistantMaxWidth = minOf(FlowLayout.ContentWidth - FlowLayout.Gutter * 2, screenWidth - FlowLayout.Gutter * 2)"))
        assertTrue(bubbleBlock.contains("val bubbleMaxWidth = if (isUser)"))
        assertTrue(bubbleBlock.contains("minOf(480.dp, assistantMaxWidth * .9f - if (showAvatars) 46.dp else 0.dp)"))
        assertTrue(bubbleBlock.contains("assistantMaxWidth"))
        assertTrue(bubbleBlock.contains("if (isUser)"))
        assertTrue(bubbleBlock.contains("Column("))
    }

    @Test
    fun compactHeightUsesSingleRowComposerCollapsesTopBarWithImeAndMovesJumpButtonBesideList() {
        val screenSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val listSource = File("src/main/java/com/flowchat/app/presentation/chat/MessageList.kt").readText()
        val composerStart = screenSource.indexOf("internal fun MessageComposer(")
        val composerEnd = screenSource.indexOf("private fun ModelSwitchButton(", composerStart)
        val composerBlock = screenSource.substring(composerStart, composerEnd)
        val topBarBlock = screenSource.substring(screenSource.indexOf("topBar = {"), screenSource.indexOf("bottomBar =", screenSource.indexOf("topBar = {")))

        assertTrue(topBarBlock.contains("if (!drawerButtonInComposer)"))
        assertTrue(composerBlock.contains("val isCompactHeight = LocalConfiguration.current.screenHeightDp < 480"))
        assertTrue(composerBlock.contains("BasicTextField("))
        assertTrue(composerBlock.contains("composer-options"))
        assertTrue(composerBlock.contains("CompactComposerOptionsSheet("))
        assertTrue(listSource.contains("val useSideJumpRail = isCompactHeight && configuration.screenWidthDp >= 480"))
        assertTrue(listSource.contains("FilledTonalIconButton("))
        assertTrue(listSource.contains("testTag(\"jump-to-latest\")"))
    }

    @Test
    fun composerExpansionAndImeResizeKeepMessageListSynchronizedWithoutPerFrameRecomposition() {
        val screenSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val listSource = File("src/main/java/com/flowchat/app/presentation/chat/MessageList.kt").readText()
        val chatStart = screenSource.indexOf("fun ChatScreen(")
        val scaffoldStart = screenSource.indexOf("Scaffold(", chatStart)
        val chatHeaderBlock = screenSource.substring(chatStart, scaffoldStart)
        val composerStart = screenSource.indexOf("internal fun MessageComposer(")
        val composerEnd = screenSource.indexOf("private fun ModelSwitchButton(", composerStart)
        val composerBlock = screenSource.substring(composerStart, composerEnd)

        assertTrue(chatHeaderBlock.contains("derivedStateOf"))
        assertTrue(composerBlock.contains("val expandProgressState = animateFloatAsState("))
        assertTrue(composerBlock.contains("derivedStateOf { showInlineControls || expandProgressState.value > 0.01f }"))
        assertFalse(composerBlock.contains("animateDpAsState("))
        assertTrue(listSource.contains("listState.requestScrollToItem(currentBottomAnchorIndex)"))
        assertFalse(listSource.contains("withFrameNanos"))
    }

    @Test
    fun appSettingsExposesBehaviorPolicyToggleWithTranslations() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val settings = source.substring(source.indexOf("internal fun AppSettingsScreen("), source.indexOf("internal fun DeviceAssistantScreen("))
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()

        assertTrue(settings.contains("R.string.behavior_policy_title"))
        assertFalse(settings.contains("R.string.behavior_policy_subtitle"))
        assertTrue(settings.contains("!appSettings.behaviorPolicyEnabled"))
        assertTrue(settings.contains("onBehaviorPolicyChange(!it)"))
        assertTrue(strings.contains("<string name=\"behavior_policy_title\">Uncensored mode</string>"))
        assertFalse(strings.contains("name=\"behavior_policy_subtitle\""))
        assertTrue(zhStrings.contains("<string name=\"behavior_policy_title\">无审查模式</string>"))
        assertFalse(zhStrings.contains("name=\"behavior_policy_subtitle\""))
    }

    @Test
    fun conversationSettingsProvidesPresetBarAndThreeOptionSaveDialog() {
        val chatSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val presetSource = File("src/main/java/com/flowchat/app/presentation/chat/ConversationPresetSettings.kt").readText()
        val dbSource = File("src/main/java/com/flowchat/app/data/db/FlowChatDatabase.kt").readText()
        val appModuleSource = File("src/main/java/com/flowchat/app/di/AppModule.kt").readText()
        val start = chatSource.indexOf("internal fun ConversationSettingsScreen(")
        val settings = chatSource.substring(start, chatSource.indexOf("private fun EditableName(", start))
        val drawerStart = chatSource.indexOf("ModalDrawerSheet(")
        val drawerEnd = chatSource.indexOf("Scaffold(", drawerStart)
        val drawerBlock = chatSource.substring(drawerStart, drawerEnd)

        assertTrue(settings.contains("ConversationPresetBar("))
        assertTrue(settings.contains("SaveConversationChoiceDialog("))
        assertTrue(settings.contains("SavePresetDialog("))
        assertTrue(settings.contains("DeletePresetConfirmDialog("))
        assertTrue(settings.contains("RemoveDefaultPresetDialog("))
        assertTrue(settings.contains("matchesActivePreset"))
        assertTrue(presetSource.contains("animateItem("))
        assertTrue(presetSource.contains("conversation_save_as_preset"))
        assertTrue(presetSource.contains("conversation_save_only"))
        assertTrue(presetSource.contains("conversation_save_cancel"))
        assertTrue(dbSource.contains("MIGRATION_17_18"))
        assertTrue(dbSource.contains("MIGRATION_18_19"))
        assertTrue(dbSource.contains("MIGRATION_19_20"))
        assertTrue(appModuleSource.contains("MIGRATION_17_18"))
        assertTrue(appModuleSource.contains("MIGRATION_18_19"))
        assertTrue(appModuleSource.contains("MIGRATION_19_20"))
        assertFalse(drawerBlock.contains("Preset"))
    }

    @Test
    fun completedRepliesHideUncertainFooterAndAvoidCannedToolPrefaces() {
        val chatScreenSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val panelSource = File("src/main/java/com/flowchat/app/presentation/chat/TaskStatusPanel.kt").readText()
        val replyPolicySource = File("src/main/java/com/flowchat/app/domain/chat/ReplyPolicy.kt").readText()

        assertFalse(chatScreenSource.contains("ChatRecoveryActions("))
        assertFalse(panelSource.contains("ChatRecoveryActions("))

        assertTrue(chatScreenSource.contains("internal fun ActivityGroupRow("))
        assertTrue(replyPolicySource.contains("Before your first tool call on a task"))
        assertTrue(replyPolicySource.contains("Group related consecutive tool calls"))

        assertFalse(replyPolicySource.contains("fun toolPreface"))
        assertFalse(replyPolicySource.contains("fun contextPreparation"))
        assertFalse(replyPolicySource.contains("正在运行命令，结果会在完成后汇总"))
    }

    @Test
    fun appSettingsDisplaysAboutVersionRowWithTranslations() {
        val source = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val settings = source.substring(source.indexOf("internal fun AppSettingsScreen("), source.indexOf("internal fun DeviceAssistantScreen("))
        val strings = File("src/main/res/values/strings.xml").readText()
        val zhStrings = File("src/main/res/values-zh-rCN/strings.xml").readText()

        assertTrue(settings.contains("R.string.settings_about"))
        assertTrue(settings.contains("R.string.settings_about_version"))
        assertTrue(settings.contains("BuildConfig.VERSION_NAME"))
        assertTrue(settings.contains("BuildConfig.VERSION_CODE"))
        assertTrue(strings.contains("name=\"settings_about\""))
        assertTrue(strings.contains("name=\"settings_about_version\""))
        assertTrue(zhStrings.contains("name=\"settings_about\""))
        assertTrue(zhStrings.contains("name=\"settings_about_version\""))
    }

    @Test
    fun appSettingsUsesRigidSquareMetallicSwitchForFourTargetToggles() {
        val components = File("src/main/java/com/flowchat/app/presentation/common/FlowComponents.kt").readText()
        val chatSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val settings = chatSource.substring(chatSource.indexOf("internal fun AppSettingsScreen("), chatSource.indexOf("internal fun DeviceAssistantScreen("))
        val squareSwitchBody = components.substring(components.indexOf("fun FlowSquareMetallicSwitch("))

        assertTrue(components.contains("squareMetallic: Boolean = false"))
        assertTrue(squareSwitchBody.contains("animateFloatAsState("))
        assertTrue(squareSwitchBody.contains("CubicBezierEasing("))
        assertFalse(squareSwitchBody.contains("spring("))
        assertTrue(settings.contains("Modifier.testTag(\"floating_ball\"), squareMetallic = true"))
        assertTrue(settings.contains("Modifier.testTag(\"photo_answer_enabled\"), squareMetallic = true"))
        assertTrue(settings.contains("Modifier.testTag(\"usage_tracking\"), squareMetallic = true"))
        assertTrue(settings.contains("Modifier.testTag(\"behavior_policy\"),\n                squareMetallic = true") ||
            settings.contains("Modifier.testTag(\"behavior_policy\"),\r\n                squareMetallic = true"))
    }

    @Test
    fun conversationSettingsBlocksBackConfirmSaveWhileAvatarLoading() {
        val chatSource = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val editorsSource = File("src/main/java/com/flowchat/app/presentation/chat/SettingsEditors.kt").readText()
        val start = chatSource.indexOf("internal fun ConversationSettingsScreen(")
        val end = chatSource.indexOf("private fun EditableName(", start)
        val settings = chatSource.substring(start, end)

        assertTrue(editorsSource.contains("saveEnabled: Boolean = true"))
        assertTrue(editorsSource.contains("TextButton(onClick = onSave, enabled = saveEnabled)"))
        assertTrue(settings.contains("UnsavedSettingsDialog("))
        assertTrue(settings.contains("onSave = { if (!avatarLoading) commitSave() }"))
        assertTrue(settings.contains("saveEnabled = !avatarLoading"))
    }
}

private data class RgbaPng(
    val width: Int,
    val height: Int,
    val pixels: ByteArray
) {
    fun alphaAt(x: Int, y: Int): Int = pixels[((y * width + x) * 4) + 3].toInt() and 0xFF

    fun countPixels(predicate: (x: Int, y: Int, r: Int, g: Int, b: Int, alpha: Int) -> Boolean): Int {
        var count = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val offset = (y * width + x) * 4
                val r = pixels[offset].toInt() and 0xFF
                val g = pixels[offset + 1].toInt() and 0xFF
                val b = pixels[offset + 2].toInt() and 0xFF
                val alpha = pixels[offset + 3].toInt() and 0xFF
                if (predicate(x, y, r, g, b, alpha)) {
                    count++
                }
            }
        }
        return count
    }
}

private fun decodeRgbaPng(file: File): RgbaPng {
    val bytes = file.readBytes()
    require(bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)))

    var offset = 8
    var width = 0
    var height = 0
    var bitDepth = 0
    var colorType = 0
    val idat = ByteArrayOutputStream()

    while (offset < bytes.size) {
        val length = readPngInt(bytes, offset)
        val type = String(bytes, offset + 4, 4, StandardCharsets.US_ASCII)
        val dataOffset = offset + 8
        when (type) {
            "IHDR" -> {
                width = readPngInt(bytes, dataOffset)
                height = readPngInt(bytes, dataOffset + 4)
                bitDepth = bytes[dataOffset + 8].toInt() and 0xFF
                colorType = bytes[dataOffset + 9].toInt() and 0xFF
            }
            "IDAT" -> idat.write(bytes, dataOffset, length)
            "IEND" -> break
        }
        offset = dataOffset + length + 4
    }

    require(bitDepth == 8 && (colorType == 2 || colorType == 6)) {
        "${file.name} must be 8-bit RGB or RGBA PNG, got bitDepth=$bitDepth colorType=$colorType"
    }

    val inflated = InflaterInputStream(ByteArrayInputStream(idat.toByteArray())).readBytes()
    val channels = if (colorType == 6) 4 else 3
    val stride = width * channels
    val pixels = ByteArray(height * width * 4)
    var sourceOffset = 0
    var previous = ByteArray(stride)

    repeat(height) { y ->
        val filter = inflated[sourceOffset++].toInt() and 0xFF
        val row = inflated.copyOfRange(sourceOffset, sourceOffset + stride)
        sourceOffset += stride

        for (index in row.indices) {
            val raw = row[index].toInt() and 0xFF
            val left = if (index >= channels) row[index - channels].toInt() and 0xFF else 0
            val up = previous[index].toInt() and 0xFF
            val upLeft = if (index >= channels) previous[index - channels].toInt() and 0xFF else 0
            val value = when (filter) {
                0 -> raw
                1 -> raw + left
                2 -> raw + up
                3 -> raw + ((left + up) / 2)
                4 -> raw + paethPredictor(left, up, upLeft)
                else -> error("Unsupported PNG filter: $filter")
            }
            row[index] = (value and 0xFF).toByte()
        }

        for (x in 0 until width) {
            val source = x * channels
            val destination = (y * width + x) * 4
            row.copyInto(pixels, destination, source, source + 3)
            pixels[destination + 3] = if (channels == 4) row[source + 3] else (-1).toByte()
        }
        previous = row
    }

    return RgbaPng(width, height, pixels)
}

private fun readPngInt(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) shl 24) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
        (bytes[offset + 3].toInt() and 0xFF)

private fun readPngDimensions(file: File): Pair<Int, Int> {
    val bytes = file.readBytes()
    require(bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)))
    return readPngInt(bytes, 16) to readPngInt(bytes, 20)
}

private fun paethPredictor(left: Int, up: Int, upLeft: Int): Int {
    val estimate = left + up - upLeft
    val leftDistance = kotlin.math.abs(estimate - left)
    val upDistance = kotlin.math.abs(estimate - up)
    val upLeftDistance = kotlin.math.abs(estimate - upLeft)
    return when {
        leftDistance <= upDistance && leftDistance <= upLeftDistance -> left
        upDistance <= upLeftDistance -> up
        else -> upLeft
    }
}
