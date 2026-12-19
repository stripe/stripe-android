package com.stripe.android.paymentelement.bootstrap

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.utils.FakePassiveChallengeWarmer
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

internal class PassiveChallengeWarmupTest {
    @get:Rule
    val disablePassiveCaptchaWarmupRule = FeatureFlagTestRule(
        featureFlag = FeatureFlags.disablePassiveCaptchaWarmup,
        isEnabled = false
    )

    @Test
    fun `bootstrap passes captcha parameters to the warmer`() = runScenario {
        warmup.bootstrap(PaymentMethodMetadataFactory.create(passiveCaptchaParams = passiveCaptchaParams))

        assertThat(passiveChallengeWarmer.startCalls.awaitItem()).isEqualTo(passiveCaptchaParams)
    }

    @Test
    fun `bootstrap skips warm-up without passive captcha parameters`() = runScenario {
        warmup.bootstrap(PaymentMethodMetadataFactory.create(passiveCaptchaParams = null))
    }

    @Test
    fun `bootstrap skips warm-up when disabled`() = runScenario {
        disablePassiveCaptchaWarmupRule.setEnabled(true)

        warmup.bootstrap(PaymentMethodMetadataFactory.create(passiveCaptchaParams = passiveCaptchaParams))
    }

    private fun runScenario(
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val passiveChallengeWarmer = FakePassiveChallengeWarmer()
        val warmup = PassiveChallengeWarmup(passiveChallengeWarmer = passiveChallengeWarmer)

        Scenario(
            warmup = warmup,
            passiveChallengeWarmer = passiveChallengeWarmer,
        ).apply { block() }

        passiveChallengeWarmer.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val warmup: PassiveChallengeWarmup,
        val passiveChallengeWarmer: FakePassiveChallengeWarmer,
    ) {
        val passiveCaptchaParams = PassiveCaptchaParams(
            siteKey = "site_key",
            rqData = "rq_data",
            tokenTimeoutSeconds = null,
        )
    }
}
