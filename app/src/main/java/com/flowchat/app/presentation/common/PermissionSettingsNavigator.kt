package com.flowchat.app.presentation.common

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.flowchat.app.data.device.FlowChatAccessibilityService

internal object PermissionSettingsNavigator {
    private const val ShizukuPackageName = "moe.shizuku.privileged.api"
    private const val ShizukuDownloadUrl = "https://shizuku.rikka.app/download/"
    internal const val ExtraFragmentArgsKey = ":settings:fragment_args_key"
    internal const val ExtraShowFragmentArgs = ":settings:show_fragment_args"

    fun openOverlayPermission(context: Context): Boolean =
        launchFirst(context, overlayIntents(context.packageName))

    fun openAccessibilitySettings(context: Context): Boolean =
        launchFirst(context, accessibilityIntents(context))

    fun openShizukuOrDownload(context: Context): Boolean =
        launchFirst(context, shizukuIntents(context))

    fun openExactAlarmSettings(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            launchFirst(context, exactAlarmIntents(context.packageName, Build.VERSION.SDK_INT))
        } else {
            false
        }

    fun openNotificationSettings(context: Context): Boolean =
        launchFirst(context, notificationIntents(context.packageName))

    fun openUsageAccessSettings(context: Context): Boolean =
        launchFirst(context, usageAccessIntents(context.packageName, Build.VERSION.SDK_INT))

    fun openAppDetailsSettings(context: Context): Boolean =
        launchFirst(context, listOf(appDetailsIntent(context.packageName)))

    internal fun overlayIntents(packageName: String): List<Intent> = listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        appDetailsIntent(packageName)
    )

    internal fun accessibilityIntents(context: Context): List<Intent> {
        val component = ComponentName(context, FlowChatAccessibilityService::class.java).flattenToString()
        val highlighted = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(ExtraFragmentArgsKey, component)
            putExtra(ExtraShowFragmentArgs, Bundle().apply { putString(ExtraFragmentArgsKey, component) })
        }
        return listOf(
            highlighted,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    internal fun shizukuIntents(context: Context): List<Intent> = buildList {
        context.packageManager.getLaunchIntentForPackage(ShizukuPackageName)?.let(::add)
        add(Intent(Intent.ACTION_VIEW, Uri.parse(ShizukuDownloadUrl)))
    }

    @SuppressLint("InlinedApi")
    internal fun exactAlarmIntents(packageName: String, sdkInt: Int = Build.VERSION.SDK_INT): List<Intent> =
        if (sdkInt >= Build.VERSION_CODES.S) {
            listOf(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", packageName, null)),
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM),
                appDetailsIntent(packageName)
            )
        } else {
            emptyList()
        }

    internal fun notificationIntents(packageName: String): List<Intent> = listOf(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
        appDetailsIntent(packageName)
    )

    internal fun usageAccessIntents(packageName: String, sdkInt: Int = Build.VERSION.SDK_INT): List<Intent> = buildList {
        if (sdkInt >= Build.VERSION_CODES.Q) {
            add(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        add(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        add(appDetailsIntent(packageName))
    }

    internal fun appDetailsIntent(packageName: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

    private fun launchFirst(context: Context, intents: List<Intent>): Boolean {
        val needsNewTask = context !is Activity
        for (rawIntent in intents) {
            val intent = Intent(rawIntent).apply {
                if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
            if (launched) return true
        }
        return false
    }
}
