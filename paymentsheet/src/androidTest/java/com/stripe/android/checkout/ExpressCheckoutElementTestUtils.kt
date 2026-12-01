package com.stripe.android.checkout

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Parcelable
import androidx.core.os.BundleCompat
import androidx.test.espresso.intent.Intents.getIntents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import com.google.common.truth.Truth.assertThat
import com.stripe.android.GooglePayJsonFactory
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataError
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdate
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateCallback
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkActivity
import com.stripe.android.link.LinkActivityContract
import com.stripe.android.link.LinkActivityResult
import com.stripe.android.link.NativeLinkArgs
import com.stripe.android.model.Address
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.ShippingInformation
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.testing.PaymentMethodFactory
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.json.JSONArray
import org.json.JSONObject

internal fun enqueueSuccessfulGooglePayPayment(
    paymentMethod: PaymentMethod,
    shippingInformation: ShippingInformation? = null,
    paymentDataUpdate: GooglePayPaymentDataUpdate? = null,
    paymentDataUpdates: List<GooglePayPaymentDataUpdate> = listOfNotNull(paymentDataUpdate),
    expectedCallbackTotals: List<Long>? = null,
) {
    enqueueGooglePayPaymentResult(
        GooglePayPaymentMethodLauncher.Result.Completed(
            paymentMethod = paymentMethod,
            shippingInformation = shippingInformation,
        ),
        paymentDataUpdate = paymentDataUpdate,
        paymentDataUpdates = paymentDataUpdates,
        expectedCallbackTotals = expectedCallbackTotals,
    )
}

internal const val EXPECTED_AMOUNT_MISMATCH_CODE = "checkout_expected_amount_does_not_match_amount_due"

internal fun expectedAmountMismatchResponse(response: MockResponse) {
    response.setResponseCode(400)
    response.setBody(
        """
        {
          "error": {
            "type": "invalid_request_error",
            "code": "$EXPECTED_AMOUNT_MISMATCH_CODE",
            "param": "expected_amount",
            "message": "The expected amount does not match the amount due."
          }
        }
        """.trimIndent()
    )
}

internal fun createCheckoutInitResponseWithRequiredShippingAddressForAutomaticTax(
    response: MockResponse,
    modify: (JSONObject) -> Unit = {},
) {
    createCheckoutInitResponseWithRequiredShippingAddress(response) { json ->
        json.put(
            "automatic_tax",
            JSONObject()
                .put("enabled", true)
                .put("status", "ready")
                .put("address_source", "shipping")
        )
        json.getJSONObject("automatic_tax").put("status", "requires_address")
        modify(json)
    }
}

internal fun createCheckoutInitResponseWithRequiredShippingAddress(
    response: MockResponse,
    modify: (JSONObject) -> Unit = {},
) {
    response.testBodyFromFile("checkout-session-init.json") { json ->
        json.put("customer_email", "checkout@example.com")
        json.put(
            "shipping_address_collection",
            JSONObject().put("allowed_countries", JSONArray(listOf("US", "CA")))
        )
        modify(json)
    }
}

internal fun enqueueFailedGooglePayPayment(error: Throwable) {
    enqueueGooglePayPaymentResult(
        GooglePayPaymentMethodLauncher.Result.Failed(
            error = error,
            errorCode = GooglePayPaymentMethodLauncher.INTERNAL_ERROR,
        ),
        paymentDataUpdate = null,
    )
}

internal fun enqueueCanceledGooglePayPayment(
    paymentDataUpdate: GooglePayPaymentDataUpdate? = null,
    expectedPaymentDataUpdateError: GooglePayPaymentDataError? = null,
) {
    enqueueGooglePayPaymentResult(
        GooglePayPaymentMethodLauncher.Result.Canceled,
        paymentDataUpdate = paymentDataUpdate,
        expectedPaymentDataUpdateError = expectedPaymentDataUpdateError,
    )
}

private fun enqueueGooglePayPaymentResult(
    result: GooglePayPaymentMethodLauncher.Result,
    paymentDataUpdate: GooglePayPaymentDataUpdate?,
    expectedPaymentDataUpdateError: GooglePayPaymentDataError? = null,
    paymentDataUpdates: List<GooglePayPaymentDataUpdate> = listOfNotNull(paymentDataUpdate),
    expectedCallbackTotals: List<Long>? = null,
) {
    val activityResult = Instrumentation.ActivityResult(
        Activity.RESULT_OK,
        Intent().putExtra(
            "extra_result",
            result,
        ),
    )
    intending(hasComponent(GOOGLE_PAY_ACTIVITY_NAME)).respondWithFunction { intent ->
        paymentDataUpdates.forEachIndexed { index, update ->
            val response = runBlocking {
                googlePayPaymentDataUpdateCallback(intent).onPaymentDataChanged(update)
            }
            assertThat(response.error).isEqualTo(expectedPaymentDataUpdateError)
            expectedCallbackTotals?.let { totals ->
                assertThat(response.newTransactionInfo?.totalPrice).isEqualTo(totals[index])
            }
        }
        activityResult
    }
}

internal fun assertGooglePayCalled() {
    assertThat(
        getIntents().filter(hasComponent(GOOGLE_PAY_ACTIVITY_NAME)::matches)
    ).hasSize(1)
}

internal fun assertGooglePayCalledWithShippingAddressParameters(
    expected: GooglePayJsonFactory.ShippingAddressParameters,
) {
    assertGooglePayCalled()

    val shippingAddressParameters = googlePayLauncherArg("shippingAddressParameters")
    assertThat(shippingAddressParameters).isEqualTo(expected)
}

internal fun assertGooglePayCalledWithRequiredBillingAddress() {
    assertGooglePayCalled()

    val config = googlePayLauncherArg("config") as GooglePayPaymentMethodLauncher.Config
    assertThat(config.billingAddressConfig).isEqualTo(
        GooglePayPaymentMethodLauncher.BillingAddressConfig(
            isRequired = true,
            format = GooglePayPaymentMethodLauncher.BillingAddressConfig.Format.Full,
            isPhoneNumberRequired = false,
        )
    )
}

internal fun enqueueSuccessfulNativeLinkPayment() {
    enqueueNativeLinkPaymentResult(
        LinkActivityResult.Completed(LinkAccountUpdate.None)
    )
}

internal fun enqueueNativeLinkPaymentMethod(paymentMethod: PaymentMethod) {
    enqueueNativeLinkPaymentResult(
        LinkActivityResult.PaymentMethodObtained(paymentMethod)
    )
}

internal fun createPaymentMethodWithBillingAddress(): PaymentMethod {
    return PaymentMethodFactory.card(
        last4 = "4242",
        id = "pm_1234",
        billingDetails = PaymentMethod.BillingDetails(
            address = Address(
                city = "San Francisco",
                country = "US",
                line1 = "510 Townsend St",
                line2 = "Floor 3",
                postalCode = "94103",
                state = "CA",
            ),
        ),
    )
}

internal fun createShippingInformation(): ShippingInformation {
    return ShippingInformation(
        address = Address(
            city = "San Francisco",
            country = "US",
            line1 = "510 Townsend St",
            line2 = "Floor 3",
            postalCode = "94103",
            state = "CA",
        ),
        name = "Jenny Rosen",
        phone = null,
    )
}

internal fun enqueueFailedNativeLinkPayment(error: Throwable) {
    enqueueNativeLinkPaymentResult(
        LinkActivityResult.Failed(
            error = error,
            linkAccountUpdate = LinkAccountUpdate.None,
        )
    )
}

private fun enqueueNativeLinkPaymentResult(result: LinkActivityResult) {
    intending(hasComponent(LinkActivity::class.java.name)).respondWith(
        Instrumentation.ActivityResult(
            LinkActivity.RESULT_COMPLETE,
            Intent().putExtra(
                LinkActivityContract.EXTRA_RESULT,
                result,
            ),
        )
    )
}

internal fun assertNativeLinkCalled() {
    assertThat(
        getIntents().filter(hasComponent(LinkActivity::class.java.name)::matches)
    ).hasSize(1)
}

internal fun assertNativeLinkCalledWithRequiredBillingAddress() {
    assertNativeLinkCalled()

    val intent = getIntents().single { hasComponent(LinkActivity::class.java.name).matches(it) }
    val args = intent.extras?.let {
        BundleCompat.getParcelable(it, LinkActivity.EXTRA_ARGS, NativeLinkArgs::class.java)
    }
    assertThat(args?.configuration?.billingDetailsCollectionConfiguration).isEqualTo(
        PaymentSheet.BillingDetailsCollectionConfiguration(
            address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full,
        )
    )
}

private fun googlePayLauncherArg(name: String): Any? {
    val intent = getIntents().single { hasComponent(GOOGLE_PAY_ACTIVITY_NAME).matches(it) }
    return googlePayLauncherArg(intent, name)
}

private fun googlePayLauncherArg(intent: Intent, name: String): Any? {
    val args = intent.extras?.let {
        BundleCompat.getParcelable(it, "extra_args", Parcelable::class.java)
    }
    return requireNotNull(args).javaClass
        .getDeclaredField(name)
        .apply { isAccessible = true }
        .get(args)
}

private fun googlePayPaymentDataUpdateCallback(intent: Intent): GooglePayPaymentDataUpdateCallback {
    val dynamicCallbackId = requireNotNull(googlePayLauncherArg(intent, "dynamicCallbackId"))
    val registryClass = Class.forName(
        "com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateCallbackRegistry"
    )
    val registry = registryClass.getDeclaredField("INSTANCE").get(null)
    val registeredCallbacks = registryClass.getDeclaredField("registeredCallbacks")
        .apply { isAccessible = true }
        .get(registry) as Map<*, *>
    return requireNotNull(registeredCallbacks[dynamicCallbackId]) as GooglePayPaymentDataUpdateCallback
}

private const val GOOGLE_PAY_ACTIVITY_NAME =
        "com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncherActivity"
