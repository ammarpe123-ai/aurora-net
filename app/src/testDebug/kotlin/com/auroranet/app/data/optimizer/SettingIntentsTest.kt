package com.auroranet.app.data.optimizer

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.auroranet.app.core.optimizer.SettingTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The optimizer's only execution mechanism for system settings is handing the user to the right screen.
 * These checks pin the two properties that make that safe: every candidate is a documented public
 * action, and every candidate can be started from a non-Activity context.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingIntentsTest {

    @Test
    fun `every target offers a screen and the fallback chain ends on Settings`() {
        val targets = listOf(
            SettingTarget.PRIVATE_DNS,
            SettingTarget.AIRPLANE_MODE,
            SettingTarget.DATA_SAVER,
            SettingTarget.NETWORK_OPERATOR,
        )

        targets.forEach { target ->
            val candidates = SettingIntents.candidateIntents(target)
            assertTrue("$target must offer a screen", candidates.isNotEmpty())
            assertEquals(
                "$target must fall back to the app settings screen",
                Settings.ACTION_SETTINGS,
                candidates.last().action,
            )
        }
    }

    @Test
    fun `the permission target never produces an intent`() {
        assertTrue(SettingIntents.candidateIntents(SettingTarget.PHONE_PERMISSION).isEmpty())
        assertTrue(SettingIntents.candidateIntents(SettingTarget.NONE).isEmpty())
    }

    @Test
    fun `every candidate can be started from a non-activity context`() {
        SettingTarget.entries.forEach { target ->
            SettingIntents.candidateIntents(target).forEach { intent ->
                assertTrue(
                    "$target/${intent.action} needs FLAG_ACTIVITY_NEW_TASK",
                    intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0,
                )
            }
        }
    }

    @Test
    fun `the documented public actions are the first choice`() {
        assertEquals(
            Settings.ACTION_WIRELESS_SETTINGS,
            SettingIntents.candidateIntents(SettingTarget.PRIVATE_DNS).first().action,
        )
        assertEquals(
            Settings.ACTION_AIRPLANE_MODE_SETTINGS,
            SettingIntents.candidateIntents(SettingTarget.AIRPLANE_MODE).first().action,
        )
        assertEquals(
            Settings.ACTION_NETWORK_OPERATOR_SETTINGS,
            SettingIntents.candidateIntents(SettingTarget.NETWORK_OPERATOR).first().action,
        )
    }

    @Test
    fun `data saver prefers the AOSP action before generic fallbacks`() {
        val candidates = SettingIntents.candidateIntents(SettingTarget.DATA_SAVER)

        assertEquals("android.settings.DATA_SAVER_SETTINGS", candidates.first().action)
        assertEquals(Settings.ACTION_DATA_USAGE_SETTINGS, candidates[1].action)
    }

    @Test
    fun `a target with no screen reports failure instead of pretending`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertEquals(false, SettingIntents.open(context, SettingTarget.NONE))
    }
}
