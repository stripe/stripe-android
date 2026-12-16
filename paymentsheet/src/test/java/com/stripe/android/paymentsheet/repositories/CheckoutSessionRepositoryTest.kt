package com.stripe.android.paymentsheet.repositories

import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutAnalyticsTestFixtures
import com.stripe.android.checkout.analytics.FakeCheckoutAnalyticsReporter
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.checkouttesting.checkoutFetch
import com.stripe.android.checkouttesting.checkoutInit
import com.stripe.android.checkouttesting.checkoutPoll
import com.stripe.android.checkouttesting.checkoutUpdate
import com.stripe.android.checkouttesting.promotionCodeApply
import com.stripe.android.checkouttesting.promotionCodeRemove
import com.stripe.android.core.exception.APIException
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.networking.DefaultStripeNetworkClient
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.hasBodyPart
import com.stripe.android.networktesting.RequestMatchers.not
import com.stripe.android.networktesting.RequestMatchers.query
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.model.CheckoutSessionClientSecret
import com.stripe.android.utils.FakeFraudDetectionDataRepository
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CheckoutSessionRepositoryTest {

    @get:Rule
    val networkRule = NetworkRule()

    private val clientParams = ElementsSessionClientParams(
        mobileAppId = "com.stripe.android.paymentsheet.test",
        mobileSessionIdProvider = { LegacyAnalyticsRequestFactory.sessionId.toString() },
    )

    private val checkoutSessionResponse = CheckoutAnalyticsTestFixtures.sessionResponse(
        stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
    )

    private val repository = CheckoutSessionRepository(
        elementsSessionClientParams = CheckoutStripeRepositoryFactory.clientParams(),
        fraudDetectionDataRepository = FakeFraudDetectionDataRepository.create(),
        stripeNetworkClient = DefaultStripeNetworkClient(),
        analyticsReporter = FakeCheckoutAnalyticsReporter(),
        apiRequestOptionsProvider = {
            ApiRequest.Options(
                apiKey = DEFAULT_API_CONFIG.publishableKey,
                stripeAccount = DEFAULT_API_CONFIG.stripeAccountId,
            )
        },
    )

    @Test
    fun `init sends CheckoutClient common params`() = runTest {
        val expectedSessionId = LegacyAnalyticsRequestFactory.sessionId.toString()
        networkRule.checkoutInit(
            bodyPart("client_secret", "cs_test_abc123_secret_test"),
            bodyPart("adaptive_pricing[allowed]", "true"),
            bodyPart("locale", clientParams.locale),
            bodyPart("timezone", java.util.TimeZone.getDefault().id),
            bodyPart("mobile_session_id", expectedSessionId),
            bodyPart("mobile_app_id", clientParams.mobileAppId),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.init(
            clientSecret = CheckoutSessionClientSecret("cs_test_abc123_secret_test"),
            adaptivePricingAllowed = true,
            analyticsParams = emptyMap(),
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `fetch sends CheckoutClient common params`() = runTest {
        val expectedSessionId = LegacyAnalyticsRequestFactory.sessionId.toString()
        networkRule.checkoutFetch(
            query("client_secret", "cs_test_abc123_secret_test"),
            query("locale", clientParams.locale),
            query("timezone", java.util.TimeZone.getDefault().id),
            query("mobile_session_id", expectedSessionId),
            query("mobile_app_id", clientParams.mobileAppId),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.fetch(
            clientSecret = CheckoutSessionClientSecret("cs_test_abc123_secret_test"),
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `detach sends CheckoutClient common params`() = runTest {
        val expectedSessionId = LegacyAnalyticsRequestFactory.sessionId.toString()
        networkRule.checkoutUpdate(
            bodyPart("payment_method_to_detach", "pm_123"),
            not(hasBodyPart("timezone")),
            bodyPart("client_secret", "cs_test_abc123_secret_test"),
            bodyPart("locale", clientParams.locale),
            bodyPart("mobile_session_id", expectedSessionId),
            bodyPart("mobile_app_id", clientParams.mobileAppId),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.detachPaymentMethod(
            clientSecret = CheckoutSessionClientSecret("cs_test_abc123_secret_test"),
            paymentMethodId = "pm_123",
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `applyPromotionCode sends a nested apply with the passive captcha token`() = runTest {
        networkRule.promotionCodeApply(
            "10OFF",
            bodyPart("promotion_code[passive_captcha_token]", "hcaptcha_token"),
            bodyPart("client_secret", "cs_test_abc123_secret_test"),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.applyPromotionCode(
            checkoutSessionResponse = checkoutSessionResponse,
            promotionCode = "10OFF",
            passiveCaptchaToken = "hcaptcha_token",
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `applyPromotionCode omits the passive captcha token when there is none`() = runTest {
        networkRule.promotionCodeApply(
            "10OFF",
            not(hasBodyPart("promotion_code[passive_captcha_token]")),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.applyPromotionCode(
            checkoutSessionResponse = checkoutSessionResponse,
            promotionCode = "10OFF",
            passiveCaptchaToken = null,
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `removePromotionCode sends the nested remove operation`() = runTest {
        networkRule.promotionCodeRemove(
            bodyPart("client_secret", "cs_test_abc123_secret_test"),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.removePromotionCode(
            checkoutSessionResponse = checkoutSessionResponse,
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `updateCurrency sends currency code and returns response on success`() = runTest {
        networkRule.checkoutUpdate(
            bodyPart("adaptive_pricing[currency]", "eur"),
            bodyPart("client_secret", "cs_test_abc123_secret_test"),
        ) { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        val result = repository.updateCurrency(
            checkoutSessionResponse = checkoutSessionResponse,
            currencyCode = "eur",
        )

        assertThat(result.getOrThrow().clientSecret.value).isEqualTo("cs_test_abc123_secret_test")
    }

    @Test
    fun `updateCurrency returns failure on error response`() = runTest {
        networkRule.checkoutUpdate { response ->
            response.setResponseCode(400)
            response.setBody("""{"error": {"message": "Invalid currency"}}""")
        }

        val result = repository.updateCurrency(
            checkoutSessionResponse = checkoutSessionResponse,
            currencyCode = "invalid",
        )

        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `poll sends only the client secret and parses the response`() = runTest {
        networkRule.checkoutPoll(
            query("client_secret=cs_test_abc123_secret_test"),
        )

        val result = repository.poll(
            clientSecret = CheckoutSessionClientSecret("cs_test_abc123_secret_test"),
        )

        assertThat(result.getOrThrow()).isEqualTo(
            CheckoutClientPollResponse(
                id = DEFAULT_CHECKOUT_SESSION_ID,
                confirmationStatus = CheckoutClientPollResponse.ConfirmationStatus.SUCCEEDED,
                status = CheckoutSessionResponse.Status.COMPLETE,
                paymentStatus = CheckoutSessionResponse.PaymentStatus.PAID,
            )
        )
    }

    @Test
    fun `poll fails on unknown confirmation status`() = runTest {
        networkRule.checkoutPoll { response ->
            response.testBodyFromFile("checkout-session-poll.json") { json ->
                json.put("confirmation_status", "processing")
            }
        }

        val result = repository.poll(
            clientSecret = CheckoutSessionClientSecret("cs_test_abc123_secret_test"),
        )

        assertThat(result.exceptionOrNull()).isInstanceOf(APIException::class.java)
    }
}
