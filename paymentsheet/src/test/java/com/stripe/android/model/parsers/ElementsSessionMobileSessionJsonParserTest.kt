package com.stripe.android.model.parsers

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.exception.StripeException
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.ElementsSessionFixtures
import com.stripe.android.model.ElementsSessionParams
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.testing.FakeErrorReporter
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class ElementsSessionMobileSessionJsonParserTest {
    @Test
    fun `parses mobile session availability and log messages`() = runScenario {
        val mobileSession = requireNotNull(elementsSession.mobileSession)
        val availability = requireNotNull(mobileSession.paymentMethodAvailability)

        assertThat(availability.paymentMethods.map { it.type }).containsExactly("klarna", "card").inOrder()
        assertThat(availability.linkEnabled).isTrue()
        assertThat(mobileSession.logMessages).containsExactly("First message", "Second message").inOrder()
    }

    @Test
    fun `empty mobile session preserves absent optional fields`() = runScenario(mobileSession = JSONObject()) {
        val mobileSession = requireNotNull(elementsSession.mobileSession)

        assertThat(mobileSession.paymentMethodAvailability).isNull()
        assertThat(mobileSession.logMessages).isNull()
    }

    @Test
    fun `missing mobile session does not fail elements session parsing`() = runScenario(mobileSession = null) {
        assertThat(elementsSession.mobileSession).isNull()
    }

    @Test
    fun `null mobile session does not fail elements session parsing`() = runScenario(mobileSession = JSONObject.NULL) {
        assertThat(elementsSession.mobileSession).isNull()
    }

    @Test
    fun `null mobile session fields are preserved`() = runScenario(
        mobileSession = JSONObject(
            """{"payment_method_availability": null, "log_messages": null}"""
        ),
    ) {
        val mobileSession = requireNotNull(elementsSession.mobileSession)

        assertThat(mobileSession.paymentMethodAvailability).isNull()
        assertThat(mobileSession.logMessages).isNull()
    }

    @Test
    fun `unknown fields are ignored`() = runScenario(
        mobileSession = JSONObject(MOBILE_SESSION_JSON).apply {
            put("new_field", "new_value")
            getJSONObject("payment_method_availability").put("new_field", true)
        },
    ) {
        val availability = requireNotNull(elementsSession.mobileSession?.paymentMethodAvailability)

        assertThat(availability.paymentMethods.map { it.type }).containsExactly("klarna", "card").inOrder()
        assertThat(availability.linkEnabled).isTrue()
    }

    @Test
    fun `malformed availability reports an error without failing elements session parsing`() = runScenario(
        mobileSession = JSONObject(MOBILE_SESSION_JSON).apply {
            getJSONObject("payment_method_availability").put("payment_methods", "card")
        },
    ) {
        val exception = assertDecodeFailure()

        assertThat(exception.cause).isInstanceOf(SerializationException::class.java)
        assertThat(exception).hasMessageThat().contains("$.payment_method_availability.payment_methods")
    }

    @Test
    fun `string mobile session reports an error without failing elements session parsing`() = runScenario(
        mobileSession = MOBILE_SESSION_JSON,
    ) {
        val exception = assertDecodeFailure()

        assertThat(exception.cause).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(exception).hasMessageThat().isEqualTo("mobile_session is not a JSON object")
    }

    @Test
    fun `array mobile session reports an error without failing elements session parsing`() = runScenario(
        mobileSession = JSONArray(),
    ) {
        val exception = assertDecodeFailure()

        assertThat(exception.cause).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(exception).hasMessageThat().isEqualTo("mobile_session is not a JSON object")
    }

    @Test
    fun `without opt-in skips mobile session parsing`() = runScenario(useRemoteMobileSession = false) {
        assertThat(elementsSession.mobileSession).isNull()
    }

    @Test
    fun `without opt-in skips malformed mobile session without reporting an error`() = runScenario(
        mobileSession = "malformed",
        useRemoteMobileSession = false,
    ) {
        assertThat(elementsSession.mobileSession).isNull()
    }

    private fun runScenario(
        mobileSession: Any? = JSONObject(MOBILE_SESSION_JSON),
        useRemoteMobileSession: Boolean = true,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val errorReporter = FakeErrorReporter()
        val parser = ElementsSessionJsonParser(
            params = ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = "com.app.id",
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = useRemoteMobileSession,
        )
        val json = JSONObject(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON.toString()).apply {
            put("mobile_session", mobileSession)
        }
        val elementsSession = requireNotNull(parser.parse(json))

        assertThat(elementsSession.stripeIntent.id).isEqualTo("pi_3JTDhYIyGgrkZxL71IDUGKps")

        Scenario(elementsSession, errorReporter).block()
        errorReporter.ensureAllEventsConsumed()
    }

    private class Scenario(
        val elementsSession: ElementsSession,
        val errorReporter: FakeErrorReporter,
    ) {
        suspend fun assertDecodeFailure(): StripeException {
            assertThat(elementsSession.mobileSession).isNull()
            val error = errorReporter.awaitCall()
            assertThat(error.errorEvent).isEqualTo(ErrorReporter.ExpectedErrorEvent.MOBILE_SESSION_DECODE_FAILED)
            assertThat(error.errorEvent.eventName).isEqualTo("mc_mobile_session_decode_failed")
            return requireNotNull(error.stripeException)
        }
    }

    private companion object {
        const val MOBILE_SESSION_JSON = """
            {
              "payment_method_availability": {
                "payment_methods": [{"type": "klarna"}, {"type": "card"}],
                "link_enabled": true
              },
              "log_messages": ["First message", "Second message"]
            }
        """
    }
}
