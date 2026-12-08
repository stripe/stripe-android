package com.stripe.android.googlepaylauncher

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.testing.launchFragmentInContainer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.tasks.Task
import com.google.android.gms.wallet.PaymentData
import com.google.android.gms.wallet.PaymentsClient
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.GooglePayConfig
import com.stripe.android.GooglePayJsonFactory
import com.stripe.android.PaymentConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.model.StripeJsonUtils
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.version.StripeSdkVersion
import com.stripe.android.model.Address
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.GooglePayFixtures
import com.stripe.android.model.PaymentIntentCreationFlow
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodSelectionFlow
import com.stripe.android.model.ShippingInformation
import com.stripe.android.testing.AbsFakeStripeRepository
import com.stripe.android.testing.ViewModelStoreTestRule
import com.stripe.android.testing.fakeCreationExtras
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
class GooglePayPaymentMethodLauncherViewModelTest {

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    private val stripeRepository = FakeStripeRepository()
    private val googlePayJsonFactory = GooglePayJsonFactory(
        googlePayConfig = GooglePayConfig(
            ApiKeyFixtures.FAKE_PUBLISHABLE_KEY,
            "account"
        )
    )

    private val googlePayRepository = FakeGooglePayRepository(true)

    private val task = mock<Task<PaymentData>>()
    private val paymentsClient = mock<PaymentsClient>().also {
        whenever(it.loadPaymentData(any()))
            .thenReturn(task)
    }

    private val scenario = launchFragmentInContainer(initialState = Lifecycle.State.CREATED) {
        TestFragment()
    }

    private val viewModel = createViewModel(ARGS)

    @After
    fun tearDown() {
        GooglePayPaymentDataUpdateCallbackRegistry.deselect()
        GooglePayPaymentDataUpdateCallbackRegistry.deregister(CALLBACK_ID)
    }

    @Test
    fun `init selects dynamic callback`() {
        val callback = GooglePayPaymentDataUpdateCallback {
            GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null)
        }
        GooglePayPaymentDataUpdateCallbackRegistry.register(CALLBACK_ID, callback)

        createViewModel(ARGS.copy(dynamicCallbackId = CALLBACK_ID)).also {
            viewModelStoreRule.track(it)
        }

        assertThat(GooglePayPaymentDataUpdateCallbackRegistry.get()?.callback)
            .isSameInstanceAs(callback)
    }

    @Test
    fun `onCleared deselects dynamic callback`() {
        val callback = GooglePayPaymentDataUpdateCallback {
            GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null)
        }
        GooglePayPaymentDataUpdateCallbackRegistry.register(CALLBACK_ID, callback)

        val viewModelStore = ViewModelStore()
        viewModelStore.put("view_model", createViewModel(ARGS.copy(dynamicCallbackId = CALLBACK_ID)))

        assertThat(GooglePayPaymentDataUpdateCallbackRegistry.get()?.callback)
            .isSameInstanceAs(callback)

        viewModelStore.clear()

        assertThat(GooglePayPaymentDataUpdateCallbackRegistry.get()).isNull()
    }

    @Test
    fun `createPaymentMethod() should return expected result`() = runTest {
        val result = viewModel.createPaymentMethod(
            PaymentData.fromJson(
                GooglePayFixtures.GOOGLE_PAY_RESULT_WITH_FULL_BILLING_ADDRESS.toString()
            )
        )
        assertThat(result)
            .isEqualTo(
                GooglePayPaymentMethodLauncher.Result.Completed(
                    PaymentMethodFixtures.CARD_PAYMENT_METHOD
                )
            )
    }

    @Test
    fun `createPaymentMethod() creates request options from api config`() = runTest {
        viewModel.createPaymentMethod(
            PaymentData.fromJson(
                GooglePayFixtures.GOOGLE_PAY_RESULT_WITH_FULL_BILLING_ADDRESS.toString()
            )
        )
        assertThat(stripeRepository.getRequestOptions()).isEqualTo(
            ApiRequest.Options(
                apiKey = ARGS.apiConfiguration.publishableKey,
                stripeAccount = ARGS.apiConfiguration.stripeAccountId
            )
        )
    }

    @Test
    fun `createPaymentMethod() should return shipping information`() = runTest {
        val result = viewModel.createPaymentMethod(
            PaymentData.fromJson(GooglePayFixtures.RESULT_WITH_SHIPPING_ADDRESS.toString())
        ) as GooglePayPaymentMethodLauncher.Result.Completed

        assertThat(result.shippingInformation).isEqualTo(
            ShippingInformation(
                name = "Jenny Rosen",
                phone = "1-800-555-1234",
                address = Address(
                    line1 = "510 Townsend St",
                    city = "San Francisco",
                    state = "CA",
                    postalCode = "94103",
                    country = "US",
                ),
            )
        )
    }

    @Test
    fun `createPaymentMethod() sets clientAttributionMetadata`() = runTest {
        viewModel.createPaymentMethod(
            PaymentData.fromJson(
                GooglePayFixtures.GOOGLE_PAY_RESULT_WITH_FULL_BILLING_ADDRESS.toString()
            )
        )

        assertThat(stripeRepository.getCreateParams()?.toParamMap()).containsKey("client_attribution_metadata")
    }

    @Test
    fun `createPaymentMethod() uses billingEmailOverride when Google Pay has no email`() = runTest {
        val viewModelWithEmail = createViewModel(ARGS.copy(billingEmailOverride = "checkout@example.com"))

        viewModelWithEmail.createPaymentMethod(
            PaymentData.fromJson(
                GooglePayFixtures.GOOGLE_PAY_RESULT_WITH_NO_BILLING_ADDRESS.toString()
            )
        )

        assertThat(stripeRepository.getCreateParams()?.billingDetails?.email)
            .isEqualTo("checkout@example.com")
    }

    @Test
    fun `createPaymentMethod() prefers billingEmailOverride over Google Pay email`() = runTest {
        val viewModelWithEmail = createViewModel(ARGS.copy(billingEmailOverride = "checkout@example.com"))

        viewModelWithEmail.createPaymentMethod(
            PaymentData.fromJson(
                GooglePayFixtures.GOOGLE_PAY_RESULT_WITH_FULL_BILLING_ADDRESS.toString()
            )
        )

        assertThat(stripeRepository.getCreateParams()?.billingDetails?.email)
            .isEqualTo("checkout@example.com")
    }

    @Test
    fun `createTransactionInfo() with amount should create expected TransactionInfo`() {
        val transactionInfo = viewModel.createTransactionInfo(ARGS)
        assertThat(transactionInfo)
            .isEqualTo(
                GooglePayJsonFactory.TransactionInfo(
                    currencyCode = "usd",
                    totalPriceStatus = GooglePayJsonFactory.TransactionInfo.TotalPriceStatus.Estimated,
                    countryCode = "us",
                    transactionId = null,
                    totalPrice = 1000,
                    checkoutOption = GooglePayJsonFactory.TransactionInfo.CheckoutOption.Default
                )
            )
    }

    @Test
    fun `billing address collection without callbacks keeps zero price unknown in US and CA`() {
        for (countryCode in listOf("us", "ca")) {
            val transactionInfo = viewModel.createTransactionInfo(
                GooglePayPaymentMethodLauncherContractV2.Args(
                    GooglePayPaymentMethodLauncher.Config(
                        GooglePayEnvironment.Test,
                        merchantCountryCode = countryCode,
                        merchantName = "Widget, Inc.",
                        billingAddressConfig = GooglePayPaymentMethodLauncher.BillingAddressConfig(isRequired = true),
                    ),
                    currencyCode = "usd",
                    amount = 0,
                    apiConfiguration = ARGS.apiConfiguration,
                    shippingAddressParameters = null,
                )
            )
            assertThat(transactionInfo)
                .isEqualTo(
                    GooglePayJsonFactory.TransactionInfo(
                        currencyCode = "usd",
                        totalPriceStatus = GooglePayJsonFactory.TransactionInfo.TotalPriceStatus.NotCurrentlyKnown,
                        countryCode = countryCode,
                        transactionId = null,
                        totalPrice = null,
                        checkoutOption = GooglePayJsonFactory.TransactionInfo.CheckoutOption.Default
                    )
                )
        }
    }

    @Test
    fun `payment method callback request includes an estimated zero total`() {
        val args = ARGS.copy(
            config = GooglePayPaymentMethodLauncher.Config(
                GooglePayEnvironment.Test,
                merchantCountryCode = "US",
                merchantName = "Widget, Inc.",
                billingAddressConfig = GooglePayPaymentMethodLauncher.BillingAddressConfig(isRequired = true),
            ),
            amount = 0,
            dynamicCallbackId = CALLBACK_ID,
        )

        val request = createViewModel(args).createPaymentDataRequest()

        assertThat(StripeJsonUtils.jsonArrayToList(request.getJSONArray("callbackIntents"))).contains("PAYMENT_METHOD")
        assertEstimatedZeroTotal(request)
    }

    @Test
    fun `shipping address callback alone includes an estimated zero total`() {
        val args = ARGS.copy(
            amount = 0,
            dynamicCallbackId = CALLBACK_ID,
            shippingAddressParameters = GooglePayJsonFactory.ShippingAddressParameters(isRequired = true),
        )

        val request = createViewModel(args).createPaymentDataRequest()

        assertThat(StripeJsonUtils.jsonArrayToList(request.getJSONArray("callbackIntents")))
            .containsExactly("SHIPPING_ADDRESS")
        assertEstimatedZeroTotal(request)
    }

    @Test
    fun `createTransactionInfo() with 0 amount outside US and CA should honor the price`() {
        for (countryCode in listOf("de", "fr", "gb", "jp", "mx")) {
            val transactionInfo = viewModel.createTransactionInfo(
                GooglePayPaymentMethodLauncherContractV2.Args(
                    GooglePayPaymentMethodLauncher.Config(
                        GooglePayEnvironment.Test,
                        merchantCountryCode = countryCode,
                        merchantName = "Widget, Inc."
                    ),
                    currencyCode = "usd",
                    amount = 0,
                    apiConfiguration = ARGS.apiConfiguration,
                    shippingAddressParameters = null,
                )
            )
            assertThat(transactionInfo)
                .isEqualTo(
                    GooglePayJsonFactory.TransactionInfo(
                        currencyCode = "usd",
                        totalPriceStatus = GooglePayJsonFactory.TransactionInfo.TotalPriceStatus.Estimated,
                        countryCode = countryCode,
                        transactionId = null,
                        totalPrice = 0,
                        checkoutOption = GooglePayJsonFactory.TransactionInfo.CheckoutOption.Default
                    )
                )
        }
    }

    @Test
    fun `createTransactionInfo() with transactionId should create expected TransactionInfo`() {
        val transactionId = "test_id"
        val transactionInfo =
            viewModel.createTransactionInfo(ARGS.copy(transactionId = transactionId))
        assertThat(transactionInfo)
            .isEqualTo(
                GooglePayJsonFactory.TransactionInfo(
                    currencyCode = "usd",
                    totalPriceStatus = GooglePayJsonFactory.TransactionInfo.TotalPriceStatus.Estimated,
                    countryCode = "us",
                    transactionId = transactionId,
                    totalPrice = 1000,
                    checkoutOption = GooglePayJsonFactory.TransactionInfo.CheckoutOption.Default
                )
            )
    }

    @Test
    fun `createPaymentDataRequest() with isElements=true should set 'stripe-elements' software id`() {
        val viewModel = createViewModel(ARGS.copy(isElements = true))

        val paymentDataRequest = viewModel.createPaymentDataRequest()

        val softwareInfo = paymentDataRequest
            .getJSONObject("merchantInfo")
            .getJSONObject("softwareInfo")

        assertThat(softwareInfo.getString("id")).isEqualTo("android/stripe-elements")
    }

    @Test
    fun `createPaymentDataRequest() with isElements=false should set 'stripe-launcher' software id`() {
        val viewModel = createViewModel(ARGS.copy(isElements = false))

        val paymentDataRequest = viewModel.createPaymentDataRequest()

        val softwareInfo = paymentDataRequest
            .getJSONObject("merchantInfo")
            .getJSONObject("softwareInfo")

        assertThat(softwareInfo.getString("id")).isEqualTo("android/stripe-launcher")
    }

    @Test
    fun `createPaymentDataRequest() should include shipping address parameters`() {
        val viewModel = createViewModel(
            args = ARGS.copy(
                shippingAddressParameters = GooglePayJsonFactory.ShippingAddressParameters(
                    isRequired = true,
                    allowedCountryCodes = setOf("US", "CA"),
                    phoneNumberRequired = true,
                ),
            ),
        )

        val paymentDataRequest = viewModel.createPaymentDataRequest()

        assertThat(paymentDataRequest.getBoolean("shippingAddressRequired")).isTrue()
        val shippingAddressParameters = paymentDataRequest.getJSONObject("shippingAddressParameters")
        val allowedCountryCodes = shippingAddressParameters.getJSONArray("allowedCountryCodes")
        assertThat(listOf(allowedCountryCodes.getString(0), allowedCountryCodes.getString(1)))
            .containsExactly("US", "CA")
        assertThat(shippingAddressParameters.getBoolean("phoneNumberRequired")).isTrue()
    }

    @Test
    fun `Factory gets initialized with fallback when no Injector is available`() {
        scenario.onFragment { fragment ->
            val application = ApplicationProvider.getApplicationContext<Application>()
            val publishableKey = "publishable_key"
            PaymentConfiguration.init(application, publishableKey)

            val factory = GooglePayPaymentMethodLauncherViewModel.Factory(
                GooglePayPaymentMethodLauncherContractV2.Args(
                    config = GooglePayPaymentMethodLauncher.Config(
                        GooglePayEnvironment.Test,
                        "US",
                        "merchant"
                    ),
                    currencyCode = "usd",
                    amount = 1099,
                    label = null,
                    transactionId = null,
                    apiConfiguration = ARGS.apiConfiguration,
                    shippingAddressParameters = null,
                )
            )

            val factorySpy = spy(factory)

            assertNotNull(
                factorySpy.create(
                    modelClass = GooglePayPaymentMethodLauncherViewModel::class.java,
                    extras = fragment.fakeCreationExtras(),
                )
            )
        }
    }

    private class FakeStripeRepository : AbsFakeStripeRepository() {
        private var createParams: PaymentMethodCreateParams? = null
        private var requestOptions: ApiRequest.Options? = null

        override suspend fun createPaymentMethod(
            paymentMethodCreateParams: PaymentMethodCreateParams,
            options: ApiRequest.Options,
        ): Result<PaymentMethod> {
            createParams = paymentMethodCreateParams
            requestOptions = options
            return Result.success(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        }

        fun getCreateParams(): PaymentMethodCreateParams? = createParams
        fun getRequestOptions(): ApiRequest.Options? = requestOptions
    }

    internal class TestFragment : Fragment() {
        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?
        ): View = FrameLayout(inflater.context)
    }

    private fun assertEstimatedZeroTotal(request: JSONObject) {
        val transactionInfo = request.getJSONObject("transactionInfo")
        assertThat(transactionInfo.getString("totalPriceStatus")).isEqualTo("ESTIMATED")
        assertThat(transactionInfo.getString("totalPrice")).isEqualTo("0.00")
    }

    private fun createViewModel(
        args: GooglePayPaymentMethodLauncherContractV2.Args,
    ): GooglePayPaymentMethodLauncherViewModel {
        return viewModelStoreRule.track(
            GooglePayPaymentMethodLauncherViewModel(
                ApplicationProvider.getApplicationContext(),
                paymentsClient,
                args,
                stripeRepository,
                googlePayJsonFactory,
                googlePayRepository,
                EmptyCoroutineContext,
                SavedStateHandle(),
            )
        )
    }

    private companion object {
        const val CALLBACK_ID = "callback_id"
        val ARGS = GooglePayPaymentMethodLauncherContractV2.Args(
            GooglePayPaymentMethodLauncher.Config(
                GooglePayEnvironment.Test,
                merchantCountryCode = "us",
                merchantName = "Widget, Inc."
            ),
            currencyCode = "usd",
            amount = 1000,
            clientAttributionMetadata = ClientAttributionMetadata.Elements(
                elementsSessionConfigId = "e961790f-43ed-4fcc-a534-74eeca28d042",
                paymentIntentCreationFlow = PaymentIntentCreationFlow.Standard,
                paymentMethodSelectionFlow = PaymentMethodSelectionFlow.Automatic,
                stripeSdkVersion = StripeSdkVersion.VERSION_NAME,
            ),
            apiConfiguration = ApiConfiguration.State(
                ApiKeyFixtures.FAKE_PUBLISHABLE_KEY,
                ApiKeyFixtures.FAKE_STRIPE_ACCOUNT
            ),
            shippingAddressParameters = null,
        )
    }
}
