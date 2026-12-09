package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.image
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.uicore.IconStyle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class ServerUiDefinitionFactoryTest {
    @Test
    fun `supported method uses the server display and preserves each icon scale`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val method = factory().createSupportedPaymentMethod(metadata)

        assertThat(method.code).isEqualTo("demo_pay")
        assertThat(method.displayName).isEqualTo("Server label".resolvableString)
        assertThat(method.subtitle).isEqualTo("Server subtitle".resolvableString)
        assertThat(method.iconRequiresTinting).isFalse()
        val lightIcon = method.icons.image(isDark = false) as ScaledImage
        val darkIcon = method.icons.image(isDark = true) as ScaledImage
        assertThat(lightIcon.withScale(1)).isEqualTo("https://example.com/light.png".image)
        assertThat(lightIcon.withScale(3)).isEqualTo("https://example.com/light@3x.png".image)
        assertThat(darkIcon.withScale(1)).isEqualTo("https://example.com/dark.png".image)
        assertThat(darkIcon.withScale(3)).isEqualTo("https://example.com/dark@3x.png".image)
    }

    @Test
    fun `omitted subtitle stays absent`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val method = factory(subtitle = null).createSupportedPaymentMethod(metadata)

        assertThat(method.subtitle).isNull()
    }

    @Test
    fun `missing dark icons fall back to the light icon`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val method = factory(darkIcons = null).createSupportedPaymentMethod(metadata)

        val icon = method.icons.image(isDark = true) as ScaledImage
        assertThat(icon.withScale(3)).isEqualTo("https://example.com/light@3x.png".image)
    }

    @Test
    fun `empty dark icons fall back to the light icon`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val method = factory(darkIcons = emptyList()).createSupportedPaymentMethod(metadata)

        val icon = method.icons.image(isDark = true) as ScaledImage
        assertThat(icon.withScale(3)).isEqualTo("https://example.com/light@3x.png".image)
    }

    @Test
    fun `form header shows the server label and original icons`() {
        val header = factory().createFormHeaderInformation(
            metadata = PaymentMethodMetadataFactory.create(),
            customerHasSavedPaymentMethods = false,
            incentive = null,
        )

        assertThat(header.displayName).isEqualTo("Server label".resolvableString)
        assertThat(header.shouldShowIcon).isTrue()
        assertThat(header.iconRequiresTinting).isFalse()
        assertThat(header.promoBadge).isNull()
        val lightIcon = header.icon(IconStyle.Filled, isDark = false) as ScaledImage
        val darkIcon = header.icon(IconStyle.Filled, isDark = true) as ScaledImage
        assertThat(lightIcon.withScale(3)).isEqualTo("https://example.com/light@3x.png".image)
        assertThat(darkIcon.withScale(3)).isEqualTo("https://example.com/dark@3x.png".image)
    }

    @Test
    fun `template icons require tinting in the payment method list and form header`() {
        assertIconTinting(MobileSession.IconRendering.TEMPLATE, expected = true)
    }

    @Test
    fun `unknown rendering preserves icon colors in the payment method list and form header`() {
        assertIconTinting(MobileSession.IconRendering.UNPARSABLE, expected = false)
    }

    @Test
    fun `server method has no form elements`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val arguments = TestUiDefinitionFactoryArgumentsFactory.create().create(metadata, requiresMandate = false)

        assertThat(factory().createFormElements(metadata, arguments)).isEmpty()
    }

    private fun assertIconTinting(rendering: MobileSession.IconRendering, expected: Boolean) {
        val metadata = PaymentMethodMetadataFactory.create()
        val factory = factory(rendering = rendering)
        val method = factory.createSupportedPaymentMethod(metadata)
        val header = factory.createFormHeaderInformation(
            metadata = metadata,
            customerHasSavedPaymentMethods = false,
            incentive = null,
        )

        assertThat(method.iconRequiresTinting).isEqualTo(expected)
        assertThat(header.iconRequiresTinting).isEqualTo(expected)
    }

    private fun factory(
        rendering: MobileSession.IconRendering = MobileSession.IconRendering.ORIGINAL,
        subtitle: String? = "Server subtitle",
        darkIcons: List<MobileSession.IconFile>? = icons("dark"),
    ) = ServerUiDefinitionFactory(
        code = "demo_pay",
        display = MobileSession.PaymentMethodDisplay(
            label = "Server label",
            subtitle = subtitle,
            icon = MobileSession.PaymentMethodIcon(
                light = icons("light"),
                dark = darkIcons,
                rendering = rendering,
            ),
        ),
    )

    private fun icons(theme: String) = listOf(
        MobileSession.IconFile("https://example.com/$theme.png", 1),
        MobileSession.IconFile("https://example.com/$theme@3x.png", 3),
    )
}
