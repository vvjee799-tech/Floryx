package com.flowchat.app.presentation.overlay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import com.flowchat.app.data.preferences.AppSettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FloatingAssistantManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsStore: AppSettingsStore,
    private val bridge: FloatingAssistantBridge
) {
    // The app keeps the overlay bound when the activity moves to the background.
    private val binding = FloatingAssistantBinding(context)

    fun syncEnabled() {
        val enabled = settingsStore.state.value.floatingBallEnabled
        if (enabled && FloatingAssistantPermission.isGranted(context)) {
            binding.bind()
        } else {
            binding.close()
        }
    }

    fun onAppForeground() {
        bridge.setAppInForeground(true)
        syncEnabled()
    }

    fun onAppBackground() {
        bridge.setAppInForeground(false)
    }
}

internal class FloatingAssistantBinding(private val context: Context) : ServiceConnection, AutoCloseable {
    private var bound = false

    @Synchronized
    fun bind(): Boolean {
        if (bound) return true
        bound = try {
            context.bindService(Intent(context, FloatingAssistantService::class.java), this, Context.BIND_AUTO_CREATE)
        } catch (error: SecurityException) {
            Log.w("FloatingAssistant", "Could not bind the overlay service", error)
            false
        }
        if (!bound) context.unbindService(this)
        return bound
    }

    @Synchronized
    override fun close() {
        if (!bound) return
        bound = false
        context.unbindService(this)
    }

    override fun onServiceConnected(name: ComponentName, service: IBinder) = Unit
    override fun onServiceDisconnected(name: ComponentName) = Unit
    override fun onBindingDied(name: ComponentName) = close()
}

object FloatingAssistantPermission {
    fun isGranted(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun requestIntent(context: Context): Intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    )
}
