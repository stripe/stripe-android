package com.stripe.android.paymentsheet.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.stripe.android.core.model.CountryCode
import com.stripe.android.core.utils.FeatureFlags.serverPaymentMethodAvailabilityEnabled
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.link.TestFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.Address
import com.stripe.android.model.CardBrand
import com.stripe.android.model.ConfirmPaymentIntentParams
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.model.CvcCheck
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountTextBuilder
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.ui.getLabel
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.testing.PaymentMethodFactory
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestParameterInjector

@RunWith(RobolectricTestParameterInjector::class)
class PaymentSelectionTest {
    @Rule
    fun enableServerAvailability() = FeatureFlagTestRule(serverPaymentMethodAvailabilityEnabled, isEnabled = true)

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `isSupportedBy checks new payment method type`(@TestParameter supported: Boolean) {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = if (supported) listOf("card", "cashapp") else listOf("card"),
            ),
        )

        assertThat(
            PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION.isSupportedBy(metadata, paymentMethods = null)
        ).isEqualTo(supported)
    }

    @Test
    fun `isSupportedBy checks saved payment method type even when it is in the customer list`(
        @TestParameter supported: Boolean,
    ) {
        val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = if (supported) listOf("card", "cashapp") else listOf("cashapp"),
            ),
            hasCustomerConfiguration = true,
        )

        assertThat(
            PaymentSelection.Saved(paymentMethod).isSupportedBy(metadata, listOf(paymentMethod))
        ).isEqualTo(supported)
    }

    @Test
    fun `isSupportedBy requires saved payment method in the customer list`(@TestParameter available: Boolean) {
        val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD

        assertThat(
            PaymentSelection.Saved(paymentMethod).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(hasCustomerConfiguration = true),
                paymentMethods = if (available) listOf(paymentMethod.copy()) else emptyList(),
            )
        ).isEqualTo(available)
    }

    @Test
    fun `isSupportedBy rejects saved payment method when customer list is null`() {
        assertThat(
            PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
                paymentMethods = null,
            )
        ).isFalse()
    }

    @Test
    fun `isSupportedBy compares whole saved payment method rather than just its id`() {
        val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        val updatedPaymentMethod = paymentMethod.copy(
            billingDetails = PaymentMethod.BillingDetails(email = "updated@example.com"),
        )
        assertThat(updatedPaymentMethod.id).isEqualTo(paymentMethod.id)
        assertThat(updatedPaymentMethod).isNotEqualTo(paymentMethod)

        assertThat(
            PaymentSelection.Saved(paymentMethod).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(hasCustomerConfiguration = true),
                paymentMethods = listOf(updatedPaymentMethod),
            )
        ).isFalse()
    }

    @Test
    fun `isSupportedBy rejects saved payment method with unknown type`() {
        val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(type = null)

        assertThat(
            PaymentSelection.Saved(paymentMethod).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
                paymentMethods = listOf(paymentMethod),
            )
        ).isFalse()
    }

    @Test
    fun `isSupportedBy checks Google Pay readiness`(@TestParameter ready: Boolean) {
        assertThat(
            PaymentSelection.GooglePay.isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(isGooglePayReady = ready),
                paymentMethods = null,
            )
        ).isEqualTo(ready)
    }

    @Test
    fun `isSupportedBy checks Link availability`(@TestParameter available: Boolean) {
        val linkState = LinkState(
            configuration = TestFactory.LINK_CONFIGURATION,
            loginState = LinkState.LoginState.LoggedOut,
            signupMode = null,
        )

        assertThat(
            PaymentSelection.Link(brand = LinkBrand.Link).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                    linkState = linkState.takeIf { available },
                ),
                paymentMethods = null,
            )
        ).isEqualTo(available)
    }

    @Test
    fun `isSupportedBy checks external payment method availability`(@TestParameter available: Boolean) {
        val spec = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC

        assertThat(
            PaymentMethodFixtures.createExternalPaymentMethod(spec).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                    externalPaymentMethodSpecs = if (available) listOf(spec) else emptyList(),
                ),
                paymentMethods = null,
            )
        ).isEqualTo(available)
    }

    @Test
    fun `isSupportedBy checks custom payment method availability`(@TestParameter available: Boolean) {
        val paymentMethod = PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD

        assertThat(
            PaymentMethodFixtures.createCustomPaymentMethod(paymentMethod).isSupportedBy(
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                    displayableCustomPaymentMethods = if (available) listOf(paymentMethod) else emptyList(),
                ),
                paymentMethods = null,
            )
        ).isEqualTo(available)
    }

    @Test
    fun `external and custom selections follow the server list even when both remain in metadata`() {
        val external = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
        val custom = PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD
        val externalSelection = PaymentMethodFixtures.createExternalPaymentMethod(external)
        val customSelection = PaymentMethodFixtures.createCustomPaymentMethod(custom)

        fun metadataOffering(code: String) = PaymentMethodMetadataFactory.create(
            externalPaymentMethodSpecs = listOf(external),
            displayableCustomPaymentMethods = listOf(custom),
            mobileSession = MobileSession.Session(
                paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
                    paymentMethods = listOf(MobileSession.PaymentMethodEntry(type = code, display = null)),
                    linkEnabled = false,
                ),
                logMessages = null,
            ),
        )

        val before = metadataOffering(external.type)
        val after = metadataOffering(custom.id)
        assertThat(externalSelection.isSupportedBy(before, paymentMethods = null)).isTrue()
        assertThat(externalSelection.isSupportedBy(after, paymentMethods = null)).isFalse()
        assertThat(customSelection.isSupportedBy(after, paymentMethods = null)).isTrue()
        assertThat(customSelection.isSupportedBy(before, paymentMethods = null)).isFalse()
    }

    @Test
    fun `Doesn't display a mandate for Link`() {
        val link = PaymentSelection.Link(brand = LinkBrand.Link)
        val result = link.mandateText(
            merchantName = "Merchant",
            isSetupFlow = false,
        )
        assertThat(result).isNull()
    }

    @Test
    fun `Instant Debits billing details come from the linked payment method`() {
        val billingDetails = PaymentMethod.BillingDetails(address = Address(country = "FR"))
        val selection = PaymentMethodFixtures.US_BANK_PAYMENT_SELECTION.copy(
            instantDebits = PaymentSelection.New.USBankAccount.InstantDebitsInfo(
                paymentMethod = PaymentMethodFixtures.LINK_PAYMENT_METHOD.copy(billingDetails = billingDetails),
                linkMode = null,
            )
        )

        assertThat(selection.billingDetails).isEqualTo(billingDetails)
    }

    @Test
    fun `Link billingDetails returns null when selectedPayment is null`() {
        val link = PaymentSelection.Link(brand = LinkBrand.Link, selectedPayment = null)

        assertThat(link.billingDetails).isNull()
    }

    @Test
    fun `Link billingDetails returns complete billing details when selectedPayment has full billing info`() {
        val billingAddress = ConsumerPaymentDetails.BillingAddress(
            name = "John Doe",
            line1 = "123 Main St",
            line2 = "Apt 4B",
            administrativeArea = "CA",
            locality = "San Francisco",
            postalCode = "94111",
            countryCode = CountryCode.US,
        )

        val paymentDetails = ConsumerPaymentDetails.Card(
            id = "pm_123",
            last4 = "4242",
            isDefault = true,
            nickname = "My Card",
            billingAddress = billingAddress,
            billingEmailAddress = "john@example.com",
            expiryYear = 2025,
            expiryMonth = 12,
            brand = CardBrand.Visa,
            networks = listOf("visa"),
            cvcCheck = CvcCheck.Pass,
            funding = ConsumerPaymentDetails.Card.Funding.Credit,
            display = null,
        )

        val selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
            details = paymentDetails,
            collectedCvc = null,
            billingPhone = "+1-555-123-4567"
        )

        val link = PaymentSelection.Link(brand = LinkBrand.Link, selectedPayment = selectedPayment)

        assertThat(link.billingDetails).isEqualTo(
            PaymentMethod.BillingDetails(
                address = Address(
                    city = "San Francisco",
                    country = "US",
                    line1 = "123 Main St",
                    line2 = "Apt 4B",
                    postalCode = "94111",
                    state = "CA",
                ),
                email = "john@example.com",
                phone = "+1-555-123-4567",
                name = "John Doe",
            )
        )
    }

    @Test
    fun `Link label uses brand name`() {
        val label = PaymentSelection.Link(
            brand = LinkBrand.Onelink,
        ).label(linkBrand = LinkBrand.Onelink).resolve(context)

        assertThat(label).isEqualTo("Onelink")
    }

    @Test
    fun `Saved Link passthrough card label uses linkBrand`() {
        val pm = PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(isLinkPassthroughMode = true)
        val label = PaymentSelection.Saved(pm).label(linkBrand = LinkBrand.Onelink).resolve(context)

        assertThat(label).isEqualTo("Onelink")
    }

    @Test
    fun `Saved Link passthrough card label without sublabel shows card last4`() {
        val pm = PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(isLinkPassthroughMode = true)
        val label = pm.getLabel(linkBrand = LinkBrand.Onelink, canShowSublabel = false)?.resolve(context)

        assertThat(label).isEqualTo("\u2066···· 4242\u2069")
    }

    @Test
    fun `Saved Link passthrough US bank label uses linkBrand`() {
        val pm = PaymentMethodFixtures.US_BANK_ACCOUNT.copy(isLinkPassthroughMode = true)
        val label = PaymentSelection.Saved(pm).label(linkBrand = LinkBrand.Onelink).resolve(context)

        assertThat(label).isEqualTo("Onelink")
    }

    @Test
    fun `Doesn't display a mandate for Google Pay`() {
        val googlePay = PaymentSelection.GooglePay
        val result = googlePay.mandateText(
            merchantName = "Merchant",
            isSetupFlow = false,
        )
        assertThat(result).isNull()
    }

    @Test
    fun `Displays the correct mandate for a saved US bank account when not saving for future use`() {
        val newPaymentSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFactory.usBankAccount(),
        )

        val result = newPaymentSelection.mandateText(
            merchantName = "Merchant",
            isSetupFlow = false,
        )?.resolve(context)

        assertThat(result).isEqualTo(
            "By continuing, you agree to authorize payments pursuant to " +
                "<a href=\"https://stripe.com/ach-payments/authorization\">these terms</a>."
        )
    }

    @Test
    fun `Displays the correct mandate for a sepa family PMs`() {
        val paymentSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFactory.sepaDebit(),
        )

        val result = paymentSelection.mandateText(
            merchantName = "Merchant",
            isSetupFlow = false,
        )?.resolve(context)

        assertThat(result).isEqualTo(
            "By providing your payment information and confirming this payment, you authorise (A) Merchant and" +
                " Stripe, our payment service provider, to send instructions to your bank to debit your account and" +
                " (B) your bank to debit your account in accordance with those instructions. As part of your rights," +
                " you are entitled to a refund from your bank under the terms and conditions of your agreement with" +
                " your bank. A refund must be claimed within 8 weeks starting from the date on which your account " +
                "was debited. Your rights are explained in a statement that you can obtain from your bank. You agree" +
                " to receive notifications for future debits up to 2 days before they occur."
        )
    }

    @Test
    fun `Displays the correct mandate for US Bank Account`() {
        val paymentSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFactory.usBankAccount(),
        )

        val result = paymentSelection.mandateText(
            merchantName = "Merchant",
            isSetupFlow = false,
        )?.resolve(context)

        assertThat(result).isEqualTo(
            "By continuing, you agree to authorize payments pursuant to " +
                "<a href=\"https://stripe.com/ach-payments/authorization\">these terms</a>."
        )
    }

    @Test
    fun `Doesn't display a mandate for a saved payment method that isn't US bank account`() {
        val newPaymentSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFactory.cashAppPay(),
        )

        val result = newPaymentSelection.mandateText(
            merchantName = "Merchant",
            isSetupFlow = false,
        )
        assertThat(result).isNull()
    }

    @Test
    fun `showMandateAbovePrimaryButton is true for sepa family`() {
        assertThat(
            PaymentSelection.Saved(
                paymentMethod = PaymentMethodFactory.sepaDebit(),
            ).showMandateAbovePrimaryButton
        ).isTrue()
    }

    @Test
    fun `showMandateAbovePrimaryButton is false for US Bank Account`() {
        assertThat(
            PaymentSelection.Saved(
                paymentMethod = PaymentMethodFactory.usBankAccount(),
            ).showMandateAbovePrimaryButton
        ).isFalse()
    }

    @Test
    fun `requiresConfirmation is true for US Bank Account and Sepa Family`() {
        assertThat(
            PaymentSelection.Saved(
                paymentMethod = PaymentMethodFactory.usBankAccount(),
            ).requiresConfirmation
        ).isTrue()
        assertThat(
            PaymentSelection.Saved(
                paymentMethod = PaymentMethodFactory.sepaDebit(),
            ).requiresConfirmation
        ).isTrue()
    }

    @Test
    fun `requiresConfirmation is false for cards`() {
        assertThat(
            PaymentSelection.Saved(
                paymentMethod = PaymentMethodFactory.card(),
            ).requiresConfirmation
        ).isFalse()
    }

    @Test
    fun `mandateTextFromPaymentMethodMetadata returns correct mandate for USBankAccount with PMO SFU set`() {
        val selection = PaymentSelection.Saved(
            PaymentMethodFactory.usBankAccount()
        )
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodOptionsJsonString = """
                    {
                        "us_bank_account": {
                            "setup_future_usage": "off_session"
                        }
                    }
                """.trimIndent()
            )
        )
        assertThat(
            selection.mandateTextFromPaymentMethodMetadata(metadata)
        ).isEqualTo(
            USBankAccountTextBuilder.buildMandateText(
                merchantName = metadata.merchantName,
                sellerBusinessName = null,
                forceSetupFutureUseBehavior = false,
                isSaveForFutureUseSelected = false,
                isInstantDebits = false,
                isSetupFlow = true
            )
        )
    }

    @Test
    fun `mandateTextFromPaymentMethodMetadata returns mandate for Saved SepaDebit`() {
        val selection = PaymentSelection.Saved(PaymentMethodFactory.sepaDebit())
        val metadata = PaymentMethodMetadataFactory.create()
        assertThat(selection.mandateTextFromPaymentMethodMetadata(metadata)).isNotNull()
    }

    @Test
    fun `mandateTextFromPaymentMethodMetadata returns correct mandate for Saved SepaDebit with TermsDisplay=NEVER`() {
        val selection = PaymentSelection.Saved(PaymentMethodFactory.sepaDebit())
        val metadata = PaymentMethodMetadataFactory.create(
            termsDisplay = mapOf(PaymentMethod.Type.SepaDebit to PaymentSheet.TermsDisplay.NEVER)
        )
        assertThat(selection.mandateTextFromPaymentMethodMetadata(metadata)).isNull()
    }

    @Test
    fun `getSetupFutureUseValue returns correct value when hasIntentToSetup is true`() {
        val noRequestSfu = PaymentSelection.CustomerRequestedSave.NoRequest.getSetupFutureUseValue(
            hasIntentToSetup = true
        )
        assertThat(noRequestSfu).isNull()

        val noReuseSfu = PaymentSelection.CustomerRequestedSave.RequestNoReuse.getSetupFutureUseValue(
            hasIntentToSetup = true
        )
        assertThat(noReuseSfu).isNull()

        val reuseSfu = PaymentSelection.CustomerRequestedSave.RequestReuse.getSetupFutureUseValue(
            hasIntentToSetup = true
        )
        assertThat(reuseSfu).isEqualTo(ConfirmPaymentIntentParams.SetupFutureUsage.OffSession)
    }

    @Test
    fun `getSetupFutureUseValue returns correct value when hasIntentToSetup is false`() {
        val noRequestSfu = PaymentSelection.CustomerRequestedSave.NoRequest.getSetupFutureUseValue(
            hasIntentToSetup = false
        )
        assertThat(noRequestSfu).isNull()

        val noReuseSfu = PaymentSelection.CustomerRequestedSave.RequestNoReuse.getSetupFutureUseValue(
            hasIntentToSetup = false
        )
        assertThat(noReuseSfu).isEqualTo(ConfirmPaymentIntentParams.SetupFutureUsage.Blank)

        val reuseSfu = PaymentSelection.CustomerRequestedSave.RequestReuse.getSetupFutureUseValue(
            hasIntentToSetup = false
        )
        assertThat(reuseSfu).isEqualTo(ConfirmPaymentIntentParams.SetupFutureUsage.OffSession)
    }
}
