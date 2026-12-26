package com.auroranet.app.core.rules

import com.auroranet.app.core.model.ProbeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilityAdvisorTest {

    private fun window(vararg rtts: Double?) = rtts.mapIndexed { index, rtt ->
        ProbeSample(
            index = index + 1,
            success = rtt != null,
            rttMillis = rtt,
            error = if (rtt == null) "timeout" else null,
        )
    }

    private fun unstableByFailures() = StabilityClassifier.assess(
        listOf(
            ProbeSample(1, true, 40.0),
            ProbeSample(2, false, error = "timeout"),
            ProbeSample(3, false, error = "timeout"),
            ProbeSample(4, false, error = "timeout"),
        ),
    )

    private fun degradedByLatency() = StabilityClassifier.assess(window(250.0, 250.0, 250.0, 250.0))

    private fun stable() = StabilityClassifier.assess(window(40.0, 41.0, 42.0, 40.0))

    @Test
    fun `stable and collecting windows produce no advice`() {
        assertTrue(
            StabilityAdvisor.suggest(
                stable(), metered = true, dataSaverEnabled = false,
                hasValidatedResolver = true, privateDnsUsesValidatedResolver = false, signalWeak = true,
            ).isEmpty(),
        )
        assertTrue(
            StabilityAdvisor.suggest(
                StabilityClassifier.assess(window(40.0)),
                metered = true, dataSaverEnabled = false,
                hasValidatedResolver = true, privateDnsUsesValidatedResolver = false, signalWeak = true,
            ).isEmpty(),
        )
    }

    @Test
    fun `probe failures suggest refreshing the connection first`() {
        val suggestions = StabilityAdvisor.suggest(
            unstableByFailures(), metered = false, dataSaverEnabled = false,
            hasValidatedResolver = false, privateDnsUsesValidatedResolver = false, signalWeak = false,
        )

        assertEquals(StabilityAdvice.REFRESH_CONNECTION, suggestions.first().advice)
        assertEquals(75.0, suggestions.first().measured!!, 0.001)
    }

    @Test
    fun `a validated resolver that is not in use is suggested`() {
        val suggestions = StabilityAdvisor.suggest(
            degradedByLatency(), metered = false, dataSaverEnabled = false,
            hasValidatedResolver = true, privateDnsUsesValidatedResolver = false, signalWeak = false,
        )

        assertTrue(suggestions.any { it.advice == StabilityAdvice.ENABLE_VALIDATED_PRIVATE_DNS })
    }

    @Test
    fun `no dns advice without a validated resolver or when it is already in use`() {
        val withoutResolver = StabilityAdvisor.suggest(
            degradedByLatency(), metered = false, dataSaverEnabled = false,
            hasValidatedResolver = false, privateDnsUsesValidatedResolver = false, signalWeak = false,
        )
        assertTrue(withoutResolver.none { it.advice == StabilityAdvice.ENABLE_VALIDATED_PRIVATE_DNS })

        val alreadyUsing = StabilityAdvisor.suggest(
            degradedByLatency(), metered = false, dataSaverEnabled = false,
            hasValidatedResolver = true, privateDnsUsesValidatedResolver = true, signalWeak = false,
        )
        assertTrue(alreadyUsing.none { it.advice == StabilityAdvice.ENABLE_VALIDATED_PRIVATE_DNS })
    }

    @Test
    fun `data saver is only suggested on a metered link with it switched off`() {
        val meteredOff = StabilityAdvisor.suggest(
            degradedByLatency(), metered = true, dataSaverEnabled = false,
            hasValidatedResolver = false, privateDnsUsesValidatedResolver = false, signalWeak = false,
        )
        assertTrue(meteredOff.any { it.advice == StabilityAdvice.ENABLE_DATA_SAVER })

        val alreadyOn = StabilityAdvisor.suggest(
            degradedByLatency(), metered = true, dataSaverEnabled = true,
            hasValidatedResolver = false, privateDnsUsesValidatedResolver = false, signalWeak = false,
        )
        assertTrue(alreadyOn.none { it.advice == StabilityAdvice.ENABLE_DATA_SAVER })

        val unmetered = StabilityAdvisor.suggest(
            degradedByLatency(), metered = false, dataSaverEnabled = false,
            hasValidatedResolver = false, privateDnsUsesValidatedResolver = false, signalWeak = false,
        )
        assertTrue(unmetered.none { it.advice == StabilityAdvice.ENABLE_DATA_SAVER })
    }

    @Test
    fun `a weak radio adds the network mode check last`() {
        val suggestions = StabilityAdvisor.suggest(
            unstableByFailures(), metered = true, dataSaverEnabled = false,
            hasValidatedResolver = true, privateDnsUsesValidatedResolver = false, signalWeak = true,
        )

        assertEquals(
            listOf(
                StabilityAdvice.REFRESH_CONNECTION,
                StabilityAdvice.CHECK_SIGNAL,
            ),
            suggestions.map { it.advice },
        )
    }
}
