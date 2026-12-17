package com.stripe.android.ui.core.elements

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface CardDetailsAction {
    val isInlineContentVisible: Boolean
        @Composable
        get() = false

    @Composable
    fun Content(enabled: Boolean, onScannedCard: (ScannedCardDetails) -> Unit)

    @Composable
    fun InlineContent(enabled: Boolean) = Unit
}
