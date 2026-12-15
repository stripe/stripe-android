package com.stripe.android.paymentelement.embedded

import android.os.Bundle
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.CustomerState

internal object SheetInitialStateFactory {
    fun create(
        selection: PaymentSelection? = null,
        previousNewSelections: Bundle = Bundle(),
        customerState: CustomerState? = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
        linkAccountInfo: LinkAccountUpdate.Value = LinkAccountUpdate.Value(null),
        promotions: List<PaymentMethodMessagePromotion> = emptyList(),
    ): SheetInitialState = SheetInitialState(
        selection = selection,
        previousNewSelections = previousNewSelections,
        customerState = customerState,
        linkAccountInfo = linkAccountInfo,
        promotions = promotions,
    )
}
