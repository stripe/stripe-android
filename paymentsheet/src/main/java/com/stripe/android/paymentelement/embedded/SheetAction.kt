package com.stripe.android.paymentelement.embedded

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

internal sealed interface SheetAction : Parcelable {
    @Parcelize
    data object Confirm : SheetAction

    @Parcelize
    data object Continue : SheetAction
}
