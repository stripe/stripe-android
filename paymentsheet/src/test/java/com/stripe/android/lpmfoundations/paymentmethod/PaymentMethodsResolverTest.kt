package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.utils.FeatureFlags.serverPaymentMethodAvailabilityEnabled
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.testing.FeatureFlagTestRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PaymentMethodsResolverTest {
    @Rule
    fun enableServerAvailability() = FeatureFlagTestRule(serverPaymentMethodAvailabilityEnabled, isEnabled = true)

    @Test
    fun `create uses local methods when there is no mobile session`() {
        val resolver = PaymentMethodsResolver.create(metadataFor(null))

        assertThat(resolver.supportedTypes).containsExactly("card")
    }

    @Test
    fun `create uses local methods when the session omits availability`() {
        val session = MobileSession.Session(paymentMethodAvailability = null, logMessages = null)
        val resolver = PaymentMethodsResolver.create(metadataFor(session))

        assertThat(resolver.supportedTypes).containsExactly("card")
    }

    @Test
    fun `create uses server methods when they differ from local methods`() {
        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithMethods("affirm")))

        assertThat(resolver.supportedTypes).containsExactly("affirm")
        assertThat(resolver.resolve("card")).isNull()
    }

    @Test
    fun `create uses local methods when the flag is off even if the session includes availability`() {
        serverPaymentMethodAvailabilityEnabled.setEnabled(false)

        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithMethods("affirm")))

        assertThat(resolver.supportedTypes).containsExactly("card")
        assertThat(resolver.resolve("affirm")).isNull()
    }

    @Test
    fun `create honors an empty server list even when a local method is available`() {
        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithMethods()))

        assertThat(resolver.supportedTypes).isEmpty()
        assertThat(resolver.supportedSavedTypes).isEmpty()
        assertThat(resolver.resolve("card")).isNull()
    }

    private fun metadataFor(session: MobileSession.Session?) = PaymentMethodMetadataFactory.create(
        stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(paymentMethodTypes = listOf("card")),
    ).copy(mobileSession = session)

    private fun sessionWithMethods(vararg codes: String) = MobileSession.Session(
        paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
            paymentMethods = codes.map { MobileSession.PaymentMethodEntry(type = it, display = null) },
            linkEnabled = true,
        ),
        logMessages = null,
    )
}
