package com.flowchat.app.ui.theme

import android.content.Context
import android.app.UiModeManager
import android.os.Build
import com.flowchat.app.data.preferences.AppSettingsStore

enum class AppAppearance(val storageValue: String) {
    System("system"),
    Light("light"),
    Dark("dark");

    companion object {
        fun load(context: Context): AppAppearance {
            val appContext = context.applicationContext
            val prefs = appContext.getSharedPreferences(AppAppearancePrefsName, Context.MODE_PRIVATE)
            val stored = prefs.getString(AppAppearanceKey, null)
            if (stored != null) {
                return entries.firstOrNull { it.storageValue == stored } ?: Light
            }
            val controls = appContext.getSharedPreferences(AppSettingsStore.PreferencesName, Context.MODE_PRIVATE)
            val isLegacyUpgrade = controls.getBoolean(AppSettingsStore.MigratedFromLegacyDefaultsKey, false) ||
                (controls.all.isNotEmpty() && controls.getInt(AppSettingsStore.DefaultsSchemaVersionKey, 0) < AppSettingsStore.CurrentDefaultsSchemaVersion)
            val resolved = if (isLegacyUpgrade) Dark else Light
            prefs.edit().putString(AppAppearanceKey, resolved.storageValue).apply()
            return resolved
        }

        fun save(context: Context, appearance: AppAppearance) {
            context.applicationContext
                .getSharedPreferences(AppAppearancePrefsName, Context.MODE_PRIVATE)
                .edit()
                .putString(AppAppearanceKey, appearance.storageValue)
                .apply()
            syncStartingTheme(context, appearance)
        }

        /** Keep Android 12's persisted starting-window theme aligned with the Compose theme. */
        fun syncStartingTheme(context: Context, appearance: AppAppearance = load(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                    when (appearance) {
                        System -> UiModeManager.MODE_NIGHT_AUTO
                        Light -> UiModeManager.MODE_NIGHT_NO
                        Dark -> UiModeManager.MODE_NIGHT_YES
                    }
                )
            }
        }
    }
}

private const val AppAppearancePrefsName = "app_appearance"
private const val AppAppearanceKey = "appearance"
