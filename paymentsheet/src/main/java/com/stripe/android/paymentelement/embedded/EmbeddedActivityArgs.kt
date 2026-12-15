package com.stripe.android.paymentelement.embedded

import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import androidx.core.os.BundleCompat
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.CustomerState
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class EmbeddedActivityArgs(
    val productUsage: Set<String>,
    val paymentElementCallbackIdentifier: String,
    val statusBarColor: Int?,
    val selection: PaymentSelection?,
    val previousNewSelections: Bundle,
    val customerState: CustomerState?,
    val linkAccountInfo: LinkAccountUpdate.Value,
    val promotions: List<PaymentMethodMessagePromotion>,
    val sheetAction: SheetAction,
    val launchMode: EmbeddedLaunchMode,
    val presentationState: PresentationState,
) : Parcelable {
    internal sealed interface PresentationState : Parcelable {
        @Parcelize
        data class Loading(
            val appearance: PaymentSheet.Appearance,
        ) : PresentationState

        @Parcelize
        data class Ready(
            val paymentMethodMetadata: PaymentMethodMetadata,
            val configuration: EmbeddedPaymentElement.Configuration,
        ) : PresentationState

        @Parcelize
        data object Failed : PresentationState
    }

    companion object {
        internal const val EXTRA_ARGS: String = "extra_activity_args"

        fun fromIntent(intent: Intent): EmbeddedActivityArgs? {
            return intent.extras?.let { bundle ->
                BundleCompat.getParcelable(bundle, EXTRA_ARGS, EmbeddedActivityArgs::class.java)
            }
        }
    }
}
