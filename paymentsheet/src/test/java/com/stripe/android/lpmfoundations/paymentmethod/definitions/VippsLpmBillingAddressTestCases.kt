package com.stripe.android.lpmfoundations.paymentmethod.definitions

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.CLIENT_ATTRIBUTION_METADATA
import com.stripe.android.model.Address
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.uicore.elements.FormFieldId

private val vippsFullRawValues = mapOf(
    FormFieldId.Line1 to "Karl Johans gate 1",
    FormFieldId.Line2 to "Etasje 2",
    FormFieldId.City to "Oslo",
    FormFieldId.PostalCode to "0154",
    FormFieldId.Country to "NO",
)

private val vippsNoBillingDetailsExpectedPaymentMethodParams = PaymentMethodCreateParams.createWithOverride(
    code = PaymentMethod.Type.Vipps.code,
    billingDetails = null,
    requiresMandate = false,
    overrideParamMap = mapOf(
        "type" to PaymentMethod.Type.Vipps.code,
    ),
    productUsage = emptySet(),
    allowRedisplay = PaymentMethod.AllowRedisplay.UNSPECIFIED,
    clientAttributionMetadata = CLIENT_ATTRIBUTION_METADATA,
)

private val vippsWithBillingAddressExpectedPaymentMethodParams = PaymentMethodCreateParams.createWithOverride(
    code = PaymentMethod.Type.Vipps.code,
    billingDetails = PaymentMethod.BillingDetails(
        address = Address(
            line1 = "Karl Johans gate 1",
            line2 = "Etasje 2",
            city = "Oslo",
            country = "NO",
            postalCode = "0154",
        ),
    ),
    requiresMandate = false,
    overrideParamMap = mapOf(
        "type" to PaymentMethod.Type.Vipps.code,
        "billing_details" to mapOf(
            "address" to mapOf(
                "line1" to "Karl Johans gate 1",
                "line2" to "Etasje 2",
                "city" to "Oslo",
                "country" to "NO",
                "postal_code" to "0154",
            ),
        ),
    ),
    productUsage = emptySet(),
    allowRedisplay = PaymentMethod.AllowRedisplay.UNSPECIFIED,
    clientAttributionMetadata = CLIENT_ATTRIBUTION_METADATA,
)

internal val vippsTestCases = LpmBillingAddressTestConfiguration.IntentScenario.entries.flatMap { intentScenario ->
    listOf(
        LpmBillingAddressFormValuesToParamsTestCase(
            name = "Vipps $intentScenario Never",
            config = LpmBillingAddressTestConfiguration(
                paymentMethodType = PaymentMethod.Type.Vipps,
                billingDetailsCollectionMode = LpmBillingDetailsCollectionMode.Never,
                intentScenario = intentScenario,
                termsDisplay = PaymentSheet.TermsDisplay.AUTOMATIC,
            ),
            rawValues = vippsFullRawValues,
            expectedParams = LpmBillingAddressFormParams(
                createParams = vippsNoBillingDetailsExpectedPaymentMethodParams,
                optionsParams = null,
                extraParams = null,
            ),
        ),
        LpmBillingAddressFormValuesToParamsTestCase(
            name = "Vipps $intentScenario Automatic without tax",
            config = LpmBillingAddressTestConfiguration(
                paymentMethodType = PaymentMethod.Type.Vipps,
                billingDetailsCollectionMode = LpmBillingDetailsCollectionMode.AutomaticWithoutTax,
                intentScenario = intentScenario,
                termsDisplay = PaymentSheet.TermsDisplay.AUTOMATIC,
            ),
            rawValues = vippsFullRawValues,
            expectedParams = LpmBillingAddressFormParams(
                createParams = vippsNoBillingDetailsExpectedPaymentMethodParams,
                optionsParams = null,
                extraParams = null,
            ),
        ),
        LpmBillingAddressFormValuesToParamsTestCase(
            name = "Vipps $intentScenario Full",
            config = LpmBillingAddressTestConfiguration(
                paymentMethodType = PaymentMethod.Type.Vipps,
                billingDetailsCollectionMode = LpmBillingDetailsCollectionMode.Full,
                intentScenario = intentScenario,
                termsDisplay = PaymentSheet.TermsDisplay.AUTOMATIC,
            ),
            rawValues = vippsFullRawValues,
            expectedParams = LpmBillingAddressFormParams(
                createParams = vippsWithBillingAddressExpectedPaymentMethodParams,
                optionsParams = null,
                extraParams = null,
            ),
        ),
    )
}
