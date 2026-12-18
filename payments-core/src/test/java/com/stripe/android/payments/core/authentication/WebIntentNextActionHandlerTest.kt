package com.stripe.android.payments.core.authentication

import android.content.Context
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.PaymentBrowserAuthStarter
import com.stripe.android.StripePaymentController.Companion.PAYMENT_REQUEST_CODE
import com.stripe.android.StripePaymentController.Companion.SETUP_REQUEST_CODE
import com.stripe.android.auth.PaymentBrowserAuthContract
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.networking.AnalyticsFields
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.LegacyAnalyticsRequest
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.parsers.PaymentIntentJsonParser
import com.stripe.android.model.parsers.SetupIntentJsonParser
import com.stripe.android.networking.PaymentAnalyticsEvent
import com.stripe.android.networking.PaymentAnalyticsRequestFactory
import com.stripe.android.payments.DefaultReturnUrl
import com.stripe.android.view.AuthActivityStarterHost
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.KArgumentCaptor
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WebIntentNextActionHandlerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val paymentBrowserAuthStarterFactory =
        mock<(AuthActivityStarterHost) -> PaymentBrowserAuthStarter>()
    private val analyticsRequestExecutor = mock<AnalyticsRequestExecutor>()
    private val analyticsRequestFactory = PaymentAnalyticsRequestFactory(
        context = context,
        publishableKeyProvider = { ApiKeyFixtures.FAKE_PUBLISHABLE_KEY },
    )

    private val testDispatcher = UnconfinedTestDispatcher()
    private val host = mock<AuthActivityStarterHost> {
        on { lifecycleOwner } doReturn TestLifecycleOwner(initialState = Lifecycle.State.RESUMED)
    }

    private val paymentBrowserWebStarter = mock<PaymentBrowserAuthStarter>()

    private val browserAuthContractArgumentCaptor: KArgumentCaptor<PaymentBrowserAuthContract.Args> =
        argumentCaptor()
    private val analyticsRequestArgumentCaptor: KArgumentCaptor<LegacyAnalyticsRequest> = argumentCaptor()

    @Before
    fun setUp() {
        whenever(paymentBrowserAuthStarterFactory(any())).thenReturn(paymentBrowserWebStarter)
    }

    @Test
    fun authenticate_whenRedirectToUrl() {
        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_REDIRECT,
            expectedUrl = "https://hooks.stripe.com/3d_secure_2_eap/begin_test/src_1Ecaz6CRMbs6FrXfuYKBRSUG/src_client_secret_F6octeOshkgxT47dr0ZxSZiv",
            expectedReturnUrl = "stripe://deeplink",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = PaymentAnalyticsEvent.AuthRedirect
        )
    }

    @Test
    fun authenticate_whenRedirectToUrlWithSetupIntent() {
        verifyAuthenticate(
            stripeIntent = SetupIntentFixtures.SI_NEXT_ACTION_REDIRECT,
            expectedUrl = "https://hooks.stripe.com/redirect/authenticate/src_1EqTStGMT9dGPIDGJGPkqE6B?client_secret=src_client_secret_FL9m741mmxtHykDlRTC5aQ02",
            expectedReturnUrl = "stripe://setup_intent_return",
            expectedRequestCode = SETUP_REQUEST_CODE,
            expectedAnalyticsEvent = PaymentAnalyticsEvent.AuthRedirect
        )
    }

    @Test
    fun authenticate_whenDisplayOxxoDetails() {
        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.OXXO_REQUIRES_ACTION,
            expectedUrl = "https://payments.stripe.com/oxxo/voucher/test_YWNjdF8xSWN1c1VMMzJLbFJvdDAxLF9KRlBtckVBMERWM0lBZEUyb",
            expectedReturnUrl = null,
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = null,
            expectedShouldCancelIntentOnUserNavigation = false
        )
    }

    @Test
    fun authenticate_whenRedirectingToCashApp() {
        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.CASH_APP_PAY_REQUIRES_ACTION,
            expectedUrl = "https://pm-redirects.stripe.com/authorize/acct_1HvTI7Lu5o3P18Zp/pa_nonce_NC1mezV544wpYmFaXyJpnleeurKO3TZ",
            expectedReturnUrl = "stripesdk://payment_return_url/some_package_name",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = null,
            expectedShouldCancelIntentOnUserNavigation = false,
        )
    }

    @Test
    fun authenticate_whenRedirectingToAlipay() {
        // The fixture's next_action.return_url is "example://return_url"; asserting the SDK default
        // instead proves the handler no longer trusts next_action.return_url (the EVO trampoline).
        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.ALIPAY_REQUIRES_ACTION,
            expectedUrl = "https://hooks.stripe.com/redirect/authenticate/src_1HDEFWKlwPmebFhp6tcpln8T" +
                "?client_secret=src_client_secret_S6H9mVMKK6qxk9YxsUvbH55K",
            expectedReturnUrl = "stripesdk://payment_return_url/some_package_name",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = null,
            expectedShouldCancelIntentOnUserNavigation = false,
        )
    }

    @Test
    fun authenticate_whenRedirectingToWeChatPay() {
        val mockResolvedUrl = "https://resolved_url.wow"

        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.WECHAT_PAY_REQUIRES_ACTION,
            expectedUrl = mockResolvedUrl,
            expectedReferrer = "pm-redirects.stripe.com/wechat_payment",
            expectedForceInAppWebView = true,
            expectedReturnUrl = "stripesdk://payment_return_url/some_package_name",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = null,
            expectedShouldCancelIntentOnUserNavigation = false,
        ) {
            redirectResolver.turbine.add { mockResolvedUrl }
        }
    }

    @Test
    fun authenticate_whenRedirectingToKlarna() {
        val beforeRedirectUrl = "https://pm-redirects.stripe.com/authorize/acct_1234/sa_nonce_SmAXX?useWebAuthSession=true&followRedirectsInSDK=true"
        val afterRedirectUrl = "https://payments.klarna.com/na/opf/not-a-real-uuid/handover?opf_s[…]some_random_token&l=en-US"

        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.KLARNA_REQUIRES_ACTION,
            expectedUrl = afterRedirectUrl,
            expectedReferrer = beforeRedirectUrl,
            expectedForceInAppWebView = true,
            expectedReturnUrl = "stripesdk://payment_return_url/some_package_name",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = null,
            expectedShouldCancelIntentOnUserNavigation = false,
        ) {
            redirectResolver.turbine.add { originalUrl ->
                assertThat(originalUrl).isEqualTo(beforeRedirectUrl)
                afterRedirectUrl
            }
        }
    }

    @Test
    fun `PayPay payment redirect prefers native app`() {
        verifyPayPayRedirect("https://www.paypay.ne.jp/authorize", preferNativeApp = true)
    }

    @Test
    fun `PayPay setup redirect prefers native app`() {
        val url = "https://www.paypay.ne.jp/authorize"
        verifyAuthenticate(
            stripeIntent = SetupIntentFixtures.SI_NEXT_ACTION_REDIRECT.copy(
                paymentMethodTypes = listOf("card", "paypay"),
                paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(
                    type = PaymentMethod.Type.PayPay,
                    code = PaymentMethod.Type.PayPay.code,
                ),
                nextActionData = StripeIntent.NextActionData.RedirectToUrl(Uri.parse(url), "example://return"),
            ),
            expectedUrl = url,
            expectedReturnUrl = "example://return",
            expectedRequestCode = SETUP_REQUEST_CODE,
            expectedAnalyticsEvent = PaymentAnalyticsEvent.AuthRedirect,
            expectedPreferNativeApp = true,
        )
    }

    @Test
    fun `unexpanded PayPay PaymentIntent does not prefer native app`() {
        val intent = requireNotNull(
            PaymentIntentJsonParser().parse(unexpandedIntentJson("payment_intent", listOf("paypay")))
        )
        verifyUnexpandedRedirect(intent, PAYMENT_REQUEST_CODE)
    }

    @Test
    fun `unexpanded SetupIntent with multiple payment method types does not prefer native app`() {
        val intent = requireNotNull(
            SetupIntentJsonParser().parse(unexpandedIntentJson("setup_intent", listOf("card", "paypay")))
        )
        verifyUnexpandedRedirect(intent, SETUP_REQUEST_CODE)
    }

    @Test
    fun `card redirect does not prefer native app`() {
        val url = "https://example.com/authorize"
        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_REDIRECT.copy(
                paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                paymentMethodTypes = listOf("paypay"),
                nextActionData = StripeIntent.NextActionData.RedirectToUrl(Uri.parse(url), "example://return"),
            ),
            expectedUrl = url,
            expectedReturnUrl = "example://return",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = PaymentAnalyticsEvent.AuthRedirect,
        )
    }

    @Test
    fun `PayPay Stripe hosted redirect does not prefer native app`() {
        verifyPayPayRedirect("https://pm-redirects.stripe.com/authorize", preferNativeApp = false)
    }

    @Test
    fun `PayPay Stripe root host does not prefer native app`() {
        verifyPayPayRedirect("https://STRIPE.com/authorize", preferNativeApp = false)
    }

    @Test
    fun `PayPay HTTP redirect does not prefer native app`() {
        verifyPayPayRedirect("http://www.paypay.ne.jp/authorize", preferNativeApp = false)
    }

    @Test
    fun `PayPay redirect uses resolved URL for native preference`() {
        val url = "https://pm-redirects.stripe.com/authorize?followRedirectsInSDK=true"
        val resolvedUrl = "https://www.paypay.ne.jp/authorize"
        verifyPayPayRedirect(url, preferNativeApp = true, expectedUrl = resolvedUrl) {
            redirectResolver.turbine.add { resolvedUrl }
        }
    }

    private fun unexpandedIntentJson(objectType: String, paymentMethodTypes: List<String>): JSONObject =
        JSONObject()
            .put("object", objectType)
            .put("payment_method", "pm_example")
            .put("payment_method_types", JSONArray(paymentMethodTypes))
            .put(
                "next_action",
                JSONObject().put("type", "redirect_to_url").put(
                    "redirect_to_url",
                    JSONObject()
                        .put("url", "https://www.paypay.ne.jp/authorize")
                        .put("return_url", "example://return"),
                )
            )

    private fun verifyUnexpandedRedirect(intent: StripeIntent, requestCode: Int) {
        assertThat(intent.paymentMethod).isNull()
        verifyAuthenticate(
            stripeIntent = intent,
            expectedUrl = "https://www.paypay.ne.jp/authorize",
            expectedReturnUrl = "example://return",
            expectedRequestCode = requestCode,
            expectedAnalyticsEvent = PaymentAnalyticsEvent.AuthRedirect,
            expectedPreferNativeApp = false,
        )
    }

    private fun verifyPayPayRedirect(
        url: String,
        preferNativeApp: Boolean,
        expectedUrl: String = url,
        beforePerformNextAction: TestParams.() -> Unit = {},
    ) {
        verifyAuthenticate(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_REDIRECT.copy(
                paymentMethodTypes = listOf("card", "paypay"),
                paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(
                    type = PaymentMethod.Type.PayPay,
                    code = PaymentMethod.Type.PayPay.code,
                ),
                nextActionData = StripeIntent.NextActionData.RedirectToUrl(Uri.parse(url), "example://return"),
            ),
            expectedUrl = expectedUrl,
            expectedReturnUrl = "example://return",
            expectedRequestCode = PAYMENT_REQUEST_CODE,
            expectedAnalyticsEvent = PaymentAnalyticsEvent.AuthRedirect,
            expectedPreferNativeApp = preferNativeApp,
            beforePerformNextAction = beforePerformNextAction,
        )
    }

    private fun verifyAuthenticate(
        stripeIntent: StripeIntent,
        expectedUrl: String,
        expectedReferrer: String? = null,
        expectedForceInAppWebView: Boolean = false,
        expectedReturnUrl: String?,
        expectedRequestCode: Int,
        expectedShouldCancelIntentOnUserNavigation: Boolean = true,
        expectedAnalyticsEvent: PaymentAnalyticsEvent?,
        expectedPreferNativeApp: Boolean = false,
        beforePerformNextAction: TestParams.() -> Unit = {},
    ) = runTest {
        val redirectResolver = TurbineRedirectResolver()
        val authenticator = WebIntentNextActionHandler(
            paymentBrowserAuthStarterFactory = paymentBrowserAuthStarterFactory,
            analyticsRequestExecutor = analyticsRequestExecutor,
            paymentAnalyticsRequestFactory = analyticsRequestFactory,
            enableLogging = false,
            uiContext = testDispatcher,
            isInstantApp = false,
            defaultReturnUrl = DefaultReturnUrl("some_package_name"),
            redirectResolver = redirectResolver,
        )

        TestParams(
            redirectResolver = redirectResolver,
        ).apply {
            beforePerformNextAction()
        }

        authenticator.performNextAction(
            host,
            stripeIntent,
            API_CONFIGURATION
        )
        verify(paymentBrowserWebStarter).start(
            browserAuthContractArgumentCaptor.capture()
        )
        val args = requireNotNull(
            browserAuthContractArgumentCaptor.firstValue
        )

        assertThat(args.requestCode).isEqualTo(expectedRequestCode)
        assertThat(args.url).isEqualTo(expectedUrl)
        assertThat(args.referrer).isEqualTo(expectedReferrer)
        assertThat(args.returnUrl).isEqualTo(expectedReturnUrl)
        assertThat(args.apiConfiguration).isEqualTo(
            API_CONFIGURATION
        )
        assertThat(args.shouldCancelIntentOnUserNavigation).isEqualTo(
            expectedShouldCancelIntentOnUserNavigation
        )
        assertThat(args.forceInAppWebView).isEqualTo(expectedForceInAppWebView)
        assertThat(args.preferNativeApp).isEqualTo(expectedPreferNativeApp)

        expectedAnalyticsEvent?.let {
            verifyAnalytics(it)
        }
        redirectResolver.turbine.ensureAllEventsConsumed()
    }

    private fun verifyAnalytics(event: PaymentAnalyticsEvent) {
        verify(analyticsRequestExecutor)
            .executeAsync(analyticsRequestArgumentCaptor.capture())
        val analyticsRequest = analyticsRequestArgumentCaptor.firstValue
        assertThat(
            analyticsRequest.params.get(AnalyticsFields.EVENT)
        ).isEqualTo(event.toString())
    }

    private companion object {
        private const val ACCOUNT_ID = ApiKeyFixtures.FAKE_STRIPE_ACCOUNT

        private val API_CONFIGURATION = ApiConfiguration.State(
            publishableKey = ApiKeyFixtures.CONNECTED_ACCOUNT_PUBLISHABLE_KEY,
            stripeAccountId = ACCOUNT_ID
        )
    }

    private data class TestParams(
        val redirectResolver: TurbineRedirectResolver,
    )

    private class TurbineRedirectResolver : RedirectResolver {
        val turbine = Turbine<(String) -> String>()

        override suspend fun invoke(url: String): String {
            return turbine.awaitItem().invoke(url)
        }
    }
}
