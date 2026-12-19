package com.stripe.android.paymentelement.embedded.sheet

import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.isInstanceOf
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentelement.embedded.SheetAttempt
import com.stripe.android.testing.CoroutineTestRule
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

internal class DefaultSheetActivityConfirmationHelperTest {
    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @Test
    fun `confirms the attempt selection with the existing confirmation arguments`() = runTest {
        val confirmationHandler = FakeConfirmationHandler()
        val metadata = PaymentMethodMetadataFactory.create()
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        val confirmationHelper = DefaultSheetActivityConfirmationHelper(
            paymentMethodMetadata = metadata,
            confirmationHandler = confirmationHandler,
            configuration = configuration.asCommonConfiguration(),
            coroutineScope = backgroundScope,
            statusBarColor = 123,
        )

        confirmationHelper.confirm(
            SheetAttempt(PaymentMethodFixtures.CARD_PAYMENT_SELECTION, SheetAttempt.Origin.PrimaryButton)
        )

        val args = confirmationHandler.startTurbine.awaitItem()
        assertThat(args.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.New>()
        val option = args.confirmationOption as PaymentMethodConfirmationOption.New
        assertThat(option.createParams)
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION.paymentMethodCreateParams)
        assertThat(args.paymentMethodMetadata).isEqualTo(metadata)
        assertThat(args.statusBarColor).isEqualTo(123)
        confirmationHandler.validate()
    }
}
