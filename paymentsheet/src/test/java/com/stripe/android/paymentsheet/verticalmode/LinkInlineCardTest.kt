package com.stripe.android.paymentsheet.verticalmode

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardUi
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineVerificationCardScreenshotTest
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor.LinkInlineCard
import com.stripe.android.uicore.elements.OTPElementFactory
import org.junit.Test

class LinkInlineCardTest {
    @Test
    fun `card at the top of the list is first`() {
        assertThat(create(listOf(LINK, GOOGLE_PAY, CARD))).isEqualTo(
            LinkInlineCard(ui = UI, index = 0, isFirst = true, isLast = false)
        )
    }

    @Test
    fun `card below a saved payment method isn't first`() {
        assertThat(
            create(
                paymentMethods = listOf(LINK, CARD),
                displayedSavedPaymentMethod = PaymentMethodFixtures.displayableCard(),
            )
        ).isEqualTo(
            LinkInlineCard(ui = UI, index = 0, isFirst = false, isLast = false)
        )
    }

    @Test
    fun `card between rows is neither first nor last`() {
        assertThat(create(listOf(GOOGLE_PAY, LINK, CARD))).isEqualTo(
            LinkInlineCard(ui = UI, index = 1, isFirst = false, isLast = false)
        )
    }

    @Test
    fun `card at the bottom of the list is last`() {
        assertThat(create(listOf(GOOGLE_PAY, CARD, LINK))).isEqualTo(
            LinkInlineCard(ui = UI, index = 2, isFirst = false, isLast = true)
        )
    }

    @Test
    fun `card is null without a Link row`() {
        assertThat(create(listOf(GOOGLE_PAY, CARD))).isNull()
    }

    private fun create(
        paymentMethods: List<DisplayablePaymentMethod>,
        displayedSavedPaymentMethod: DisplayableSavedPaymentMethod? = null,
    ): LinkInlineCard? = LinkInlineCard.create(
        ui = UI,
        displayablePaymentMethods = paymentMethods,
        displayedSavedPaymentMethod = displayedSavedPaymentMethod,
    )

    private companion object {
        val UI = EmbeddedLinkInlineCardUi(
            state = EmbeddedLinkInlineVerificationCardScreenshotTest.CARD_STATE,
            otpElement = OTPElementFactory.create(),
            linkBrand = LinkBrand.Link,
        )

        val LINK = displayablePaymentMethod("link")
        val GOOGLE_PAY = displayablePaymentMethod("google_pay")
        val CARD = displayablePaymentMethod("card")

        fun displayablePaymentMethod(code: String) = DisplayablePaymentMethod(
            code = code,
            displayName = code.resolvableString,
            icons = PaymentMethodIcons(R.drawable.stripe_ic_paymentsheet_link_arrow),
            iconRequiresTinting = false,
            subtitle = null,
            isExpanded = false,
            onClick = {},
        )
    }
}
