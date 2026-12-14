package com.stripe.android.payments.paymentlauncher

import android.content.Intent
import android.os.Parcelable
import androidx.annotation.RestrictTo
import androidx.core.os.bundleOf
import com.stripe.android.core.utils.getParcelableResultExtra
import com.stripe.android.model.StripeIntent
import kotlinx.parcelize.Parcelize

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
sealed class InternalPaymentResult : Parcelable {
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    @Parcelize
    data class Completed(val intent: StripeIntent) : InternalPaymentResult()

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    @Parcelize
    class Failed(val throwable: Throwable) : InternalPaymentResult()

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    @Parcelize
    object Canceled : InternalPaymentResult()

    @JvmSynthetic
    internal fun toBundle() = bundleOf(EXTRA to this)

    internal companion object {
        private const val EXTRA = "extra_args"

        @JvmSynthetic
        @Suppress("TooGenericExceptionCaught")
        fun fromIntent(intent: Intent?): InternalPaymentResult {
            return try {
                intent?.getParcelableResultExtra(EXTRA, InternalPaymentResult::class.java)
                    ?: Failed(IllegalStateException("Failed to get PaymentSheetResult from Intent"))
            } catch (cause: Exception) {
                Failed(IllegalStateException("Failed to read PaymentLauncher result from Intent", cause))
            }
        }
    }
}
