package com.flowchat.app.domain.repository

interface AppLauncher {
    suspend fun openApp(appName: String): String

    /** Returns a uniquely launchable label or package explicitly named by the user. */
    suspend fun resolveQuotedApp(instruction: String): String? = null

    /** Best-effort human-readable app label for a package name; returns null if unavailable. */
    fun resolveAppLabel(packageName: String): String? = null
}
