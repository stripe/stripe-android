package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.core.utils.FeatureFlags.serverPaymentMethodAvailabilityEnabled
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.model.ConfirmPaymentIntentParams
import com.stripe.android.model.ConfirmSetupIntentParams
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.flowcontroller.DefaultPaymentSelectionUpdater
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.MobileSessionFixtures
import com.stripe.android.paymentsheet.model.MobileSessionFixtures.describedPaymentMethodEntry
import com.stripe.android.paymentsheet.model.MobileSessionFixtures.paymentMethodEntry
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.PaymentSheetState
import com.stripe.android.paymentsheet.ui.transformToPaymentSelection
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.ui.core.R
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
    fun `local methods ignore the server's log messages`() {
        val session = MobileSession.Session(paymentMethodAvailability = null, logMessages = listOf("Ignored"))
        val resolver = PaymentMethodsResolver.create(metadataFor(session))

        assertThat(resolver.logMessages).isEmpty()
    }

    @Test
    fun `local methods warn about unactivated payment method types`() {
        val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
            paymentMethodTypes = listOf("card"),
            unactivatedPaymentMethods = listOf("klarna", "affirm"),
        )
        val resolver = PaymentMethodsResolver.create(PaymentMethodMetadataFactory.create(stripeIntent = intent))

        assertThat(resolver.logMessages).containsExactly(
            "[Stripe SDK] Warning: Your Intent contains the following payment method " +
                "types which are activated for test mode but not activated for " +
                "live mode: [klarna, affirm]. These payment method types " +
                "will not be displayed in live mode until they are activated. To activate these " +
                "payment method types visit your Stripe dashboard." +
                "More information: https://support.stripe.com/questions/activate-a-new-payment-method"
        )
    }

    @Test
    fun `server methods don't warn about unactivated payment method types`() {
        val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
            paymentMethodTypes = listOf("card"),
            unactivatedPaymentMethods = listOf("klarna"),
        )
        val metadata = PaymentMethodMetadataFactory.create(stripeIntent = intent)
            .copy(mobileSession = sessionWithPaymentMethods(paymentMethodEntry("card")))
        val resolver = PaymentMethodsResolver.create(metadata)

        assertThat(resolver.logMessages).isEmpty()
    }

    @Test
    fun `server methods expose the server's log messages`() {
        val session = sessionWithPaymentMethods(paymentMethodEntry("card"))
            .copy(logMessages = listOf("First message", "Second message"))
        val resolver = PaymentMethodsResolver.create(metadataFor(session))

        assertThat(resolver.logMessages).containsExactly("First message", "Second message").inOrder()
    }

    @Test
    fun `server methods without log messages expose an empty list`() {
        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithPaymentMethods(paymentMethodEntry("card"))))

        assertThat(resolver.logMessages).isEmpty()
    }

    @Test
    fun `create uses server methods when they differ from local methods`() {
        val session = sessionWithPaymentMethods(paymentMethodEntry("affirm"))
        val resolver = PaymentMethodsResolver.create(metadataFor(session))

        assertThat(resolver.supportedTypes).containsExactly("affirm")
        assertThat(resolver.resolve("card")).isNull()
    }

    @Test
    fun `create uses local methods when the flag is off even if the session includes availability`() {
        serverPaymentMethodAvailabilityEnabled.setEnabled(false)

        val session = sessionWithPaymentMethods(paymentMethodEntry("affirm"))
        val resolver = PaymentMethodsResolver.create(metadataFor(session))

        assertThat(resolver.supportedTypes).containsExactly("card")
        assertThat(resolver.resolve("affirm")).isNull()
    }

    @Test
    fun `create honors an empty server list even when a local method is available`() {
        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithPaymentMethods()))

        assertThat(resolver.supportedTypes).isEmpty()
        assertThat(resolver.supportedSavedTypes).isEmpty()
        assertThat(resolver.resolve("card")).isNull()
    }

    @Test
    fun `an unknown described method is offered in server order and keeps its type at confirmation`() {
        val session = sessionWithPaymentMethods(
            describedPaymentMethodEntry("demo_pay", label = "Demo Pay"),
            paymentMethodEntry("card"),
            paymentMethodEntry("unknown"),
        )
        val metadata = metadataFor(session)
        val methods = PaymentMethodUIResolver(metadata).sortedSupportedPaymentMethods()

        assertThat(methods.map { it.code }).containsExactly("demo_pay", "card").inOrder()
        assertThat(methods.first().displayName).isEqualTo("Demo Pay".resolvableString)

        val selection = FormFieldValues(userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest)
            .transformToPaymentSelection(methods.first(), metadata) as PaymentSelection.New.GenericPaymentMethod
        val confirmParams = ConfirmPaymentIntentParams.createWithPaymentMethodCreateParams(
            paymentMethodCreateParams = selection.paymentMethodCreateParams,
            clientSecret = requireNotNull(metadata.stripeIntent.clientSecret),
        )
        val paymentMethodData = confirmParams.toParamMap()["payment_method_data"] as Map<*, *>
        assertThat(paymentMethodData).containsEntry("type", "demo_pay")
    }

    @Test
    fun `a described native method uses the server display and form`() {
        val session = sessionWithPaymentMethods(describedPaymentMethodEntry("card", label = "Server Card"))
        val metadata = metadataFor(session)
        val uiResolver = PaymentMethodUIResolver(metadata)

        assertThat(uiResolver.supportedPaymentMethodForCode("card")?.displayName)
            .isEqualTo("Server Card".resolvableString)
        val formType = uiResolver.formTypeForCode("card") {
            requireNotNull(uiResolver.formElementsForCode("card", TestUiDefinitionFactoryArgumentsFactory.create()))
        }
        assertThat(formType).isEqualTo(FormHelper.FormType.Empty)
    }

    @Test
    fun `empty light icons fall back to the native PayPal row in server order`() =
        runEmptyLightIconScenario("paypal", fellBackToNative = true) { methods ->
            assertThat(methods.map { it.code }).containsExactly("valid_pay", "paypal", "card").inOrder()
            assertThat(methods[1].displayName)
                .isEqualTo(R.string.stripe_paymentsheet_payment_method_paypal.resolvableString)
        }

    @Test
    fun `empty light icons on an unknown method drop only that row`() =
        runEmptyLightIconScenario("demo_pay", fellBackToNative = false) { methods ->
            assertThat(methods.map { it.code }).containsExactly("valid_pay", "card").inOrder()
        }

    @Test
    fun `a described PayPal being set up needs no mandate and confirms without mandate data`() {
        val session = sessionWithPaymentMethods(describedPaymentMethodEntry("paypal", label = "PayPal"))
        val metadata = metadataFor(session, payPalSetupIntent)
        val payPal = requireNotNull(PaymentMethodUIResolver(metadata).supportedPaymentMethodForCode("paypal"))

        assertThat(metadata.requiresMandate("paypal")).isFalse()

        val selection = FormFieldValues(userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest)
            .transformToPaymentSelection(payPal, metadata) as PaymentSelection.New.GenericPaymentMethod
        assertThat(selection.paymentMethodCreateParams.requiresMandate()).isFalse()
        val confirmParams = ConfirmSetupIntentParams.create(
            paymentMethodCreateParams = selection.paymentMethodCreateParams,
            clientSecret = requireNotNull(metadata.stripeIntent.clientSecret),
        )
        assertThat(confirmParams.toParamMap()).doesNotContainKey("mandate_data")
    }

    @Test
    fun `an undescribed PayPal being set up still needs a mandate`() {
        val metadata = metadataFor(sessionWithPaymentMethods(paymentMethodEntry("paypal")), payPalSetupIntent)

        assertThat(metadata.requiresMandate("paypal")).isTrue()
    }

    @Test
    fun `a described PayPal being set up still needs a mandate when the flag is off`() {
        serverPaymentMethodAvailabilityEnabled.setEnabled(false)

        val session = sessionWithPaymentMethods(describedPaymentMethodEntry("paypal", label = "PayPal"))
        val metadata = metadataFor(session, payPalSetupIntent)

        assertThat(metadata.requiresMandate("paypal")).isTrue()
    }

    @Test
    fun `a selected described PayPal being set up is kept when FlowController is reconfigured`() {
        val metadata = metadataFor(
            session = sessionWithPaymentMethods(
                paymentMethodEntry("card"),
                describedPaymentMethodEntry("paypal", label = "PayPal"),
            ),
            stripeIntent = payPalSetupIntent,
        )
        val payPal = requireNotNull(PaymentMethodUIResolver(metadata).supportedPaymentMethodForCode("paypal"))
        val selection = FormFieldValues(userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest)
            .transformToPaymentSelection(payPal, metadata)
        val configuration = PaymentSheet.Configuration("Some name")

        val result = DefaultPaymentSelectionUpdater()(
            selection = selection,
            previousConfig = configuration,
            newState = PaymentSheetState.Full(
                config = configuration.asCommonConfiguration(),
                customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
                paymentSelection = null,
                validationError = null,
                paymentMethodMetadata = metadata,
            ),
            newConfig = configuration,
            walletButtonsAlreadyShown = false,
        )

        assertThat(result).isEqualTo(selection)
    }

    private val payPalSetupIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
        paymentMethodTypes = listOf("card", "paypal"),
    )

    @Test
    fun `an undescribed method the SDK can't show is dropped and reported`() {
        val session = sessionWithPaymentMethods(paymentMethodEntry("demo_pay"), paymentMethodEntry("card"))
        val metadata = metadataFor(session)
        val resolver = PaymentMethodsResolver.create(metadata)

        assertThat(resolver.supportedTypes).containsExactly("card")
        assertThat(resolver.unrenderableDescriptions).containsExactly(
            PaymentMethodsResolver.UnrenderableDescription(
                code = "demo_pay",
                reason = ServerPaymentMethodSpecFactory.Result.Invalid.Reason.NoDisplayObject,
                usedFallback = false,
            )
        )
    }

    @Test
    fun `an undescribed method the SDK shows itself isn't reported`() {
        val metadata = metadataFor(sessionWithPaymentMethods(paymentMethodEntry("card")))
        val resolver = PaymentMethodsResolver.create(metadata)

        assertThat(resolver.supportedTypes).containsExactly("card")
        assertThat(resolver.unrenderableDescriptions).isEmpty()
    }

    private fun runEmptyLightIconScenario(
        type: String,
        fellBackToNative: Boolean,
        assertMethods: (List<SupportedPaymentMethod>) -> Unit,
    ) {
        val session = sessionWithPaymentMethods(
            describedPaymentMethodEntry("valid_pay", label = "Valid Pay"),
            describedPaymentMethodEntry(
                type,
                label = "Server label",
                light = emptyList(),
                dark = listOf(MobileSession.IconFile("https://example.com/dark.png", 1)),
            ),
            paymentMethodEntry("card"),
        )
        val metadata = metadataFor(session)
        val resolver = PaymentMethodsResolver.create(metadata)
        assertMethods(PaymentMethodUIResolver(metadata, resolver).sortedSupportedPaymentMethods())

        assertThat(resolver.unrenderableDescriptions).containsExactly(
            PaymentMethodsResolver.UnrenderableDescription(
                code = type,
                reason = ServerPaymentMethodSpecFactory.Result.Invalid.Reason.NoLightIcon,
                usedFallback = fellBackToNative,
            )
        )
    }

    private fun metadataFor(
        session: MobileSession.Session?,
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
            paymentMethodTypes = listOf("card"),
        ),
    ) = PaymentMethodMetadataFactory.create(stripeIntent = stripeIntent).copy(mobileSession = session)

    private fun sessionWithPaymentMethods(vararg entries: MobileSession.PaymentMethodEntry): MobileSession.Session {
        return MobileSessionFixtures.session(*entries, linkEnabled = true)
    }
}
