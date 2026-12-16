package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.manage.ManageLaunchSavedPaymentMethodSelector
import com.stripe.android.paymentsheet.FakeCustomerStateHolder
import com.stripe.android.paymentsheet.model.PaymentSelection
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(CheckoutSessionPreview::class)
@RunWith(RobolectricTestRunner::class)
internal class SheetDismissalHandlerTest {
    @Test
    fun `manage navigator success returns selection and invokes selection callback`() {
        val selection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle()).apply {
            setSelection(selection)
            previousNewSelections.putBoolean("retained", true)
        }
        val customerStateHolder = FakeCustomerStateHolder()
        val selector = ManageLaunchSavedPaymentMethodSelector(
            taxRegionUpdater = SheetTaxRegionUpdater(updateTaxRegion = { _, _, _ -> error("Not used") }),
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
            selectionHolder = selectionHolder,
        )
        val handler = SheetDismissalHandler(
            launchMode = EmbeddedLaunchMode.Manage,
            customerStateHolder = customerStateHolder,
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            selectionHolder = selectionHolder,
            savedPaymentMethodSelector = selector,
        )

        val result = handler.createNavigatorResult(true) as EmbeddedActivityResult.ManageClosed

        assertThat(result.selection).isEqualTo(selection)
        assertThat(result.launchMode).isEqualTo(EmbeddedLaunchMode.Manage)
        assertThat(result.shouldInvokeSelectionCallback).isTrue()
        assertThat(result.synced.previousNewSelections.getBoolean("retained")).isTrue()
        customerStateHolder.validate()
    }
}
