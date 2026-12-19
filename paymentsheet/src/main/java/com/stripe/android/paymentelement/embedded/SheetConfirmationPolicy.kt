package com.stripe.android.paymentelement.embedded

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class SheetConfirmationPolicy(
    val allowsManualConfirmation: Boolean,
    val logOutLinkOnSuccess: Boolean,
) : Parcelable
