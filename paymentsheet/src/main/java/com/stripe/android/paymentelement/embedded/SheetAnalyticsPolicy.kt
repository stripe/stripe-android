package com.stripe.android.paymentelement.embedded

import android.os.Parcelable
import com.stripe.android.paymentsheet.analytics.EventReporter
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class SheetAnalyticsPolicy(
    val session: SheetAnalyticsSession,
) : Parcelable

/** The sheet either owns a complete analytics session or reports transitions to its host's session. */
internal enum class SheetAnalyticsSession(
    val mode: EventReporter.Mode,
) {
    HostOwned(
        mode = EventReporter.Mode.Embedded,
    ),
    CustomHostOwned(
        mode = EventReporter.Mode.Custom,
    ),
    SessionOwned(
        mode = EventReporter.Mode.Complete,
    ),
}
