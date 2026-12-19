package com.stripe.android.paymentelement.embedded

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class SheetBehavior(
    val analytics: SheetAnalyticsPolicy,
    val confirmation: SheetConfirmationPolicy,
) : Parcelable
