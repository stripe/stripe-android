package com.stripe.android.paymentelement.embedded

import android.content.Intent
import android.os.Parcelable
import androidx.core.os.BundleCompat
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class EmbeddedActivityArgs(
    val productUsage: Set<String>,
    val paymentElementCallbackIdentifier: String,
    val statusBarColor: Int?,
    val sheetAction: SheetAction,
    val sheetBehavior: SheetBehavior,
    val launchMode: EmbeddedLaunchMode,
    val source: SheetSource,
) : Parcelable {
    companion object {
        internal const val EXTRA_ARGS: String = "extra_activity_args"

        fun fromIntent(intent: Intent): EmbeddedActivityArgs? {
            return intent.extras?.let { bundle ->
                BundleCompat.getParcelable(bundle, EXTRA_ARGS, EmbeddedActivityArgs::class.java)
            }
        }
    }
}
