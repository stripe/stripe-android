package com.stripe.android.paymentelement.embedded

import android.os.Parcelable
import com.stripe.android.paymentsheet.model.PaymentSelection
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class SheetAttempt(
    val selection: PaymentSelection,
    val origin: Origin,
) : Parcelable {
    enum class Origin {
        PrimaryButton,
        WalletButton,
        LinkExpress,
    }
}
