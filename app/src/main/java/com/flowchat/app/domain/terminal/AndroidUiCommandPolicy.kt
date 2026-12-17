package com.flowchat.app.domain.terminal

/** Prevent the observed shell fallback from bypassing frame coordinates, stale checks and result capture. */
object AndroidUiCommandPolicy {
    private val coordinateInput = Regex("""(?:^|[\s;'"|&()])(?:/[^\s;'"|&()]*/)?(?:input|cmd\s+input)\s+(?:-d\s+\d+\s+)?(?:(?:touchscreen|touchpad|mouse|stylus|keyboard|dpad)\s+)?(?:tap|swipe|draganddrop|motionevent|text|keyevent|keycombination)\b""")
    private val appLaunch = Regex("""(?:^|[\s;'"|&()])(?:/[^\s;'"|&()]*/)?am\s+start(?:-activity)?\b""")
    private val uiAutomator = Regex("""(?:^|[\s;'"|&()])(?:/[^\s;'"|&()]*/)?uiautomator\s+(?:dump|events|runtest)\b""")
    const val Guidance = "Use observe_screen, wait_for_screen, capture_screen, open_app, input_text, paste_focused_text, and the indexed/visual phone tools for UI inspection and interaction. Raw uiautomator dump/events/runtest disconnects Android Accessibility services and pauses phone control, and raw input tap/swipe/text/keyevent and am start commands bypass safety guards, image coordinates, and Unicode support. No command was executed. Never retry via another shell or script."

    fun requiresDeviceTools(command: String): Boolean =
        coordinateInput.containsMatchIn(command) || appLaunch.containsMatchIn(command) || uiAutomator.containsMatchIn(command)
}
