package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.core.utils.FeatureFlags.serverPaymentMethodAvailabilityEnabled
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.model.ConfirmPaymentIntentParams
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.PaymentSelection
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
    fun `create uses server methods when they differ from local methods`() {
        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithMethods(entry("affirm"))))

        assertThat(resolver.supportedTypes).containsExactly("affirm")
        assertThat(resolver.resolve("card")).isNull()
    }

    @Test
    fun `create uses local methods when the flag is off even if the session includes availability`() {
        serverPaymentMethodAvailabilityEnabled.setEnabled(false)

        val resolver = PaymentMethodsResolver.create(metadataFor(sessionWithMethods(entry("affirm"))))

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

    @Test
    fun `an unknown described method is offered in server order and keeps its type at confirmation`() {
        val session = sessionWithMethods(entry("demo_pay", label = "Demo Pay"), entry("card"), entry("unknown"))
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
        val metadata = metadataFor(sessionWithMethods(entry("card", label = "Server Card")))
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

    private fun runEmptyLightIconScenario(
        type: String,
        fellBackToNative: Boolean,
        assertMethods: (List<SupportedPaymentMethod>) -> Unit,
    ) {
        val session = sessionWithMethods(
            entry("valid_pay", label = "Valid Pay"),
            entry(
                type,
                label = "Server label",
                light = emptyList(),
                dark = listOf(MobileSession.IconFile("https://example.com/dark.png", 1)),
            ),
            entry("card"),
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

    private fun metadataFor(session: MobileSession.Session?) = PaymentMethodMetadataFactory.create(
        stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(paymentMethodTypes = listOf("card")),
    ).copy(mobileSession = session)

    private fun sessionWithMethods(vararg entries: MobileSession.PaymentMethodEntry) = MobileSession.Session(
        paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
            paymentMethods = entries.toList(),
            linkEnabled = true,
        ),
        logMessages = null,
    )

    private fun entry(
        type: String,
        label: String? = null,
        light: List<MobileSession.IconFile> = listOf(MobileSession.IconFile("https://example.com/icon.png", 1)),
        dark: List<MobileSession.IconFile>? = null,
    ) = MobileSession.PaymentMethodEntry(
        type = type,
        display = label?.let {
            MobileSession.PaymentMethodDisplay(
                label = it,
                subtitle = null,
                icon = MobileSession.PaymentMethodIcon(
                    light = light,
                    dark = dark,
                    rendering = MobileSession.IconRendering.ORIGINAL,
                ),
            )
        },
    )
}
