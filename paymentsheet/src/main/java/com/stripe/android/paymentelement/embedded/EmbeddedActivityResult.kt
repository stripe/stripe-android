package com.stripe.android.paymentelement.embedded

import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import com.stripe.android.core.utils.getParcelableResultExtra
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.model.Address
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.view.ActivityStarter
import kotlinx.parcelize.Parcelize

internal sealed interface EmbeddedActivityResult : Parcelable {

    val launchMode: EmbeddedLaunchMode

    @Parcelize
    data class SelectionReturned(
        val selection: PaymentSelection?,
        val synced: SheetSyncedState,
        val checkoutSessionResponse: CheckoutSessionResponse?,
        override val launchMode: EmbeddedLaunchMode,
        val autocompleteFilledAddress: Address? = null,
    ) : EmbeddedActivityResult

    @Parcelize
    data class Confirmed(
        val synced: SheetSyncedState,
        override val launchMode: EmbeddedLaunchMode,
    ) : EmbeddedActivityResult

    @Parcelize
    data class ManageClosed(
        val selection: PaymentSelection?,
        val synced: SheetSyncedState,
        val checkoutSessionResponse: CheckoutSessionResponse?,
        val shouldInvokeSelectionCallback: Boolean,
        override val launchMode: EmbeddedLaunchMode.Manage,
    ) : EmbeddedActivityResult

    @Parcelize
    data class Cancelled(
        val synced: SheetSyncedState,
        override val launchMode: EmbeddedLaunchMode,
    ) : EmbeddedActivityResult

    @Parcelize
    data class Error(
        val error: Throwable,
        override val launchMode: EmbeddedLaunchMode,
    ) : EmbeddedActivityResult

    companion object {
        internal const val EXTRA_RESULT = ActivityStarter.Result.EXTRA

        fun toIntent(intent: Intent, result: EmbeddedActivityResult): Intent {
            return intent.putExtra(EXTRA_RESULT, result)
        }

        fun fromIntent(intent: Intent?): EmbeddedActivityResult {
            val result = intent?.getParcelableResultExtra(EXTRA_RESULT, EmbeddedActivityResult::class.java)
            return result ?: Error(
                error = IllegalArgumentException("Embedded sheet result is missing."),
                launchMode = EmbeddedLaunchMode.Manage,
            )
        }
    }
}

@Parcelize
internal data class SheetSyncedState(
    val customerState: CustomerState?,
    val linkAccountInfo: LinkAccountUpdate.Value,
    val previousNewSelections: Bundle,
) : Parcelable

internal val EmbeddedActivityResult.linkAccountInfoOrNull: LinkAccountUpdate.Value?
    get() = when (this) {
        is EmbeddedActivityResult.SelectionReturned -> synced.linkAccountInfo
        is EmbeddedActivityResult.Confirmed -> synced.linkAccountInfo
        is EmbeddedActivityResult.ManageClosed -> synced.linkAccountInfo
        is EmbeddedActivityResult.Cancelled -> synced.linkAccountInfo
        is EmbeddedActivityResult.Error -> null
    }
