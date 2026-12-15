package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.images.image
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.ui.core.R
import com.stripe.android.uicore.IconStyle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class ServerUiDefinitionFactoryTest {
    private val spec = ServerPaymentMethodSpec(
        code = "demo_pay",
        icons = PaymentMethodIcons(
            light = "https://example.com/light.png".image,
            dark = "https://example.com/dark.png".image,
            requiresTinting = true,
        ),
        title = "Demo Pay".resolvableString,
        subtitle = "Pay with Demo Pay".resolvableString,
    )
    private val factory = ServerUiDefinitionFactory(spec)

    @Test
    fun `payment method row uses the spec's labels and images`() {
        val method = factory.createSupportedPaymentMethod(PaymentMethodMetadataFactory.create())

        assertThat(method.code).isEqualTo(spec.code)
        assertThat(method.displayName).isEqualTo(spec.title)
        assertThat(method.subtitle).isEqualTo(spec.subtitle)
        assertThat(method.icons.image(isDark = false)).isEqualTo(spec.icons.light)
        assertThat(method.icons.image(isDark = true)).isEqualTo(spec.icons.dark)
        assertThat(method.iconRequiresTinting).isTrue()
    }

    @Test
    fun `form header uses the spec's title and images`() {
        val header = factory.createFormHeaderInformation(
            metadata = PaymentMethodMetadataFactory.create(),
            customerHasSavedPaymentMethods = false,
            incentive = null,
        )

        assertThat(header.displayName).isEqualTo(spec.title)
        assertThat(header.shouldShowIcon).isTrue()
        assertThat(header.iconRequiresTinting).isTrue()
        assertThat(header.promoBadge).isNull()
        assertThat(header.icon(IconStyle.Filled, isDark = false)).isEqualTo(spec.icons.light)
        assertThat(header.icon(IconStyle.Filled, isDark = true)).isEqualTo(spec.icons.dark)
    }

    @Test
    fun `a type the SDK has no payment method for has no placeholder`() {
        val method = factory.createSupportedPaymentMethod(PaymentMethodMetadataFactory.create())

        assertThat(method.icons).isEqualTo(spec.icons)
        assertThat(method.icons.placeholder(isDark = false)).isNull()
    }

    @Test
    fun `payment method row uses the SDK's icon for the type as its placeholder`() {
        val payPalFactory = ServerUiDefinitionFactory(spec.copy(code = "paypal"))

        val method = payPalFactory.createSupportedPaymentMethod(PaymentMethodMetadataFactory.create())

        assertThat(method.icons).isEqualTo(payPalIconsWithPlaceholder)
    }

    @Test
    fun `instant debits uses the SDK's bank icon as its placeholder`() {
        val instantDebitsFactory = ServerUiDefinitionFactory(spec.copy(code = "instant_debits"))

        val method = instantDebitsFactory.createSupportedPaymentMethod(PaymentMethodMetadataFactory.create())

        assertThat(method.icons).isEqualTo(bankIconsWithPlaceholder)
    }

    @Test
    fun `link card brand uses the SDK's bank icon as its placeholder`() {
        val linkCardBrandFactory = ServerUiDefinitionFactory(spec.copy(code = "link_card_brand"))

        val method = linkCardBrandFactory.createSupportedPaymentMethod(PaymentMethodMetadataFactory.create())

        assertThat(method.icons).isEqualTo(bankIconsWithPlaceholder)
    }

    @Test
    fun `form header uses the SDK's icon for the type as its placeholder`() {
        val payPalFactory = ServerUiDefinitionFactory(spec.copy(code = "paypal"))

        val header = payPalFactory.createFormHeaderInformation(
            metadata = PaymentMethodMetadataFactory.create(),
            customerHasSavedPaymentMethods = false,
            incentive = null,
        )

        assertThat(header).isEqualTo(
            FormHeaderInformation(
                displayName = spec.title,
                shouldShowIcon = true,
                icons = payPalIconsWithPlaceholder,
                promoBadge = null,
                outlinedIcon = null,
            )
        )
    }

    @Test
    fun `withPlaceholderFrom uses the other icon and its tinting when it has no placeholder`() {
        val bankIcons = PaymentMethodIcons(R.drawable.stripe_ic_paymentsheet_pm_bank, requiresTinting = true)
        val untintedIcons = spec.icons.copy(requiresTinting = false)

        val icons = untintedIcons.withPlaceholderFrom(bankIcons)

        assertThat(icons).isEqualTo(
            untintedIcons.copy(
                placeholder = R.drawable.stripe_ic_paymentsheet_pm_bank.image,
                placeholderNight = null,
                placeholderRequiresTinting = true,
            )
        )
    }

    @Test
    fun `withPlaceholderFrom prefers the other placeholder and its tinting over the other icon`() {
        val otherIcons = PaymentMethodIcons(
            light = "https://example.com/other.png".image,
            dark = "https://example.com/other_dark.png".image,
            placeholder = R.drawable.stripe_ic_paymentsheet_pm_card.image,
            placeholderNight = R.drawable.stripe_ic_paymentsheet_pm_klarna.image,
            requiresTinting = false,
            placeholderRequiresTinting = true,
        )

        val icons = spec.icons.withPlaceholderFrom(otherIcons)

        assertThat(icons).isEqualTo(
            spec.icons.copy(
                placeholder = R.drawable.stripe_ic_paymentsheet_pm_card.image,
                placeholderNight = R.drawable.stripe_ic_paymentsheet_pm_klarna.image,
                placeholderRequiresTinting = true,
            )
        )
    }

    /** The spec's tinted icons with the SDK's untinted PayPal icons as the placeholder. */
    private val payPalIconsWithPlaceholder = spec.icons.copy(
        placeholder = R.drawable.stripe_ic_paymentsheet_pm_paypal_day.image,
        placeholderNight = R.drawable.stripe_ic_paymentsheet_pm_paypal_night.image,
        placeholderRequiresTinting = false,
    )

    private val bankIconsWithPlaceholder = spec.icons.copy(
        placeholder = R.drawable.stripe_ic_paymentsheet_pm_bank.image,
        placeholderNight = null,
        placeholderRequiresTinting = true,
    )

    @Test
    fun `server method has no form elements`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val arguments = TestUiDefinitionFactoryArgumentsFactory.create().create(metadata, requiresMandate = false)

        assertThat(factory.createFormElements(metadata, arguments)).isEmpty()
    }
}
