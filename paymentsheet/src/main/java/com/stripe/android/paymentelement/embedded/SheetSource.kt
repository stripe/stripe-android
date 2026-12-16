package com.stripe.android.paymentelement.embedded

import android.os.Bundle
import android.os.Parcelable
import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import kotlinx.parcelize.Parcelize

internal sealed interface SheetSource : Parcelable {
    @Parcelize
    data class SelfLoading(
        val initializationMode: PaymentElementLoader.InitializationMode,
        val configuration: PaymentSheet.Configuration,
        val initializedViaCompose: Boolean,
    ) : SheetSource

    @Parcelize
    data class Loaded(
        val metadata: PaymentMethodMetadata,
        val configuration: CommonConfiguration,
        val initialState: SheetInitialState,
    ) : SheetSource

    @Parcelize
    data class HostLoading(
        val appearance: PaymentSheet.Appearance,
        val initialState: SheetInitialState,
    ) : SheetSource

    @Parcelize
    data object Failed : SheetSource
}

@Parcelize
internal data class SheetInitialState(
    val selection: PaymentSelection?,
    val previousNewSelections: Bundle,
    val customerState: CustomerState?,
    val linkAccountInfo: LinkAccountUpdate.Value,
    val promotions: List<PaymentMethodMessagePromotion>,
) : Parcelable
