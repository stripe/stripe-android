package com.stripe.android.checkout

import android.content.Context
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.GooglePayJsonFactory
import com.stripe.android.checkout.analytics.CheckoutAnalyticsEvent.InvocationSource
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataError
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdate
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateResponse
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeErrorReporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@OptIn(CheckoutSessionPreview::class)
@RunWith(RobolectricTestRunner::class)
internal class CheckoutGooglePayPaymentDataUpdateCallbackTest {
    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @Test
    fun `a Payment Element launch replaces the previous Express Checkout attribution`() = runScenario {
        callback.onLaunch(attributionMetadata(isExpressCheckoutElement = true))
        callback.onLaunch(attributionMetadata(isExpressCheckoutElement = false))

        assertPaymentMethodUpdateSource(InvocationSource.PaymentElement)
    }

    @Suppress("RestrictedApi")
    @Test
    fun `Express Checkout wallet updates keep their attribution after recreation`() {
        val savedStateHandle = SavedStateHandle()
        runScenario(savedStateHandle = savedStateHandle) {
            callback.onLaunch(attributionMetadata(isExpressCheckoutElement = true))
        }
        val restoredState = SavedStateHandle.createHandle(savedStateHandle.savedStateProvider().saveState(), null)

        runScenario(savedStateHandle = restoredState) {
            assertPaymentMethodUpdateSource(InvocationSource.ExpressCheckoutElement)
        }
    }

    @Test
    fun `onComplete returns null before a total is shown`() = runAmountScenario {
        assertThat(callback.onComplete()).isNull()
    }

    @Test
    fun `onComplete returns the latest successfully shown total`() = runAmountScenario {
        showTotal(5399L)
        showTotal(5499L)

        assertThat(callback.onComplete()).isEqualTo(5499L)
    }

    @Test
    fun `onComplete preserves zero as the shown total`() = runAmountScenario {
        showTotal(0L)

        assertThat(callback.onComplete()).isEqualTo(0L)
    }

    @Suppress("RestrictedApi")
    @Test
    fun `onComplete restores the shown total from saved state`() {
        val savedStateHandle = SavedStateHandle()
        runScenario(
            savedStateHandle = savedStateHandle,
            addressBuilderResult = CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable,
        ) {
            showTotal(5499L)
        }
        val restoredState = SavedStateHandle.createHandle(savedStateHandle.savedStateProvider().saveState(), null)

        runScenario(savedStateHandle = restoredState) {
            assertThat(callback.onComplete()).isEqualTo(5499L)
        }
    }

    @Test
    fun `onComplete retains the shown total when a mapped update has an error`() = runAmountScenario {
        showTotal(5399L)
        mapper.response = GooglePayPaymentDataUpdateResponse(
            newTransactionInfo = transactionInfo(5499L),
            error = GooglePayPaymentDataError(
                reason = GooglePayPaymentDataError.Reason.OtherError,
                message = "Unable to compute tax",
                intent = GooglePayPaymentDataError.Intent.PaymentMethod,
            ),
        )

        changePaymentMethod()

        assertThat(callback.onComplete()).isEqualTo(5399L)
    }

    @Test
    fun `onComplete retains the shown total when an update has no transaction info`() = runAmountScenario {
        showTotal(5399L)
        mapper.response = GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null)

        changePaymentMethod()

        assertThat(callback.onComplete()).isEqualTo(5399L)
    }

    @Test
    fun `initialization clears the total from the previous wallet presentation`() = runAmountScenario {
        showTotal(5399L)
        assertThat(callback.onComplete()).isEqualTo(5399L)
        mapper.response = GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null)

        onPaymentDataChanged(
            GooglePayPaymentDataUpdate(
                callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
                shippingAddress = null,
                billingAddress = null,
            )
        )
        addressBuilder.buildCalls.awaitItem()
        addressBuilder.buildCalls.awaitItem()
        mapper.toResponseCalls.awaitItem()

        assertThat(callback.onComplete()).isNull()
    }

    @Test
    fun `onPaymentDataChanged returns error when state is not loaded`() = runScenario(
        state = null,
    ) {
        val response = onPaymentDataChanged(
            GooglePayPaymentDataUpdate(
                callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
                shippingAddress = null,
                billingAddress = null,
            )
        )

        assertThat(response.newTransactionInfo).isNull()

        val error = response.error
        assertThat(error).isNotNull()
        assertThat(error?.reason).isEqualTo(GooglePayPaymentDataError.Reason.OtherError)
        assertThat(error?.message).isEqualTo("Something went wrong")
        assertThat(error?.intent).isEqualTo(GooglePayPaymentDataError.Intent.ShippingAddress)
    }

    @Test
    fun `onPaymentDataChanged maps state when merchant country is unavailable`() = runScenario(
        state = CheckoutElementsControllerStateFactory.create(
            checkoutSessionResponse = CheckoutSessionResponseFactory.create(merchantCountry = null),
        ),
        addressBuilderResult = CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable,
        mapperResponse = GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null),
    ) {
        val paymentDataUpdate = GooglePayPaymentDataUpdate(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
            shippingAddress = null,
            billingAddress = null,
        )

        val response = onPaymentDataChanged(paymentDataUpdate)

        assertThat(response).isEqualTo(providedMapperResponse)
        val shippingBuildCall = addressBuilder.buildCalls.awaitItem()
        assertThat(shippingBuildCall.paymentDataUpdate).isEqualTo(paymentDataUpdate)
        assertThat(shippingBuildCall.addressSource)
            .isEqualTo(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
        val billingBuildCall = addressBuilder.buildCalls.awaitItem()
        assertThat(billingBuildCall.paymentDataUpdate).isEqualTo(paymentDataUpdate)
        assertThat(billingBuildCall.addressSource)
            .isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)

        val toResponseCall = mapper.toResponseCalls.awaitItem()
        assertThat(toResponseCall.countryCode).isNull()
        assertThat(toResponseCall.response).isEqualTo(providedState?.checkoutSessionResponse)
        assertThat(toResponseCall.paymentDataUpdate).isEqualTo(paymentDataUpdate)
    }

    @Test
    fun `onPaymentDataChanged maps state without building an address for initialization when unavailable`() =
        addressUnavailableTest(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize
        )

    @Test
    fun `onPaymentDataChanged maps state without building an address for shipping address changes when unavailable`() =
        addressUnavailableTest(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.ShippingAddress
        )

    @Test
    fun `onPaymentDataChanged maps state for payment method changes when billing address is unavailable`() =
        addressUnavailableTest(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod
        )

    @Test
    fun `onPaymentDataChanged updates tax region & responds successfully for initialization`() = successTest(
        callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
    )

    @Test
    fun `onPaymentDataChanged updates shipping and billing tax regions for initialization`() {
        val initialResponse = CheckoutSessionResponseFactory.create(id = "cs_initial")
        val shippingResponse = CheckoutSessionResponseFactory.create(id = "cs_shipping")
        val billingResponse = CheckoutSessionResponseFactory.create(id = "cs_billing")

        runScenario(
            state = CheckoutElementsControllerStateFactory.create(checkoutSessionResponse = initialResponse),
            addressBuilderResultProvider = { addressSource ->
                when (addressSource) {
                    CheckoutSessionResponse.TaxAddressSource.SHIPPING ->
                        CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Available(ADDRESS)
                    CheckoutSessionResponse.TaxAddressSource.BILLING ->
                        CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Available(BILLING_ADDRESS)
                }
            },
            updateResultProvider = { call ->
                Result.success(
                    when (call.addressSource) {
                        CheckoutSessionResponse.TaxAddressSource.SHIPPING -> shippingResponse
                        CheckoutSessionResponse.TaxAddressSource.BILLING -> billingResponse
                    }
                )
            },
        ) {
            val paymentDataUpdate = GooglePayPaymentDataUpdate(
                callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
                shippingAddress = SHIPPING_ADDRESS,
                billingAddress = BILLING_GOOGLE_PAY_ADDRESS,
            )

            onPaymentDataChanged(paymentDataUpdate)

            val shippingBuildCall = addressBuilder.buildCalls.awaitItem()
            assertThat(shippingBuildCall.addressSource)
                .isEqualTo(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
            val billingBuildCall = addressBuilder.buildCalls.awaitItem()
            assertThat(billingBuildCall.addressSource)
                .isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)

            val shippingUpdateCall = taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()
            assertThat(shippingUpdateCall.checkoutSessionResponse).isEqualTo(initialResponse)
            assertThat(shippingUpdateCall.addressSource)
                .isEqualTo(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
            assertThat(shippingUpdateCall.address).isEqualTo(ADDRESS)

            val billingUpdateCall = taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()
            assertThat(billingUpdateCall.checkoutSessionResponse).isEqualTo(shippingResponse)
            assertThat(billingUpdateCall.addressSource)
                .isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)
            assertThat(billingUpdateCall.address).isEqualTo(BILLING_ADDRESS)

            val toResponseCall = mapper.toResponseCalls.awaitItem()
            assertThat(toResponseCall.response).isEqualTo(billingResponse)
            assertThat(toResponseCall.paymentDataUpdate).isEqualTo(paymentDataUpdate)
        }
    }

    @Test
    fun `initialization updates billing when shipping address is unavailable`() = runScenario(
        addressBuilderResultProvider = { addressSource ->
            when (addressSource) {
                CheckoutSessionResponse.TaxAddressSource.SHIPPING ->
                    CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable
                CheckoutSessionResponse.TaxAddressSource.BILLING ->
                    CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Available(BILLING_ADDRESS)
            }
        },
    ) {
        val paymentDataUpdate = GooglePayPaymentDataUpdate(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
            shippingAddress = null,
            billingAddress = BILLING_GOOGLE_PAY_ADDRESS,
        )

        val response = onPaymentDataChanged(paymentDataUpdate)

        assertThat(response).isEqualTo(providedMapperResponse)
        assertBuildCalls(GooglePayPaymentDataUpdate.CallbackTrigger.Initialize, paymentDataUpdate)
        val updateCall = taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()
        assertThat(updateCall.addressSource).isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)
        assertThat(updateCall.address).isEqualTo(BILLING_ADDRESS)
        assertThat(updateCall.checkoutSessionResponse).isEqualTo(providedState?.checkoutSessionResponse)
        assertThat(mapper.toResponseCalls.awaitItem().response).isEqualTo(providedUpdateResult.getOrNull())
    }

    @Test
    fun `initialization stops before billing when shipping tax update fails`() = runScenario(
        updateResult = Result.failure(IllegalStateException("Unable to compute tax")),
    ) {
        val paymentDataUpdate = GooglePayPaymentDataUpdate(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
            shippingAddress = SHIPPING_ADDRESS,
            billingAddress = BILLING_GOOGLE_PAY_ADDRESS,
        )

        val response = onPaymentDataChanged(paymentDataUpdate)

        assertThat(response.newTransactionInfo).isNull()
        assertThat(response.error?.intent).isEqualTo(GooglePayPaymentDataError.Intent.ShippingAddress)
        assertThat(response.error?.reason).isEqualTo(GooglePayPaymentDataError.Reason.ShippingAddressInvalid)
        assertThat(addressBuilder.buildCalls.awaitItem().addressSource)
            .isEqualTo(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
        assertThat(taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem().addressSource)
            .isEqualTo(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
    }

    @Test
    fun `initialization returns payment method error when billing tax update fails after shipping succeeds`() {
        val shippingResponse = CheckoutSessionResponseFactory.create(id = "cs_shipping")
        runScenario(
            updateResultProvider = { call ->
                when (call.addressSource) {
                    CheckoutSessionResponse.TaxAddressSource.SHIPPING -> Result.success(shippingResponse)
                    CheckoutSessionResponse.TaxAddressSource.BILLING ->
                        Result.failure(IllegalStateException("Unable to compute tax"))
                }
            },
        ) {
            val paymentDataUpdate = GooglePayPaymentDataUpdate(
                callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Initialize,
                shippingAddress = SHIPPING_ADDRESS,
                billingAddress = BILLING_GOOGLE_PAY_ADDRESS,
            )

            val response = onPaymentDataChanged(paymentDataUpdate)

            assertThat(response.newTransactionInfo).isNull()
            assertThat(response.error?.intent).isEqualTo(GooglePayPaymentDataError.Intent.PaymentMethod)
            assertThat(response.error?.reason).isEqualTo(GooglePayPaymentDataError.Reason.OtherError)
            assertBuildCalls(GooglePayPaymentDataUpdate.CallbackTrigger.Initialize, paymentDataUpdate)
            assertThat(taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem().addressSource)
                .isEqualTo(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
            val billingUpdateCall = taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()
            assertThat(billingUpdateCall.addressSource).isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)
            assertThat(billingUpdateCall.checkoutSessionResponse).isEqualTo(shippingResponse)
        }
    }

    @Test
    fun `onPaymentDataChanged updates tax region & responds successfully for shipping address change`() = successTest(
        callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.ShippingAddress,
    )

    @Test
    fun `onPaymentDataChanged updates billing tax region for payment method change`() = successTest(
        callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod,
    )

    @Test
    fun `onPaymentDataChanged returns error when updating tax region fails`() = runScenario(
        updateResult = Result.failure(IllegalStateException("Unable to compute tax")),
    ) {
        val paymentDataUpdate = GooglePayPaymentDataUpdate(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.ShippingAddress,
            shippingAddress = SHIPPING_ADDRESS,
            billingAddress = null,
        )

        val response = onPaymentDataChanged(paymentDataUpdate)

        assertThat(response.newTransactionInfo).isNull()

        val error = response.error
        assertThat(error).isNotNull()
        assertThat(error?.reason).isEqualTo(GooglePayPaymentDataError.Reason.ShippingAddressInvalid)
        assertThat(error?.message).isEqualTo("Something went wrong")
        assertThat(error?.intent).isEqualTo(GooglePayPaymentDataError.Intent.ShippingAddress)

        assertThat(addressBuilder.buildCalls.awaitItem()).isNotNull()
        assertThat(taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()).isNotNull()
    }

    @Test
    fun `onPaymentDataChanged returns payment method error when updating billing tax region fails`() = runScenario(
        updateResult = Result.failure(IllegalStateException("Unable to compute tax")),
    ) {
        val paymentDataUpdate = GooglePayPaymentDataUpdate(
            callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod,
            shippingAddress = null,
            billingAddress = SHIPPING_ADDRESS,
        )

        val response = onPaymentDataChanged(paymentDataUpdate)

        assertThat(response.newTransactionInfo).isNull()

        val error = response.error
        assertThat(error).isNotNull()
        assertThat(error?.reason).isEqualTo(GooglePayPaymentDataError.Reason.OtherError)
        assertThat(error?.message).isEqualTo("Something went wrong")
        assertThat(error?.intent).isEqualTo(GooglePayPaymentDataError.Intent.PaymentMethod)

        assertThat(addressBuilder.buildCalls.awaitItem()).isNotNull()
        val updateCall = taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()
        assertThat(updateCall.addressSource).isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)
    }

    @Test
    fun `onPaymentDataChanged for shipping option maps state without updating tax region`() = unsupportedCallbackTest(
        callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.ShippingOption,
        expectedTriggerParam = "shipping_option",
    )

    @Test
    fun `onPaymentDataChanged for offer maps state without updating tax region`() = unsupportedCallbackTest(
        callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.Offer,
        expectedTriggerParam = "offer",
    )

    private fun unsupportedCallbackTest(
        callbackTrigger: GooglePayPaymentDataUpdate.CallbackTrigger,
        expectedTriggerParam: String,
    ) = runScenario(
        mapperResponse = GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null),
    ) {
        val paymentDataUpdate = GooglePayPaymentDataUpdate(
            callbackTrigger = callbackTrigger,
            shippingAddress = null,
            billingAddress = null,
        )

        val response = onPaymentDataChanged(paymentDataUpdate)

        assertThat(response.newTransactionInfo).isNull()
        assertThat(response.error).isNull()

        val toResponseCall = mapper.toResponseCalls.awaitItem()

        assertThat(toResponseCall.countryCode).isEqualTo(providedState?.checkoutSessionResponse?.merchantCountry)
        assertThat(toResponseCall.response).isEqualTo(providedState?.checkoutSessionResponse)
        assertThat(toResponseCall.paymentDataUpdate).isEqualTo(paymentDataUpdate)

        val call = errorReporter.awaitCall()
        assertThat(call.errorEvent).isEqualTo(
            ErrorReporter.UnexpectedErrorEvent.CHECKOUT_SESSION_GOOGLE_PAY_UNEXPECTED_CALLBACK_TRIGGER
        )
        assertThat(call.additionalNonPiiParams)
            .isEqualTo(mapOf("unexpected_trigger_type" to expectedTriggerParam))
    }

    private fun addressUnavailableTest(
        callbackTrigger: GooglePayPaymentDataUpdate.CallbackTrigger
    ) {
        runScenario(
            addressBuilderResult = CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable,
            mapperResponse = GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null),
        ) {
            val paymentDataUpdate = GooglePayPaymentDataUpdate(
                callbackTrigger = callbackTrigger,
                shippingAddress = null,
                billingAddress = null,
            )

            val response = onPaymentDataChanged(paymentDataUpdate)

            val expectedSources = when (callbackTrigger) {
                GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod ->
                    listOf(CheckoutSessionResponse.TaxAddressSource.BILLING)
                GooglePayPaymentDataUpdate.CallbackTrigger.Initialize -> listOf(
                    CheckoutSessionResponse.TaxAddressSource.SHIPPING,
                    CheckoutSessionResponse.TaxAddressSource.BILLING,
                )
                else -> listOf(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
            }
            expectedSources.forEach { expectedSource ->
                val buildCall = addressBuilder.buildCalls.awaitItem()
                assertThat(buildCall.paymentDataUpdate.shippingAddress).isNull()
                assertThat(buildCall.paymentDataUpdate.callbackTrigger).isEqualTo(callbackTrigger)
                assertThat(buildCall.addressSource).isEqualTo(expectedSource)
            }

            assertThat(response).isEqualTo(providedMapperResponse)

            val toResponseCall = mapper.toResponseCalls.awaitItem()
            assertThat(toResponseCall.countryCode).isEqualTo(providedState?.checkoutSessionResponse?.merchantCountry)
            assertThat(toResponseCall.response).isEqualTo(providedState?.checkoutSessionResponse)
            assertThat(toResponseCall.paymentDataUpdate).isEqualTo(paymentDataUpdate)
        }
    }

    private fun successTest(
        callbackTrigger: GooglePayPaymentDataUpdate.CallbackTrigger
    ) {
        runScenario(
            addressBuilderResultProvider = { addressSource ->
                if (
                    callbackTrigger == GooglePayPaymentDataUpdate.CallbackTrigger.Initialize &&
                    addressSource == CheckoutSessionResponse.TaxAddressSource.BILLING
                ) {
                    CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable
                } else {
                    CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Available(ADDRESS)
                }
            },
            state = CheckoutElementsControllerStateFactory.create(
                checkoutSessionResponse = CheckoutSessionResponseFactory.create(
                    id = "cs_${UUID.randomUUID()}",
                )
            ),
            mapperResponse = GooglePayPaymentDataUpdateResponse(
                newTransactionInfo = TRANSACTION_INFO,
                error = null,
            )
        ) {
            val paymentDataUpdate = GooglePayPaymentDataUpdate(
                callbackTrigger = callbackTrigger,
                shippingAddress = SHIPPING_ADDRESS.takeUnless {
                    callbackTrigger == GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod
                },
                billingAddress = SHIPPING_ADDRESS.takeIf {
                    callbackTrigger == GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod
                },
            )

            val response = onPaymentDataChanged(paymentDataUpdate)

            assertThat(response).isEqualTo(providedMapperResponse)

            assertBuildCalls(
                callbackTrigger = callbackTrigger,
                paymentDataUpdate = paymentDataUpdate,
            )

            val updateCall = taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem()
            val expectedAddressSource =
                if (callbackTrigger == GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod) {
                    CheckoutSessionResponse.TaxAddressSource.BILLING
                } else {
                    CheckoutSessionResponse.TaxAddressSource.SHIPPING
                }
            assertThat(updateCall.addressSource).isEqualTo(expectedAddressSource)
            assertThat(updateCall.address).isEqualTo(ADDRESS)
            assertThat(updateCall.checkoutSessionResponse).isEqualTo(providedState?.checkoutSessionResponse)

            val toResponseCall = mapper.toResponseCalls.awaitItem()
            assertThat(toResponseCall.countryCode).isEqualTo(providedState?.checkoutSessionResponse?.merchantCountry)
            assertThat(toResponseCall.response).isEqualTo(providedUpdateResult.getOrNull())
            assertThat(toResponseCall.paymentDataUpdate.callbackTrigger).isEqualTo(callbackTrigger)
            assertThat(toResponseCall.paymentDataUpdate.shippingAddress).isEqualTo(paymentDataUpdate.shippingAddress)
            assertThat(toResponseCall.paymentDataUpdate.billingAddress).isEqualTo(paymentDataUpdate.billingAddress)
        }
    }

    private suspend fun Scenario.assertBuildCalls(
        callbackTrigger: GooglePayPaymentDataUpdate.CallbackTrigger,
        paymentDataUpdate: GooglePayPaymentDataUpdate,
    ) {
        val expectedBuildSources = when (callbackTrigger) {
            GooglePayPaymentDataUpdate.CallbackTrigger.Initialize -> listOf(
                CheckoutSessionResponse.TaxAddressSource.SHIPPING,
                CheckoutSessionResponse.TaxAddressSource.BILLING,
            )
            GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod ->
                listOf(CheckoutSessionResponse.TaxAddressSource.BILLING)
            else -> listOf(CheckoutSessionResponse.TaxAddressSource.SHIPPING)
        }
        expectedBuildSources.forEach { expectedSource ->
            val buildCall = addressBuilder.buildCalls.awaitItem()
            assertThat(buildCall.paymentDataUpdate.callbackTrigger).isEqualTo(callbackTrigger)
            assertThat(buildCall.paymentDataUpdate.shippingAddress).isEqualTo(paymentDataUpdate.shippingAddress)
            assertThat(buildCall.paymentDataUpdate.billingAddress).isEqualTo(paymentDataUpdate.billingAddress)
            assertThat(buildCall.addressSource).isEqualTo(expectedSource)
        }
    }

    private fun runAmountScenario(block: suspend Scenario.() -> Unit) = runScenario(
        addressBuilderResult = CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable,
        block = block,
    )

    private fun runScenario(
        state: CheckoutElementsControllerState? = CheckoutElementsControllerStateFactory.create(),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        addressBuilderResult: CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result =
            CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Available(ADDRESS),
        addressBuilderResultProvider: (
            (CheckoutSessionResponse.TaxAddressSource) ->
                CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result
        )? = null,
        mapperResponse: GooglePayPaymentDataUpdateResponse =
            GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null),
        updateResult: Result<CheckoutSessionResponse> = Result.success(UPDATED_CHECKOUT_SESSION_RESPONSE),
        updateResultProvider: (
            (FakeCheckoutSessionTaxRegionUpdater.UpdateServerStateIfNeededCall) -> Result<CheckoutSessionResponse>
        )? = null,
        block: suspend Scenario.() -> Unit
    ) = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val addressBuilder = FakeCheckoutGooglePayPaymentDataUpdateAddressBuilder(
            addressBuilderResultProvider ?: { addressBuilderResult }
        )
        val mapper = FakeCheckoutGooglePayPaymentDataUpdateMapper(mapperResponse)
        val taxRegionUpdater = FakeCheckoutSessionTaxRegionUpdater(
            updateResultProvider ?: { updateResult }
        )
        val errorReporter = FakeErrorReporter()

        val callback = CheckoutGooglePayPaymentDataUpdateCallback(
            context = context,
            taxRegionUpdater = taxRegionUpdater.mocked,
            stateHolder = CheckoutElementsControllerStateFactory.createStateHolder(
                savedStateHandle = SavedStateHandle(),
            ).apply {
                this.state = state
            },
            addressBuilder = addressBuilder,
            mapper = mapper,
            errorReporter = errorReporter,
            savedStateHandle = savedStateHandle,
        )

        block(
            Scenario(
                callback = callback,
                addressBuilder = addressBuilder,
                mapper = mapper,
                taxRegionUpdater = taxRegionUpdater,
                errorReporter = errorReporter,
                providedMapperResponse = mapperResponse,
                providedState = state,
                providedUpdateResult = updateResult,
            )
        )

        addressBuilder.ensureAllEventsConsumed()
        mapper.ensureAllEventsConsumed()
        taxRegionUpdater.ensureAllEventsConsumed()
        errorReporter.ensureAllEventsConsumed()
    }

    private class Scenario(
        val callback: CheckoutGooglePayPaymentDataUpdateCallback,
        val addressBuilder: FakeCheckoutGooglePayPaymentDataUpdateAddressBuilder,
        val mapper: FakeCheckoutGooglePayPaymentDataUpdateMapper,
        val taxRegionUpdater: FakeCheckoutSessionTaxRegionUpdater,
        val errorReporter: FakeErrorReporter,
        val providedMapperResponse: GooglePayPaymentDataUpdateResponse,
        val providedState: CheckoutElementsControllerState?,
        val providedUpdateResult: Result<CheckoutSessionResponse>,
    ) {
        suspend fun assertPaymentMethodUpdateSource(expected: InvocationSource) {
            changePaymentMethod()
            assertThat(taxRegionUpdater.updateServerStateIfNeededCalls.awaitItem().invocationSource).isEqualTo(expected)
        }

        suspend fun showTotal(amount: Long) {
            mapper.response = GooglePayPaymentDataUpdateResponse(
                newTransactionInfo = transactionInfo(amount),
                error = null,
            )
            changePaymentMethod()
        }

        suspend fun changePaymentMethod() {
            onPaymentDataChanged(
                GooglePayPaymentDataUpdate(
                    callbackTrigger = GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod,
                    shippingAddress = null,
                    billingAddress = BILLING_GOOGLE_PAY_ADDRESS,
                )
            )
            val buildCall = addressBuilder.buildCalls.awaitItem()
            assertThat(buildCall.addressSource).isEqualTo(CheckoutSessionResponse.TaxAddressSource.BILLING)
            mapper.toResponseCalls.awaitItem()
        }

        // Match Google Pay's work scope: state reads must be safe on a real background thread.
        suspend fun onPaymentDataChanged(
            update: GooglePayPaymentDataUpdate,
        ): GooglePayPaymentDataUpdateResponse = withContext(Dispatchers.IO) {
            assertThat(Thread.currentThread()).isNotSameInstanceAs(Looper.getMainLooper().thread)
            callback.onPaymentDataChanged(update)
        }
    }

    private class FakeCheckoutSessionTaxRegionUpdater(
        private val updateResult: (UpdateServerStateIfNeededCall) -> Result<CheckoutSessionResponse>
    ) {
        val mocked = mock<CheckoutSessionTaxRegionUpdater>()
        val updateServerStateIfNeededCalls = Turbine<UpdateServerStateIfNeededCall>()

        init {
            whenever {
                mocked.updateServerStateIfNeeded(
                    checkoutSessionResponse = any(),
                    addressSource = any(),
                    invocationSource = any(),
                    address = any()
                )
            } doAnswer { invocation ->
                val call = UpdateServerStateIfNeededCall(
                    checkoutSessionResponse = invocation.component1(),
                    addressSource = invocation.component2(),
                    invocationSource = invocation.component3(),
                    address = invocation.component4(),
                )
                updateServerStateIfNeededCalls.add(call)

                updateResult(call)
            }
        }

        fun ensureAllEventsConsumed() {
            updateServerStateIfNeededCalls.ensureAllEventsConsumed()
        }

        data class UpdateServerStateIfNeededCall(
            val checkoutSessionResponse: CheckoutSessionResponse,
            val addressSource: CheckoutSessionResponse.TaxAddressSource,
            val invocationSource: InvocationSource,
            val address: CheckoutElementsController.Address.State,
        )
    }

    private companion object {
        fun attributionMetadata(isExpressCheckoutElement: Boolean) = ClientAttributionMetadata.CheckoutSession(
            elementsSessionConfigId = null,
            paymentMethodSelectionFlow = null,
            checkoutSessionId = "cs_test",
            checkoutConfigId = null,
            configuredElements = listOf("mobile-payment-element", "mobile-express-checkout-element"),
            isExpressCheckoutElement = isExpressCheckoutElement,
            stripeSdkVersion = "test",
        )

        fun transactionInfo(amount: Long) = GooglePayJsonFactory.TransactionInfo(
            currencyCode = "USD",
            totalPriceStatus = GooglePayJsonFactory.TransactionInfo.TotalPriceStatus.Estimated,
            countryCode = "US",
            transactionId = null,
            totalPrice = amount,
            totalPriceLabel = null,
            checkoutOption = GooglePayJsonFactory.TransactionInfo.CheckoutOption.Default,
        )

        val SHIPPING_ADDRESS = GooglePayPaymentDataUpdate.GooglePayAddress(
            administrativeArea = "CA",
            countryCode = "US",
            locality = "South San Francisco",
            postalCode = "94080",
            iso3166AdministrativeArea = null,
        )

        val BILLING_GOOGLE_PAY_ADDRESS = GooglePayPaymentDataUpdate.GooglePayAddress(
            administrativeArea = "NY",
            countryCode = "US",
            locality = "New York",
            postalCode = "10011",
            iso3166AdministrativeArea = null,
        )

        val BILLING_ADDRESS = CheckoutElementsController.Address(country = "US")
            .city("New York")
            .postalCode("10011")
            .state("NY")
            .build()

        val ADDRESS = CheckoutElementsController.Address(country = "US")
            .city("South San Francisco")
            .postalCode("94080")
            .state("CA")
            .build()

        val UPDATED_CHECKOUT_SESSION_RESPONSE = CheckoutSessionResponseFactory.create(merchantCountry = "US")

        val TRANSACTION_INFO = GooglePayJsonFactory.TransactionInfo(
            currencyCode = "USD",
            totalPriceStatus = GooglePayJsonFactory.TransactionInfo.TotalPriceStatus.Estimated,
            countryCode = "US",
            transactionId = "transaction_id",
            totalPrice = 1000L,
            totalPriceLabel = "Total",
            checkoutOption = GooglePayJsonFactory.TransactionInfo.CheckoutOption.Default,
        )
    }
}
