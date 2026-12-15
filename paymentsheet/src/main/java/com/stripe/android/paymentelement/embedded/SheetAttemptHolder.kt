package com.stripe.android.paymentelement.embedded

import androidx.lifecycle.SavedStateHandle
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SheetAttemptHolder @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
) {
    var attempt: SheetAttempt?
        get() = savedStateHandle[SHEET_ATTEMPT_KEY]
        set(value) {
            savedStateHandle[SHEET_ATTEMPT_KEY] = value
        }

    companion object {
        const val SHEET_ATTEMPT_KEY = "SHEET_ATTEMPT_KEY"
    }
}
