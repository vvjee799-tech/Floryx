package com.flowchat.app.presentation.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.flowchat.app.domain.chat.AttachmentTools
import com.flowchat.app.domain.chat.TaskContextTools
import com.flowchat.app.domain.chat.TaskEffectRegistry
import com.flowchat.app.domain.device.CalendarEventSave
import com.flowchat.app.domain.device.CalendarTimeEdit
import com.flowchat.app.domain.device.PublicAppActions
import com.flowchat.app.domain.terminal.TerminalToolDefinitions as Terminal
import com.flowchat.app.domain.tools.AgentToolDefinitions as Agent
import com.flowchat.app.domain.workspace.WorkspaceToolDefinitions as Workspace

internal enum class ToolMotion {
    Search, Scan, Tap, DoubleTap, Scroll, Drag, Type, Cursor, Write, Launch, Return,
    Lift, Lower, Turn, Flip, Pulse
}

/** Resolve the vector lazily so opening a chat doesn't inflate the entire set of icons. */
internal enum class ToolSymbol(val motion: ToolMotion, val vector: () -> ImageVector) {
    Search(ToolMotion.Search, { Icons.Outlined.Search }),
    OpenApp(ToolMotion.Launch, { Icons.AutoMirrored.Outlined.OpenInNew }),
    CloseApp(ToolMotion.Pulse, { Icons.Outlined.PowerSettingsNew }),
    Screen(ToolMotion.Scan, { Icons.Outlined.CenterFocusWeak }),
    Wait(ToolMotion.Flip, { Icons.Outlined.HourglassTop }),
    Tap(ToolMotion.Tap, { Icons.Outlined.TouchApp }),
    DoubleTap(ToolMotion.DoubleTap, { Icons.Outlined.AdsClick }),
    Scroll(ToolMotion.Scroll, { Icons.Outlined.SwipeVertical }),
    Swipe(ToolMotion.Drag, { Icons.Outlined.Swipe }),
    Drag(ToolMotion.Drag, { Icons.Outlined.DragIndicator }),
    Type(ToolMotion.Type, { Icons.Outlined.Keyboard }),
    Paste(ToolMotion.Lower, { Icons.Outlined.ContentPaste }),
    SelectText(ToolMotion.Drag, { Icons.Outlined.TextFields }),
    Submit(ToolMotion.Return, { Icons.AutoMirrored.Outlined.KeyboardReturn }),
    Adjust(ToolMotion.Drag, { Icons.Outlined.Tune }),
    Back(ToolMotion.Return, { Icons.AutoMirrored.Outlined.ArrowBack }),
    Home(ToolMotion.Lift, { Icons.Outlined.Home }),
    Device(ToolMotion.Scan, { Icons.Outlined.Smartphone }),
    Scheduled(ToolMotion.Pulse, { ScheduleIcon }),
    Time(ToolMotion.Turn, { Icons.Outlined.Schedule }),
    Brightness(ToolMotion.Turn, { Icons.Outlined.WbSunny }),
    Volume(ToolMotion.Pulse, { Icons.AutoMirrored.Outlined.VolumeUp }),
    Phone(ToolMotion.Turn, { Icons.Outlined.Phone }),
    Calendar(ToolMotion.Lift, { Icons.Outlined.CalendarToday }),
    EditCalendar(ToolMotion.Write, { Icons.Outlined.EditCalendar }),
    SaveCalendar(ToolMotion.Lower, { Icons.Outlined.Event }),
    Verify(ToolMotion.Scan, { Icons.AutoMirrored.Outlined.FactCheck }),
    Usage(ToolMotion.Lift, { Icons.Outlined.QueryStats }),
    History(ToolMotion.Turn, { Icons.Outlined.History }),
    Read(ToolMotion.Scan, { Icons.Outlined.Description }),
    Folder(ToolMotion.Lift, { Icons.Outlined.FolderOpen }),
    FindFile(ToolMotion.Search, { Icons.Outlined.FindInPage }),
    Write(ToolMotion.Write, { Icons.Outlined.Edit }),
    Rename(ToolMotion.Write, { Icons.Outlined.DriveFileRenameOutline }),
    Import(ToolMotion.Lower, { Icons.Outlined.Download }),
    Publish(ToolMotion.Lift, { Icons.Outlined.UploadFile }),
    Command(ToolMotion.Cursor, { Icons.Outlined.Terminal }),
    Output(ToolMotion.Scan, { Icons.Outlined.Code }),
    Stop(ToolMotion.Pulse, { Icons.Outlined.StopCircle }),
    Other(ToolMotion.Pulse, { Icons.Outlined.Extension })
}

/** Use stable tool IDs, never a localized summary, command line, or user input. */
internal fun toolSymbol(toolName: String): ToolSymbol = when (toolName.substringBefore(':').trim()) {
    Agent.WebSearchToolName -> ToolSymbol.Search
    Agent.OpenAppToolName -> ToolSymbol.OpenApp
    Agent.ForceStopAppToolName -> ToolSymbol.CloseApp
    Agent.ObserveScreenToolName -> ToolSymbol.Screen
    Agent.WaitForScreenToolName -> ToolSymbol.Wait
    Agent.TapUiElementToolName, Agent.TapUiTargetToolName, Agent.TapVisualTargetToolName -> ToolSymbol.Tap
    Agent.DoubleTapUiElementToolName -> ToolSymbol.DoubleTap
    Agent.ScrollContainerToolName -> ToolSymbol.Scroll
    Agent.SwipeScreenToolName -> ToolSymbol.Swipe
    Agent.DragUiElementToolName -> ToolSymbol.Drag
    Agent.InputTextToolName -> ToolSymbol.Type
    Agent.PasteFocusedTextToolName -> ToolSymbol.Paste
    Agent.SetTextSelectionToolName -> ToolSymbol.SelectText
    Agent.PerformEditorActionToolName -> ToolSymbol.Submit
    Agent.AdjustRangeToolName -> ToolSymbol.Adjust
    Agent.PressBackToolName -> ToolSymbol.Back
    Agent.PressHomeToolName -> ToolSymbol.Home
    Agent.DeviceStatusToolName, Agent.ForegroundAppToolName -> ToolSymbol.Device
    in com.flowchat.app.domain.schedule.ScheduleTools.names -> ToolSymbol.Scheduled
    Agent.DeviceTimeToolName -> ToolSymbol.Time
    Agent.SetBrightnessToolName -> ToolSymbol.Brightness
    Agent.SetMediaVolumeToolName -> ToolSymbol.Volume
    Agent.AppUsageSummaryToolName -> ToolSymbol.Usage
    Agent.RecentAppActivityToolName, TaskContextTools.Read -> ToolSymbol.History
    PublicAppActions.Dialer -> ToolSymbol.Phone
    PublicAppActions.Calendar -> ToolSymbol.Calendar
    CalendarTimeEdit.ToolName -> ToolSymbol.EditCalendar
    CalendarEventSave.ToolName -> ToolSymbol.SaveCalendar
    TaskEffectRegistry.VerifyToolName, Workspace.AnswerCompatibility -> ToolSymbol.Verify
    Workspace.Read, Workspace.Stat, AttachmentTools.Read -> ToolSymbol.Read
    Workspace.ListFiles, Workspace.Status, Workspace.InspectExecution -> ToolSymbol.Folder
    Workspace.Search -> ToolSymbol.FindFile
    Workspace.Write -> ToolSymbol.Write
    Workspace.Rename -> ToolSymbol.Rename
    Workspace.Import -> ToolSymbol.Import
    Workspace.Publish -> ToolSymbol.Publish
    Terminal.Run, Terminal.Status -> ToolSymbol.Command
    Terminal.Read -> ToolSymbol.Output
    Terminal.Stop -> ToolSymbol.Stop
    else -> ToolSymbol.Other
}
