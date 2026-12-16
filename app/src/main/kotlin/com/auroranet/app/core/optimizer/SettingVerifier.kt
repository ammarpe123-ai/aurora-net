package com.auroranet.app.core.optimizer

/** What the app may claim after the user returns from a system screen. */
enum class SettingOutcome {
    /** Android now reports the value the action asked for. */
    DETECTED,

    /** Android reports the old value, or reports nothing readable. */
    NOT_DETECTED,

    /** The change cannot be read back at all, so only a fresh measurement can confirm it. */
    CONFIRM_BY_MEASUREMENT,
}

/**
 * Turns "what did the user change?" into a status the UI can show. Kept pure so every branch — including
 * an unreadable setting and a denied permission — is covered by JVM tests instead of device runs.
 */
object SettingVerifier {

    fun evaluate(
        target: SettingTarget,
        expectedHostname: String?,
        privateDns: PrivateDnsState,
        dataSaver: DataSaverState,
        phonePermissionGranted: Boolean,
    ): SettingOutcome = when (target) {
        SettingTarget.PRIVATE_DNS -> when {
            expectedHostname != null ->
                if (privateDns.hostname?.equals(expectedHostname, ignoreCase = true) == true) {
                    SettingOutcome.DETECTED
                } else {
                    SettingOutcome.NOT_DETECTED
                }
            // Switching back to "Automatic" can only be confirmed when Android reports a readable mode.
            privateDns.isKnown && privateDns.mode != PrivateDnsMode.HOSTNAME -> SettingOutcome.DETECTED
            else -> SettingOutcome.NOT_DETECTED
        }

        SettingTarget.DATA_SAVER ->
            if (dataSaver == DataSaverState.ENABLED) SettingOutcome.DETECTED else SettingOutcome.NOT_DETECTED

        SettingTarget.PHONE_PERMISSION ->
            if (phonePermissionGranted) SettingOutcome.DETECTED else SettingOutcome.NOT_DETECTED

        // The final state of a radio re-registration is "connected again", not a readable setting.
        SettingTarget.AIRPLANE_MODE -> SettingOutcome.CONFIRM_BY_MEASUREMENT

        SettingTarget.NETWORK_OPERATOR, SettingTarget.NONE -> SettingOutcome.NOT_DETECTED
    }
}
