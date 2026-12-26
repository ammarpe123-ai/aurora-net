package com.auroranet.app.data.optimizer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.auroranet.app.core.optimizer.SettingTarget

/**
 * Opens the Android screen a user has to confirm a change on. The app cannot perform these changes
 * itself (that needs WRITE_SECURE_SETTINGS, granted only to system apps), so the only honest
 * implementation is "take the user there and verify afterwards".
 *
 * The first intent of each list is the documented public-SDK action, except Data Saver: that action is
 * absent from the public SDK but present in AOSP's Settings manifest, so it is tried by string and
 * followed by documented fallbacks. Every step catches ActivityNotFoundException because vendor skins
 * (MIUI, One UI) move these screens; a dead end must be reported, never pretended away.
 */
object SettingIntents {

    private const val ACTION_DATA_SAVER = "android.settings.DATA_SAVER_SETTINGS"

    /**
     * `FLAG_ACTIVITY_NEW_TASK` is set on every candidate: without it, `startActivity` from a non-Activity
     * context throws `AndroidRuntimeException`, which the fallback loop would swallow and misreport as
     * "this device has no such screen".
     */
    fun candidateIntents(target: SettingTarget): List<Intent> = when (target) {
        SettingTarget.PRIVATE_DNS -> intentsOf(
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_SETTINGS,
        )

        SettingTarget.AIRPLANE_MODE -> intentsOf(
            Settings.ACTION_AIRPLANE_MODE_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_SETTINGS,
        )

        SettingTarget.DATA_SAVER -> intentsOf(
            ACTION_DATA_SAVER,
            Settings.ACTION_DATA_USAGE_SETTINGS,
            Settings.ACTION_SETTINGS,
        )

        SettingTarget.NETWORK_OPERATOR -> intentsOf(
            Settings.ACTION_NETWORK_OPERATOR_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_SETTINGS,
        )

        SettingTarget.PHONE_PERMISSION, SettingTarget.NONE -> emptyList()
    }

    private fun intentsOf(vararg actions: String): List<Intent> = actions.map { action ->
        Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun open(context: Context, target: SettingTarget): Boolean {
        for (intent in candidateIntents(target)) {
            try {
                context.startActivity(intent)
                return true
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            } catch (e: RuntimeException) {
                continue
            }
        }
        return false
    }
}
