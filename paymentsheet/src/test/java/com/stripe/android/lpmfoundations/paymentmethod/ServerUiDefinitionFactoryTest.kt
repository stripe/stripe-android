package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.images.image
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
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
    fun `server method has no form elements`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val arguments = TestUiDefinitionFactoryArgumentsFactory.create().create(metadata, requiresMandate = false)

        assertThat(factory.createFormElements(metadata, arguments)).isEmpty()
    }
}
