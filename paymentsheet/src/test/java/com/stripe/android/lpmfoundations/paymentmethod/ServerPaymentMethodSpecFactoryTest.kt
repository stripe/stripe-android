package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.image
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.paymentmethod.ServerPaymentMethodSpecFactory.Result
import com.stripe.android.paymentsheet.model.MobileSession
import org.junit.Test

internal class ServerPaymentMethodSpecFactoryTest {
    private val factory = ServerPaymentMethodSpecFactory()

    @Test
    fun `a described method keeps its raw code, labels and icon scales`() {
        val spec = (factory.create(entry()) as Result.Valid).spec

        assertThat(spec.code).isEqualTo("demo_pay")
        assertThat(spec.title).isEqualTo("Demo Pay".resolvableString)
        assertThat(spec.subtitle).isEqualTo("Pay with Demo Pay".resolvableString)
        assertThat(spec.icons.requiresTinting).isFalse()
        val light = spec.icons.light as ScaledImage
        val dark = spec.icons.dark as ScaledImage
        assertThat(light.withScale(1)).isEqualTo("https://example.com/light.png".image)
        assertThat(light.withScale(3)).isEqualTo("https://example.com/light@3x.png".image)
        assertThat(dark.withScale(1)).isEqualTo("https://example.com/dark.png".image)
        assertThat(dark.withScale(3)).isEqualTo("https://example.com/dark@3x.png".image)
    }

    @Test
    fun `an entry without a display has no server spec`() {
        val result = factory.create(MobileSession.PaymentMethodEntry(type = "card", display = null))

        assertThat(result).isEqualTo(Result.Invalid(Result.Invalid.Reason.NoDisplayObject))
    }

    @Test
    fun `dark art alone cannot produce a valid spec`() {
        val result = factory.create(entry(light = emptyList()))

        assertThat(result).isEqualTo(Result.Invalid(Result.Invalid.Reason.NoLightIcon))
    }

    @Test
    fun `omitted dark icons and subtitle stay absent`() {
        val spec = (factory.create(entry(dark = null, subtitle = null)) as Result.Valid).spec

        assertThat(spec.icons.dark).isNull()
        assertThat(spec.subtitle).isNull()
    }

    @Test
    fun `empty dark icons leave the light image as the only variant`() {
        val spec = (factory.create(entry(dark = emptyList())) as Result.Valid).spec

        assertThat(spec.icons.dark).isNull()
    }

    @Test
    fun `template icons require tinting`() {
        val spec = (factory.create(entry(rendering = MobileSession.IconRendering.TEMPLATE)) as Result.Valid).spec

        assertThat(spec.icons.requiresTinting).isTrue()
    }

    @Test
    fun `unknown rendering keeps the original icon colors`() {
        val spec = (factory.create(entry(rendering = MobileSession.IconRendering.UNPARSABLE)) as Result.Valid).spec

        assertThat(spec.icons.requiresTinting).isFalse()
    }

    private fun entry(
        light: List<MobileSession.IconFile> = icons("light"),
        dark: List<MobileSession.IconFile>? = icons("dark"),
        subtitle: String? = "Pay with Demo Pay",
        rendering: MobileSession.IconRendering = MobileSession.IconRendering.ORIGINAL,
    ) = MobileSession.PaymentMethodEntry(
        type = "demo_pay",
        display = MobileSession.PaymentMethodDisplay(
            label = "Demo Pay",
            subtitle = subtitle,
            icon = MobileSession.PaymentMethodIcon(light = light, dark = dark, rendering = rendering),
        ),
    )

    private fun icons(theme: String) = listOf(
        MobileSession.IconFile("https://example.com/$theme.png", 1),
        MobileSession.IconFile("https://example.com/$theme@3x.png", 3),
    )
}
