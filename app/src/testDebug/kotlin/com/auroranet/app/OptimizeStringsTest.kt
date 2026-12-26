package com.auroranet.app

import androidx.compose.ui.test.junit4.createComposeRule
import com.auroranet.app.core.model.ThemeMode
import com.auroranet.app.core.optimizer.ActionId
import com.auroranet.app.core.optimizer.ActionReason
import com.auroranet.app.core.optimizer.AssessStep
import com.auroranet.app.core.optimizer.Capability
import com.auroranet.app.core.optimizer.LimitNote
import com.auroranet.app.core.optimizer.MetricKind
import com.auroranet.app.core.optimizer.OutcomeNarrative
import com.auroranet.app.core.optimizer.OutcomeVerdict
import com.auroranet.app.core.optimizer.ResolverVerdict
import com.auroranet.app.core.optimizer.PrivateDnsMode
import com.auroranet.app.core.optimizer.RecommendedAction
import com.auroranet.app.core.optimizer.ResolverCatalog
import com.auroranet.app.core.optimizer.SettingTarget
import com.auroranet.app.core.rules.AdvisorNote
import com.auroranet.app.core.rules.AdvisorRecommendation
import com.auroranet.app.core.rules.StabilityAdvice
import com.auroranet.app.core.rules.StabilitySignal
import com.auroranet.app.core.rules.StabilityState
import com.auroranet.app.core.rules.StabilityTrend
import com.auroranet.app.ui.ActionStatus
import com.auroranet.app.ui.UiMessage
import com.auroranet.app.ui.advisorNoteLabel
import com.auroranet.app.ui.advisorRecommendationLabel
import com.auroranet.app.ui.messageText
import com.auroranet.app.ui.outcomeNarrativeLabel
import com.auroranet.app.ui.resolverVerdictLabel
import com.auroranet.app.ui.stabilityAdviceBody
import com.auroranet.app.ui.stabilityAdviceTitle
import com.auroranet.app.ui.stabilitySignalLabel
import com.auroranet.app.ui.stabilityStateLabel
import com.auroranet.app.ui.stabilityTrendLabel
import com.auroranet.app.ui.actionBody
import com.auroranet.app.ui.actionStatusLabel
import com.auroranet.app.ui.actionSteps
import com.auroranet.app.ui.actionTitle
import com.auroranet.app.ui.assessStepLabel
import com.auroranet.app.ui.capabilityLabel
import com.auroranet.app.ui.limitNoteText
import com.auroranet.app.ui.metricKindLabel
import com.auroranet.app.ui.privateDnsModeLabel
import com.auroranet.app.ui.resolverProviderLabel
import com.auroranet.app.ui.theme.AuroraTheme
import com.auroranet.app.ui.verdictLabel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every optimizer string is rendered once through the real resource pipeline.
 *
 * A missing or extra format argument in one branch would only crash on a user's device, on the one
 * network condition that reaches that branch. This test reaches all of them at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class OptimizeStringsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val actions = listOf(
        action(ActionId.VALIDATE_RESOLVERS, Capability.AUTOMATIC, ActionReason.RESOLVER_VALIDATED),
        action(ActionId.SET_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.CURRENT_RESOLVER_BROKEN),
        action(ActionId.SET_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.DNS_SLOW),
        action(ActionId.SET_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.DNS_FAILURES),
        action(ActionId.SET_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.FASTER_RESOLVER_AVAILABLE),
        action(ActionId.SET_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.ALREADY_BEST_RESOLVER),
        action(ActionId.SET_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.NO_RESOLVER_VALIDATED)
            .copy(resolverHost = null, resolverProviderId = null),
        action(ActionId.RESTORE_PRIVATE_DNS, Capability.USER_CONFIRMED, ActionReason.NO_RESOLVER_VALIDATED)
            .copy(resolverHost = null, resolverProviderId = null),
        action(ActionId.REFRESH_RADIO, Capability.USER_CONFIRMED, ActionReason.OFFLINE)
            .copy(target = SettingTarget.AIRPLANE_MODE, measuredValue = null, threshold = null),
        action(ActionId.REFRESH_RADIO, Capability.USER_CONFIRMED, ActionReason.AIRPLANE_MODE_ON)
            .copy(target = SettingTarget.AIRPLANE_MODE, measuredValue = null, threshold = null),
        action(ActionId.REFRESH_RADIO, Capability.USER_CONFIRMED, ActionReason.NETWORK_NOT_VALIDATED)
            .copy(target = SettingTarget.AIRPLANE_MODE, measuredValue = null, threshold = null),
        action(ActionId.REFRESH_RADIO, Capability.USER_CONFIRMED, ActionReason.HIGH_PROBE_FAILURE)
            .copy(target = SettingTarget.AIRPLANE_MODE),
        action(ActionId.RESTRICT_BACKGROUND_DATA, Capability.USER_CONFIRMED, ActionReason.METERED_CONTENTION)
            .copy(target = SettingTarget.DATA_SAVER),
        action(ActionId.CHECK_NETWORK_MODE, Capability.USER_CONFIRMED, ActionReason.WEAK_SIGNAL_MODE_CHECK)
            .copy(target = SettingTarget.NETWORK_OPERATOR),
        action(ActionId.GRANT_SIGNAL_PERMISSION, Capability.USER_CONFIRMED, ActionReason.SIGNAL_PERMISSION_MISSING)
            .copy(target = SettingTarget.PHONE_PERMISSION, measuredValue = null, threshold = null),
        action(ActionId.NO_CHANGE_NEEDED, Capability.DIAGNOSTIC_ONLY, ActionReason.NOTHING_TO_CHANGE),
    )

    @Test
    fun everyActionReasonRendersTitleBodyAndSteps() {
        val covered = actions.map { it.reason }.toSet()
        assertTrue(
            "uncovered reasons: ${ActionReason.entries.toSet() - covered}",
            covered.containsAll(ActionReason.entries),
        )

        val rendered = mutableListOf<String>()
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                actions.forEach { action ->
                    rendered += actionTitle(action)
                    rendered += actionBody(action)
                    actionSteps(action)?.let { rendered += it }
                    rendered += capabilityLabel(action.capability)
                }
            }
        }
        composeRule.waitForIdle()

        assertTrue("nothing was rendered", rendered.isNotEmpty())
        rendered.forEach { text ->
            assertTrue("blank optimizer text", text.isNotBlank())
            assertTrue("unresolved resource reference in: $text", !text.contains("res/"))
        }
    }

    @Test
    fun everyLimitNoteAndLabelRenders() {
        val rendered = mutableListOf<String>()
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                LimitNote.entries.forEach { rendered += limitNoteText(it) }
                ActionStatus.entries.forEach { rendered += actionStatusLabel(it) }
                Capability.entries.forEach { rendered += capabilityLabel(it) }
                AssessStep.entries.forEach { rendered += assessStepLabel(it) }
                MetricKind.entries.forEach { rendered += metricKindLabel(it) }
                OutcomeVerdict.entries.forEach { rendered += verdictLabel(it) }
                OutcomeNarrative.entries.forEach { rendered += outcomeNarrativeLabel(it) }
                ResolverVerdict.entries.forEach { rendered += resolverVerdictLabel(it) }
                StabilityState.entries.forEach { rendered += stabilityStateLabel(it) }
                StabilityTrend.entries.forEach { rendered += stabilityTrendLabel(it) }
                StabilitySignal.entries.forEach { rendered += stabilitySignalLabel(it) }
                StabilityAdvice.entries.forEach {
                    rendered += stabilityAdviceTitle(it)
                    rendered += stabilityAdviceBody(it, 42.0)
                }
                AdvisorNote.entries.forEach { rendered += advisorNoteLabel(it) }
                AdvisorRecommendation.entries.forEach { rendered += advisorRecommendationLabel(it) }
                UiMessage.entries.forEach { rendered += messageText(it) }
                PrivateDnsMode.entries.forEach { rendered += privateDnsModeLabel(it, "dns.google") }
                rendered += privateDnsModeLabel(PrivateDnsMode.UNKNOWN, null)
                ResolverCatalog.candidates.forEach { rendered += resolverProviderLabel(it.providerId) }
                rendered += resolverProviderLabel(ResolverCatalog.PROVIDER_CUSTOM)
                rendered += resolverProviderLabel(null)
            }
        }
        composeRule.waitForIdle()

        assertTrue("nothing was rendered", rendered.isNotEmpty())
        rendered.forEach { text ->
            assertTrue("blank optimizer label", text.isNotBlank())
            assertTrue("unresolved resource reference in: $text", !text.contains("res/"))
        }
    }

    private fun action(id: ActionId, capability: Capability, reason: ActionReason) = RecommendedAction(
        id = id,
        capability = capability,
        reason = reason,
        target = if (reason.name.contains("DNS") || reason.name.contains("RESOLVER")) {
            SettingTarget.PRIVATE_DNS
        } else {
            SettingTarget.NONE
        },
        resolverHost = "dns.google",
        resolverProviderId = "google",
        measuredValue = 42.0,
        threshold = 120.0,
    )
}
